package com.anmu.dimmer.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.Log
import com.anmu.dimmer.R
import com.anmu.dimmer.accessibility.DimAccessibilityService
import com.anmu.dimmer.core.DimMath
import com.anmu.dimmer.core.Prefs
import com.anmu.dimmer.tile.DimTileService
import com.anmu.dimmer.ui.MainActivity

data class DimTileSnapshot(val active: Boolean, val levelTenths: Int, val canStart: Boolean)

class DimService : Service() {

    data class DimState(
        val active: Boolean,
        val levelTenths: Int,
        val maxTenths: Int,
        val overlayPermission: Boolean,
        val extremeAvailable: Boolean,
        val canStart: Boolean
    )

    interface StateListener {
        fun onStateChanged(state: DimState)
    }

    inner class LocalBinder : Binder() {
        fun getState(): DimState = buildState()

        fun addListener(listener: StateListener) {
            if (!listeners.contains(listener)) {
                listeners.add(listener)
            }
        }

        fun removeListener(listener: StateListener) {
            listeners.remove(listener)
        }

        fun setLevel(tenths: Int): DimState {
            applyUserLevel(tenths)
            return buildState()
        }

        fun stepLevel(deltaTenths: Int): DimState {
            applyUserLevel(stepTarget(deltaTenths))
            return buildState()
        }

        fun refreshHost(): DimState {
            reconcileHost()
            return buildState()
        }
    }

    private val binder = LocalBinder()
    private val listeners = ArrayList<StateListener>()

    private var overlay: OverlayController? = null
    private var currentHost: OverlayHost? = null
    private var active: Boolean = false
    // User intent, in tenths. This is the only level that is ever persisted to Prefs.
    private var desiredTenths: Int = DimMath.DEFAULT_LEVEL_TENTHS
    // Effective/display level: always DimMath.clamp(desiredTenths, current max).
    private var levelTenths: Int = DimMath.DEFAULT_LEVEL_TENTHS
    private var displayMaxTenths: Int = DimMath.MAX_TENTHS

    private var handler: Handler? = null
    private var pendingNotificationRunnable: Runnable? = null
    private var inForeground: Boolean = false
    private var reconciling: Boolean = false

    private var lastTileActive: Boolean? = null
    private var lastTileCanStart: Boolean? = null
    private var lastTilePercent: Int = -1
    private var lastTileMax: Int = -1

    override fun onCreate() {
        super.onCreate()
        instance = this
        handler = Handler(Looper.getMainLooper())
        desiredTenths = Prefs.getLevel(this)
        ensureNotificationChannel()

        val host = OverlayHosts.resolve(this)
        displayMaxTenths = host?.maxTenths ?: OverlayHosts.standardMaxTenths(this)
        levelTenths = DimMath.clamp(desiredTenths, displayMaxTenths)
    }

    override fun onBind(intent: Intent): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Every command may come from startForegroundService(), so satisfy the foreground
        // contract before doing any other work.
        if (!promoteToForeground()) {
            stopSelf()
            return Service.START_STICKY
        }

        if (intent == null) {
            restoreOrStop()
            return Service.START_STICKY
        }

        when (intent.action) {
            ACTION_START -> {
                val explicit = if (intent.hasExtra(EXTRA_LEVEL_TENTHS)) {
                    intent.getIntExtra(EXTRA_LEVEL_TENTHS, desiredTenths)
                } else {
                    null
                }
                if (!startDimming(explicit)) {
                    deactivateAndStop()
                }
            }
            ACTION_STOP -> deactivateAndStop()
            ACTION_TOGGLE -> {
                if (active) {
                    deactivateAndStop()
                } else {
                    if (!startDimming(null)) {
                        deactivateAndStop()
                    }
                }
            }
            ACTION_ADJUST -> {
                if (active) {
                    val delta = intent.getIntExtra(EXTRA_DELTA_TENTHS, 0)
                    applyUserLevel(stepTarget(delta))
                } else {
                    stopForegroundAndStop()
                }
            }
            else -> {
                if (!active) {
                    stopForegroundAndStop()
                }
            }
        }
        return Service.START_STICKY
    }

    private fun stepTarget(deltaTenths: Int): Int =
        (levelTenths.toLong() + deltaTenths.toLong())
            .coerceIn(0L, DimMath.MAX_TENTHS.toLong())
            .toInt()

    private fun restoreOrStop() {
        if (Prefs.isEnabled(this)) {
            if (!startDimming(null)) {
                deactivateAndStop()
            }
        } else {
            deactivateAndStop()
        }
    }

    private fun promoteToForeground(): Boolean {
        if (inForeground) {
            notifyNotification()
            return true
        }
        return try {
            startForegroundCompat(buildNotification(levelTenths))
            inForeground = true
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to enter foreground", e)
            false
        }
    }

    @Suppress("InlinedApi")
    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /**
     * Activates the overlay. A non-null [explicitTenths] is a new user goal from ACTION_START and
     * replaces desiredTenths (clamped to the resolved host max); null keeps the existing desired
     * level and only clamps the effective level (restore / toggle / START_STICKY).
     */
    private fun startDimming(explicitTenths: Int?): Boolean {
        val host = OverlayHosts.resolve(this)
        val max = host?.maxTenths ?: OverlayHosts.standardMaxTenths(this)
        displayMaxTenths = max
        val isExplicit = explicitTenths != null
        if (explicitTenths != null) {
            val explicitTarget = DimMath.clamp(explicitTenths, max)
            // An explicit START that only echoes the currently clamped effective level must not
            // erase a higher remembered desired level (e.g. 99.5% while accessibility is off).
            val echoesClampedLevel = explicitTarget == DimMath.clamp(desiredTenths, max) &&
                desiredTenths > explicitTarget
            if (!echoesClampedLevel) {
                desiredTenths = explicitTarget
            }
        }
        levelTenths = DimMath.clamp(desiredTenths, max)

        if (host == null) {
            currentHost = null
            if (isExplicit) Prefs.setLevel(this, desiredTenths)
            return false
        }

        val controller = overlay ?: OverlayController(applicationContext ?: this).also {
            overlay = it
        }
        val alpha = DimMath.alphaFor(levelTenths)
        if (!controller.show(host, alpha)) {
            if (isExplicit) Prefs.setLevel(this, desiredTenths)
            return false
        }

        currentHost = host
        active = true
        Prefs.setLevel(this, desiredTenths)
        Prefs.setEnabled(this, true)

        updateNotificationNow()
        refreshTileIfNeeded(force = true)
        notifyListeners()
        return true
    }

    private fun deactivateAndStop() {
        cancelPendingNotification()
        active = false
        currentHost = null
        overlay?.hide()
        Prefs.setEnabled(this, false)

        val max = OverlayHosts.resolve(this)?.maxTenths ?: OverlayHosts.standardMaxTenths(this)
        displayMaxTenths = max
        levelTenths = DimMath.clamp(desiredTenths, max)

        if (inForeground) {
            try {
                stopForeground(Service.STOP_FOREGROUND_REMOVE)
            } catch (_: RuntimeException) {
            }
            inForeground = false
        }

        refreshTileIfNeeded(force = true)
        notifyListeners()
        stopSelf()
    }

    private fun stopForegroundAndStop() {
        cancelPendingNotification()
        if (inForeground) {
            try {
                stopForeground(Service.STOP_FOREGROUND_REMOVE)
            } catch (_: RuntimeException) {
            }
            inForeground = false
        }
        stopSelf()
    }

    /**
     * Applies an explicit user level change. The clamped target becomes the new desired value and
     * is persisted; the overlay is updated synchronously while active.
     */
    private fun applyUserLevel(tenths: Int) {
        val max = OverlayHosts.resolve(this)?.maxTenths ?: OverlayHosts.standardMaxTenths(this)
        displayMaxTenths = max
        val target = DimMath.clamp(tenths, max)
        if (target == levelTenths) {
            // No visible change (for example "+5%" at the current cap). Preserve a higher
            // remembered desired level instead of overwriting it with the clamped value.
            return
        }
        val desiredChanged = target != desiredTenths
        desiredTenths = target
        if (desiredChanged) {
            Prefs.setLevel(this, desiredTenths)
        }

        if (active) {
            val host = currentHost
            if (host == null) {
                levelTenths = target
                deactivateAndStop()
                return
            }
            val clamped = DimMath.clamp(target, host.maxTenths)
            val alpha = DimMath.alphaFor(clamped)
            val existing = overlay
            var ok = existing?.setAlpha(alpha) ?: false
            if (!ok) {
                val controller = existing ?: OverlayController(applicationContext ?: this).also {
                    overlay = it
                }
                ok = controller.show(host, alpha)
            }
            if (!ok) {
                levelTenths = clamped
                deactivateAndStop()
                return
            }

            levelTenths = clamped
            displayMaxTenths = host.maxTenths
            updateNotificationSoon()
            refreshTileIfNeeded(force = false)
            notifyListeners()
        } else {
            levelTenths = target
            notifyListeners()
        }
    }

    private fun reconcileHost() {
        if (reconciling) return
        reconciling = true
        try {
            val host = OverlayHosts.resolve(this)
            val max = host?.maxTenths ?: OverlayHosts.standardMaxTenths(this)
            displayMaxTenths = max

            if (!active) {
                levelTenths = DimMath.clamp(desiredTenths, max)
                refreshTileIfNeeded(force = true)
                notifyListeners()
                return
            }

            if (host == null) {
                deactivateAndStop()
                return
            }

            val effective = DimMath.clamp(desiredTenths, host.maxTenths)
            val controller = overlay ?: OverlayController(applicationContext ?: this).also {
                overlay = it
            }
            if (!controller.show(host, DimMath.alphaFor(effective))) {
                deactivateAndStop()
                return
            }

            levelTenths = effective
            displayMaxTenths = host.maxTenths
            currentHost = host
            Prefs.setEnabled(this, true)

            updateNotificationNow()
            refreshTileIfNeeded(force = true)
            notifyListeners()
        } finally {
            reconciling = false
        }
    }

    private fun buildState(): DimState {
        val host = OverlayHosts.resolve(this)
        val max = host?.maxTenths ?: OverlayHosts.standardMaxTenths(this)
        displayMaxTenths = max
        levelTenths = DimMath.clamp(desiredTenths, max)
        return DimState(
            active = active,
            levelTenths = levelTenths,
            maxTenths = max,
            overlayPermission = Settings.canDrawOverlays(this),
            extremeAvailable = DimAccessibilityService.isConnected(),
            canStart = host != null
        )
    }

    private fun notifyListeners() {
        if (listeners.isEmpty()) return
        val state = buildState()
        val snapshot = listeners.toList()
        for (listener in snapshot) {
            try {
                listener.onStateChanged(state)
            } catch (t: Throwable) {
                Log.w(TAG, "StateListener failed", t)
            }
        }
    }

    private fun refreshTileIfNeeded(force: Boolean) {
        val percent = levelTenths / 10
        val canStartNow = active || OverlayHosts.canStart(this)
        val changed = force ||
            lastTileActive != active ||
            lastTileCanStart != canStartNow ||
            lastTileMax != displayMaxTenths ||
            (active && lastTilePercent != percent)
        if (!changed) return

        lastTileActive = active
        lastTileCanStart = canStartNow
        lastTileMax = displayMaxTenths
        lastTilePercent = percent
        try {
            TileService.requestListeningState(this, ComponentName(this, DimTileService::class.java))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to refresh tile", e)
        }
    }

    private fun updateNotificationSoon() {
        if (!inForeground) return
        if (pendingNotificationRunnable != null) return
        val h = handler ?: return
        val runnable = Runnable {
            pendingNotificationRunnable = null
            notifyNotification()
        }
        pendingNotificationRunnable = runnable
        h.postDelayed(runnable, NOTIFICATION_THROTTLE_MS)
    }

    private fun updateNotificationNow() {
        cancelPendingNotification()
        notifyNotification()
    }

    private fun cancelPendingNotification() {
        val pending = pendingNotificationRunnable ?: return
        pendingNotificationRunnable = null
        handler?.removeCallbacks(pending)
    }

    @SuppressLint("MissingPermission", "NotificationPermission")
    private fun notifyNotification() {
        if (!inForeground) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        try {
            nm.notify(NOTIFICATION_ID, buildNotification(levelTenths))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to update notification", e)
        }
    }

    private fun buildNotification(level: Int): Notification {
        val percent = DimMath.formatPercent(level)
        val title = if (currentHost?.trusted == true) {
            getString(R.string.notif_title_extreme, percent)
        } else {
            getString(R.string.notif_title_running, percent)
        }

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_status)
            .setContentTitle(title)
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(openAppPendingIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(AMBER_COLOR)
            .addAction(
                buildAction(
                    R.drawable.ic_notif_dim,
                    R.string.notif_action_dim,
                    adjustPendingIntent(-DimMath.NOTIFICATION_STEP_TENTHS, REQUEST_DIM)
                )
            )
            .addAction(
                buildAction(
                    R.drawable.ic_notif_bright,
                    R.string.notif_action_bright,
                    adjustPendingIntent(DimMath.NOTIFICATION_STEP_TENTHS, REQUEST_BRIGHT)
                )
            )
            .addAction(
                buildAction(
                    R.drawable.ic_notif_close,
                    R.string.notif_action_stop,
                    stopPendingIntent()
                )
            )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    private fun buildAction(
        iconRes: Int,
        titleRes: Int,
        pendingIntent: PendingIntent
    ): Notification.Action {
        return Notification.Action.Builder(
            Icon.createWithResource(this, iconRes),
            getString(titleRes),
            pendingIntent
        ).build()
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            REQUEST_OPEN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun adjustPendingIntent(deltaTenths: Int, requestCode: Int): PendingIntent {
        val intent = Intent(this, DimService::class.java)
            .setAction(ACTION_ADJUST)
            .putExtra(EXTRA_DELTA_TENTHS, deltaTenths)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun stopPendingIntent(): PendingIntent {
        val intent = Intent(this, DimService::class.java).setAction(ACTION_STOP)
        return PendingIntent.getService(
            this,
            REQUEST_STOP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_description)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            setLockscreenVisibility(Notification.VISIBILITY_PUBLIC)
        }
        nm.createNotificationChannel(channel)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val refreshed = overlay?.refreshLayout() ?: false
        if (active && !refreshed) {
            // The window was torn down by a failed relayout; rebuild it (or deactivate if no
            // host/window can be recreated) instead of leaving active=true with no overlay.
            reconcileHost()
        }
    }

    override fun onDestroy() {
        cancelPendingNotification()
        handler?.removeCallbacksAndMessages(null)
        handler = null
        overlay?.hide()
        overlay = null
        listeners.clear()
        active = false
        currentHost = null
        if (inForeground) {
            try {
                stopForeground(Service.STOP_FOREGROUND_REMOVE)
            } catch (_: RuntimeException) {
            }
            inForeground = false
        }
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AnmuCore"
        private const val CHANNEL_ID = "anmu_status"
        private const val NOTIFICATION_ID = 1001
        private const val NOTIFICATION_THROTTLE_MS = 120L
        private val AMBER_COLOR = 0xFFFFB45A.toInt()

        private const val REQUEST_OPEN = 10
        private const val REQUEST_DIM = 11
        private const val REQUEST_BRIGHT = 12
        private const val REQUEST_STOP = 13

        const val ACTION_START: String = "com.anmu.dimmer.action.START"
        const val ACTION_STOP: String = "com.anmu.dimmer.action.STOP"
        const val ACTION_TOGGLE: String = "com.anmu.dimmer.action.TOGGLE"
        const val ACTION_ADJUST: String = "com.anmu.dimmer.action.ADJUST"
        const val EXTRA_LEVEL_TENTHS: String = "com.anmu.dimmer.extra.LEVEL_TENTHS"
        const val EXTRA_DELTA_TENTHS: String = "com.anmu.dimmer.extra.DELTA_TENTHS"

        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var instance: DimService? = null

        fun requestStart(context: Context, levelTenths: Int? = null): Boolean {
            val app = context.applicationContext ?: context
            val intent = Intent(app, DimService::class.java).setAction(ACTION_START)
            if (levelTenths != null) {
                intent.putExtra(EXTRA_LEVEL_TENTHS, levelTenths)
            }
            return startForegroundServiceSafely(app, intent)
        }

        fun requestStop(context: Context): Boolean {
            val app = context.applicationContext ?: context
            return startForegroundServiceSafely(
                app,
                Intent(app, DimService::class.java).setAction(ACTION_STOP)
            )
        }

        fun requestToggle(context: Context): Boolean {
            val app = context.applicationContext ?: context
            return startForegroundServiceSafely(
                app,
                Intent(app, DimService::class.java).setAction(ACTION_TOGGLE)
            )
        }

        fun requestAdjust(context: Context, deltaTenths: Int): Boolean {
            val app = context.applicationContext ?: context
            val intent = Intent(app, DimService::class.java)
                .setAction(ACTION_ADJUST)
                .putExtra(EXTRA_DELTA_TENTHS, deltaTenths)
            return startForegroundServiceSafely(app, intent)
        }

        private fun startForegroundServiceSafely(context: Context, intent: Intent): Boolean {
            return try {
                context.startForegroundService(intent)
                true
            } catch (e: RuntimeException) {
                Log.w(TAG, "Unable to start DimService", e)
                false
            }
        }

        fun peekState(context: Context): DimState {
            val current = instance
            if (current != null) return current.buildState()

            val app = context.applicationContext ?: context
            val host = OverlayHosts.resolve(app)
            val max = host?.maxTenths ?: OverlayHosts.standardMaxTenths(app)
            val level = DimMath.clamp(Prefs.getLevel(app), max)
            return DimState(
                active = false,
                levelTenths = level,
                maxTenths = max,
                overlayPermission = Settings.canDrawOverlays(app),
                extremeAvailable = DimAccessibilityService.isConnected(),
                canStart = host != null
            )
        }

        fun tileSnapshot(context: Context): DimTileSnapshot {
            val current = instance
            if (current != null) {
                val state = current.buildState()
                return DimTileSnapshot(state.active, state.levelTenths, state.canStart)
            }
            val app = context.applicationContext ?: context
            val host = OverlayHosts.resolve(app)
            val max = host?.maxTenths ?: OverlayHosts.standardMaxTenths(app)
            return DimTileSnapshot(
                active = false,
                levelTenths = DimMath.clamp(Prefs.getLevel(app), max),
                canStart = host != null
            )
        }

        internal fun onAccessibilityHostChanged() {
            instance?.reconcileHost()
        }
    }
}
