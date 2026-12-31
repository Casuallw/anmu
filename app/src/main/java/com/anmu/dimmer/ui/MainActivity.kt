package com.anmu.dimmer.ui

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.anmu.dimmer.R
import com.anmu.dimmer.core.DimMath
import com.anmu.dimmer.service.DimService

class MainActivity : Activity() {

    private enum class MainButtonMode { GRANT, START, STOP }

    private enum class ExtremeMode { LOCKED, SUPPORTED, UNLOCKED }

    private class PresetItem(
        val value: Int,
        val pill: Button,
        val selectedBg: Drawable,
        val unselectedBg: Drawable
    )

    // 视图
    private lateinit var rootView: BackdropLayout
    private lateinit var scrollView: ScrollView
    private lateinit var dial: DimDialView
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var presetScroll: ScrollView
    private lateinit var presetRow: LinearLayout
    private lateinit var minusButton: Button
    private lateinit var plusButton: Button
    private lateinit var cardTitle: TextView
    private lateinit var cardDesc: TextView
    private lateinit var cardHint: TextView
    private lateinit var cardAction: Button
    private lateinit var mainButton: Button
    private lateinit var primaryBg: Drawable
    private lateinit var stopBg: Drawable

    private lateinit var mediumTypeface: Typeface
    private lateinit var regularTypeface: Typeface
    private lateinit var boldTypeface: Typeface
    private lateinit var lightTypeface: Typeface

    // 状态
    private lateinit var state: DimService.DimState
    private var desiredLevelTenths: Int = DimMath.DEFAULT_LEVEL_TENTHS
    private var binder: DimService.LocalBinder? = null
    private var isBound: Boolean = false
    private var bindRequested: Boolean = false
    private var controlsEnabled: Boolean = false
    private var requestInFlight: Boolean = false
    private var pendingAction: Int = PENDING_NONE
    private var awaitingNotifPermission: Boolean = false
    private var notifPermissionRequested: Boolean = false
    private var startAfterNotifPermission: Boolean = false
    private var startWhenBound: Boolean = false

    private var statusKey: Int = -1
    private var mainButtonMode: MainButtonMode? = null
    private var extremeKey: Int = -1
    private var presetRowBuilt: Boolean = false
    private var presetMaxBuilt: Int = -1
    private val presetItems = ArrayList<PresetItem>()

    private val handler = Handler(Looper.getMainLooper())
    private var timeoutRunnable: Runnable? = null
    private var supportDialog: Dialog? = null

    private val stateListener = object : DimService.StateListener {
        override fun onStateChanged(newState: DimService.DimState) {
            applyState(newState)
        }
    }

    private val serviceConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val local = service as? DimService.LocalBinder ?: return
            binder?.let {
                try {
                    it.removeListener(stateListener)
                } catch (e: RuntimeException) {
                    // 旧连接已失效
                }
            }
            binder = local
            local.addListener(stateListener)
            applyState(local.getState())
            setControlsEnabled(true)
            resumeQueuedStartIfNeeded()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
            clearPendingRequest()
            setControlsEnabled(false)
        }
    }

    // ---------------------------------------------------------------------
    // 生命周期
    // ---------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoreQueuedState(savedInstanceState)
        setupWindow()
        state = DimService.peekState(this)
        desiredLevelTenths = state.levelTenths.coerceIn(0, state.maxTenths.coerceAtLeast(0))
        buildUi()
        setContentView(rootView)
        // Must run only after setContentView(): on API 31 PhoneWindow.getInsetsController()
        // dereferences the DecorView, so calling it earlier crashes with an NPE.
        applySystemBarsAppearance()
        applyState(state)
        setControlsEnabled(false)
    }

    private fun restoreQueuedState(saved: Bundle?) {
        if (saved == null) return
        startAfterNotifPermission = saved.getBoolean(KEY_START_AFTER_NOTIF, false)
        startWhenBound = saved.getBoolean(KEY_START_WHEN_BOUND, false)
        notifPermissionRequested = saved.getBoolean(KEY_NOTIF_REQUESTED, false)
        awaitingNotifPermission = saved.getBoolean(KEY_AWAITING_NOTIF, false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_START_AFTER_NOTIF, startAfterNotifPermission)
        outState.putBoolean(KEY_START_WHEN_BOUND, startWhenBound)
        outState.putBoolean(KEY_NOTIF_REQUESTED, notifPermissionRequested)
        outState.putBoolean(KEY_AWAITING_NOTIF, awaitingNotifPermission)
    }

    override fun onStart() {
        super.onStart()
        if (!bindRequested) {
            bindRequested = true
            isBound = try {
                bindService(
                    Intent(this, DimService::class.java),
                    serviceConn,
                    Context.BIND_AUTO_CREATE
                )
            } catch (e: SecurityException) {
                false
            }
        }
        setControlsEnabled(binder != null)
    }

    override fun onResume() {
        super.onResume()
        val local = binder
        if (local != null) {
            val fresh = try {
                local.refreshHost()
            } catch (e: RuntimeException) {
                null
            }
            if (fresh != null) applyState(fresh)
        } else {
            applyState(DimService.peekState(this))
        }
    }

    override fun onStop() {
        super.onStop()
        clearPendingRequest()
        awaitingNotifPermission = false
        // startAfterNotifPermission / startWhenBound 属于用户意图，重启回来仍要继续
        val local = binder
        binder = null
        if (local != null) {
            try {
                local.removeListener(stateListener)
            } catch (e: RuntimeException) {
                // 忽略
            }
        }
        if (isBound) {
            isBound = false
            try {
                unbindService(serviceConn)
            } catch (e: IllegalArgumentException) {
                // 已经断开
            }
        }
        bindRequested = false
        setControlsEnabled(false)
    }

    override fun onDestroy() {
        awaitingNotifPermission = false
        startAfterNotifPermission = false
        startWhenBound = false
        clearPendingRequest()
        supportDialog?.dismiss()
        supportDialog = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_NOTIF) return
        awaitingNotifPermission = false
        if (isFinishing || isDestroyed) {
            startAfterNotifPermission = false
            startWhenBound = false
            return
        }
        // 无论用户允许还是拒绝通知权限，只要仍处于“点开启后等权限结果”的意图中，就继续开启。
        if (startAfterNotifPermission || awaitingNotifPermission) {
            continueStartAfterPermission()
        }
    }

    // ---------------------------------------------------------------------
    // 窗口：edge-to-edge、透明系统栏、刘海适配
    // ---------------------------------------------------------------------

    @Suppress("DEPRECATION")
    private fun setupWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        } else {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        val lp = window.attributes
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        window.attributes = lp
    }

    /** Dark background needs light system-bar icons. Requires an attached DecorView (API 30+). */
    private fun applySystemBarsAppearance() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val controller = window.insetsController ?: window.decorView.windowInsetsController
        controller?.setSystemBarsAppearance(
            0,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        )
    }

    private fun safeInsets(insets: WindowInsets): IntArray {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            return intArrayOf(bars.left, bars.top, bars.right, bars.bottom)
        }
        return legacyInsets(insets)
    }

    @Suppress("DEPRECATION")
    private fun legacyInsets(insets: WindowInsets): IntArray {
        var left = insets.systemWindowInsetLeft
        var top = insets.systemWindowInsetTop
        var right = insets.systemWindowInsetRight
        var bottom = insets.systemWindowInsetBottom
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val cutout = insets.displayCutout
            if (cutout != null) {
                left = maxOf(left, cutout.safeInsetLeft)
                top = maxOf(top, cutout.safeInsetTop)
                right = maxOf(right, cutout.safeInsetRight)
                bottom = maxOf(bottom, cutout.safeInsetBottom)
            }
        }
        return intArrayOf(left, top, right, bottom)
    }

    // ---------------------------------------------------------------------
    // 界面构建
    // ---------------------------------------------------------------------

    private fun buildUi() {
        mediumTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        regularTypeface = Typeface.create("sans-serif", Typeface.NORMAL)
        boldTypeface = Typeface.create("sans-serif", Typeface.BOLD)
        lightTypeface = Typeface.create("sans-serif-light", Typeface.NORMAL)

        rootView = BackdropLayout(this)
        scrollView = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            setPadding(dpInt(20), dpInt(6), dpInt(20), dpInt(16))
        }
        rootView.addView(
            scrollView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val centerBox = FrameLayout(this)
        scrollView.addView(
            centerBox,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val content = MaxWidthLinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            maxWidthPx = dpInt(MAX_CONTENT_DP)
        }
        centerBox.addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL
            )
        )

        content.addView(
            buildHeader(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        content.addView(
            buildDial(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpInt(2) }
        )
        content.addView(
            buildPresets(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpInt(2) }
        )
        content.addView(
            buildFineRow(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        content.addView(
            buildExtremeCard(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpInt(14) }
        )
        content.addView(
            buildMainButton(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpInt(56)
            ).apply { topMargin = dpInt(14) }
        )
        content.addView(
            buildSupportEntry(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dpInt(40)
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dpInt(2)
            }
        )
        content.addView(
            buildFooter(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpInt(8) }
        )

        scrollView.setOnApplyWindowInsetsListener { v, insets ->
            val bars = safeInsets(insets)
            v.setPadding(
                dpInt(20) + bars[0],
                dpInt(6) + bars[1],
                dpInt(20) + bars[2],
                dpInt(16) + bars[3]
            )
            insets
        }
    }

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 24f
            typeface = mediumTypeface
            setTextColor(UiPalette.TEXT_PRIMARY)
            includeFontPadding = false
            letterSpacing = 0.04f
        }
        val subtitle = TextView(this).apply {
            text = getString(R.string.ui_subtitle)
            textSize = 12f
            typeface = regularTypeface
            setTextColor(UiPalette.TEXT_SECONDARY)
            includeFontPadding = false
            letterSpacing = 0.01f
        }
        brand.addView(title)
        brand.addView(
            subtitle,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpInt(3) }
        )
        header.addView(
            brand,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        val statusPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setShape(GradientDrawable.RECTANGLE)
                setCornerRadius(dpFloat(999f))
                setColor(0x14FFFFFF)
                setStroke(dpInt(1), 0x1FFFFFFF)
            }
            setPadding(dpInt(11), dpInt(7), dpInt(12), dpInt(7))
        }
        statusDot = View(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable().apply {
                setShape(GradientDrawable.OVAL)
                setColor(0xFF5A6474.toInt())
            }
        }
        statusPill.addView(
            statusDot,
            LinearLayout.LayoutParams(dpInt(7), dpInt(7)).apply { marginEnd = dpInt(6) }
        )
        statusText = TextView(this).apply {
            text = getString(R.string.ui_status_off)
            textSize = 12f
            typeface = mediumTypeface
            setTextColor(UiPalette.TEXT_STATUS_OFF)
            includeFontPadding = false
            letterSpacing = 0.02f
        }
        statusPill.addView(statusText)
        header.addView(
            statusPill,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dpInt(10) }
        )
        return header
    }

    private fun buildDial(): DimDialView {
        dial = DimDialView(this).apply {
            isEnabled = false
            onLevelChangeListener = { tenths, fromUser ->
                if (fromUser) onDialLevelChange(tenths)
            }
            onLevelChangeFinished = {
                onDialLevelFinished()
            }
        }
        return dial
    }

    private fun buildPresets(): View {
        presetScroll = ScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
        }
        presetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        presetScroll.addView(
            presetRow,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dpInt(48)
            )
        )
        return presetScroll
    }

    private fun buildFineRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        minusButton = Button(this).flatten().apply {
            text = getString(R.string.ui_fine_minus_symbol)
            textSize = 24f
            typeface = lightTypeface
            setTextColor(UiPalette.TEXT_PRIMARY)
            gravity = Gravity.CENTER
            background = makeCircleRippleButtonBackground(
                UiPalette.SURFACE,
                UiPalette.STROKE,
                dpInt(1),
                0x33FFB45A
            )
            setPadding(0, 0, 0, 0)
            contentDescription = getString(R.string.ui_fine_minus)
            setOnClickListener {
                if (controlsEnabled) onFineStep(-FINE_STEP)
            }
        }
        plusButton = Button(this).flatten().apply {
            text = getString(R.string.ui_fine_plus_symbol)
            textSize = 24f
            typeface = lightTypeface
            setTextColor(UiPalette.TEXT_PRIMARY)
            gravity = Gravity.CENTER
            background = makeCircleRippleButtonBackground(
                UiPalette.SURFACE,
                UiPalette.STROKE,
                dpInt(1),
                0x33FFB45A
            )
            setPadding(0, 0, 0, 0)
            contentDescription = getString(R.string.ui_fine_plus)
            setOnClickListener {
                if (controlsEnabled) onFineStep(FINE_STEP)
            }
        }
        val label = TextView(this).apply {
            text = getString(R.string.ui_fine_label)
            textSize = 12f
            typeface = regularTypeface
            setTextColor(UiPalette.TEXT_SECONDARY)
            includeFontPadding = false
            letterSpacing = 0.04f
        }
        row.addView(minusButton, LinearLayout.LayoutParams(dpInt(48), dpInt(48)))
        row.addView(
            label,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dpInt(18)
                marginEnd = dpInt(18)
            }
        )
        row.addView(plusButton, LinearLayout.LayoutParams(dpInt(48), dpInt(48)))
        return row
    }

    private fun buildExtremeCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setShape(GradientDrawable.RECTANGLE)
                setCornerRadius(dpFloat(20f))
                setColor(UiPalette.SURFACE_RAISED)
                setStroke(dpInt(1), UiPalette.STROKE_SOFT)
            }
            setPadding(dpInt(16), dpInt(15), dpInt(16), dpInt(14))
        }
        cardTitle = TextView(this).apply {
            textSize = 14f
            typeface = mediumTypeface
            setTextColor(UiPalette.TEXT_PRIMARY)
            includeFontPadding = false
            letterSpacing = 0.01f
        }
        cardDesc = TextView(this).apply {
            textSize = 12f
            typeface = regularTypeface
            setTextColor(UiPalette.TEXT_SECONDARY)
            includeFontPadding = false
            setLineSpacing(dpFloat(3f), 1f)
        }
        cardHint = TextView(this).apply {
            text = getString(R.string.ui_extreme_hint_restricted)
            textSize = 11f
            typeface = regularTypeface
            setTextColor(0xFF6C7787.toInt())
            includeFontPadding = false
            setLineSpacing(dpFloat(2f), 1f)
            visibility = View.GONE
        }
        cardAction = Button(this).flatten().apply {
            text = getString(R.string.ui_extreme_action)
            textSize = 13f
            typeface = mediumTypeface
            setTextColor(UiPalette.ACCENT)
            gravity = Gravity.CENTER
            background = makeRoundRectRipple(
                0x1AFFB45A,
                0,
                0,
                dpFloat(12f),
                0x40FFB45A
            )
            setPadding(dpInt(16), 0, dpInt(16), 0)
            contentDescription = getString(R.string.ui_extreme_action_desc)
            visibility = View.GONE
            setOnClickListener {
                if (controlsEnabled) onExtremeActionClick()
            }
        }
        card.addView(cardTitle)
        card.addView(
            cardDesc,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpInt(6) }
        )
        card.addView(
            cardHint,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dpInt(8) }
        )
        card.addView(
            cardAction,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dpInt(48)
            ).apply {
                gravity = Gravity.END
                topMargin = dpInt(4)
            }
        )
        return card
    }

    private fun buildMainButton(): Button {
        primaryBg = makeGradientRoundRectRipple(
            UiPalette.ACCENT,
            UiPalette.ACCENT_STRONG,
            dpFloat(18f),
            0x40FFFFFF
        )
        stopBg = makeRoundRectRipple(
            UiPalette.SURFACE,
            0x66FFB45A,
            dpInt(1),
            dpFloat(18f),
            0x33FFB45A
        )
        mainButton = Button(this).flatten().apply {
            textSize = 16f
            typeface = mediumTypeface
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 0)
            setOnClickListener { onMainButtonClick() }
        }
        return mainButton
    }

    private fun buildSupportEntry(): Button = Button(this).flatten().apply {
        text = getString(R.string.ui_support_entry)
        textSize = 12f
        typeface = mediumTypeface
        setTextColor(UiPalette.ACCENT)
        gravity = Gravity.CENTER
        background = makeRoundRectRipple(
            0x14FFB45A,
            0x33FFB45A,
            dpInt(1),
            dpFloat(999f),
            0x33FFB45A
        )
        setPadding(dpInt(18), 0, dpInt(18), 0)
        contentDescription = getString(R.string.ui_support_entry_desc)
        setOnClickListener { showSupportDialog() }
    }

    private fun showSupportDialog() {
        if (isFinishing || isDestroyed) return
        supportDialog?.dismiss()
        val dialog = SupportDialog.show(this)
        supportDialog = dialog
        dialog.setOnDismissListener {
            if (supportDialog === dialog) supportDialog = null
        }
    }

    private fun buildFooter(): View {
        return TextView(this).apply {
            text = getString(R.string.ui_footer)
            textSize = 11f
            typeface = regularTypeface
            setTextColor(UiPalette.TEXT_TERTIARY)
            gravity = Gravity.CENTER
            includeFontPadding = false
            letterSpacing = 0.04f
        }
    }

    // ---------------------------------------------------------------------
    // 状态渲染（全部幂等，仅在内容变化时改视图）
    // ---------------------------------------------------------------------

    private fun applyState(newState: DimService.DimState) {
        state = newState
        if (requestInFlight) {
            val resolved = when (pendingAction) {
                PENDING_START -> newState.active
                PENDING_STOP -> !newState.active
                else -> false
            }
            if (resolved) clearPendingRequest()
        }
        if (newState.active) {
            // 服务已激活时不再需要排队开启
            startWhenBound = false
        }

        val max = newState.maxTenths.coerceAtLeast(0)
        if (dial.maxTenths != max) {
            dial.maxTenths = max
        }
        if (dial.isDragging) {
            desiredLevelTenths = dial.levelTenths
        } else {
            val authoritative = newState.levelTenths.coerceIn(0, max)
            if (dial.levelTenths != authoritative) {
                dial.setLevelValue(authoritative, fromUser = false)
            }
            desiredLevelTenths = dial.levelTenths
        }

        rebuildPresetsIfNeeded()
        renderPresets()
        renderFineButtons()
        renderStatus()
        renderExtremeCard()
        renderMainButton()
    }

    private fun presetValuesFor(max: Int): List<Int> {
        val candidates = if (max >= DimMath.MAX_TENTHS) {
            intArrayOf(500, 800, 900, 950, 990, 995)
        } else {
            intArrayOf(300, 500, 650, 750, max)
        }
        return candidates.filter { it in 1..max }.distinct().sorted()
    }

    private fun rebuildPresetsIfNeeded() {
        val max = state.maxTenths
        if (presetRowBuilt && max == presetMaxBuilt) return
        presetRowBuilt = true
        presetMaxBuilt = max
        val newValues = presetValuesFor(max)
        presetRow.removeAllViews()
        presetItems.clear()
        presetScroll.visibility = if (newValues.isEmpty()) View.GONE else View.VISIBLE

        val density = resources.displayMetrics.density
        newValues.forEachIndexed { index, value ->
            val pill = Button(this).flatten().apply {
                text = DimMath.formatPercent(value)
                textSize = 13f
                typeface = regularTypeface
                setTextColor(UiPalette.TEXT_ON_SURFACE)
                gravity = Gravity.CENTER
                contentDescription = getString(
                    R.string.ui_preset_desc,
                    DimMath.formatPercent(value)
                )
            }
            val selectedBg = makePillBackground(true, density)
            val unselectedBg = makePillBackground(false, density)
            pill.background = unselectedBg
            pill.setPadding(dpInt(14), 0, dpInt(14), 0)
            pill.setOnClickListener {
                if (controlsEnabled) userSetLevel(value)
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dpInt(48)
            )
            if (index > 0) lp.marginStart = dpInt(4)
            if (index == newValues.lastIndex) lp.marginEnd = dpInt(4)
            presetRow.addView(pill, lp)
            presetItems.add(PresetItem(value, pill, selectedBg, unselectedBg))
        }
    }

    private fun renderPresets() {
        val enabled = controlsEnabled
        for (item in presetItems) {
            val pill = item.pill
            val selected = item.value == desiredLevelTenths
            if (pill.isSelected != selected) {
                pill.isSelected = selected
                pill.background = if (selected) item.selectedBg else item.unselectedBg
                pill.setTextColor(if (selected) UiPalette.ACCENT_SOFT else UiPalette.TEXT_ON_SURFACE)
                pill.typeface = if (selected) boldTypeface else regularTypeface
                pill.setPadding(dpInt(14), 0, dpInt(14), 0)
            }
            if (pill.isEnabled != enabled) {
                pill.isEnabled = enabled
                pill.isClickable = enabled
                pill.alpha = if (enabled) 1f else 0.55f
            }
        }
    }

    private fun renderFineButtons() {
        val max = state.maxTenths.coerceAtLeast(0)
        val current = desiredLevelTenths.coerceIn(0, max)
        val minusEnabled = controlsEnabled && current > 0
        val plusEnabled = controlsEnabled && current < max
        applyFineButtonState(minusButton, minusEnabled)
        applyFineButtonState(plusButton, plusEnabled)
    }

    private fun applyFineButtonState(button: Button, enabled: Boolean) {
        if (button.isEnabled != enabled) {
            button.isEnabled = enabled
            button.isClickable = enabled
        }
        val alpha = if (enabled) 1f else 0.32f
        if (button.alpha != alpha) button.alpha = alpha
    }

    private fun renderStatus() {
        val active = state.active
        val extreme = active &&
            state.extremeAvailable &&
            state.maxTenths >= DimMath.MAX_TENTHS
        val key = (if (active) 2 else 0) + (if (extreme) 1 else 0)
        if (key == statusKey) return
        statusKey = key
        when {
            extreme -> {
                statusText.text = getString(R.string.ui_status_running_extreme)
                statusText.setTextColor(UiPalette.ACCENT_SOFT)
                setStatusDotColor(UiPalette.ACCENT)
            }

            active -> {
                statusText.text = getString(R.string.ui_status_running)
                statusText.setTextColor(0xFFF1E6D4.toInt())
                setStatusDotColor(UiPalette.ACCENT)
            }

            else -> {
                statusText.text = getString(R.string.ui_status_off)
                statusText.setTextColor(UiPalette.TEXT_STATUS_OFF)
                setStatusDotColor(0xFF5A6474.toInt())
            }
        }
    }

    private fun setStatusDotColor(color: Int) {
        (statusDot.background as? GradientDrawable)?.setColor(color)
    }

    private fun renderExtremeCard() {
        val max = state.maxTenths.coerceAtLeast(0)
        val unlocked = max >= DimMath.MAX_TENTHS && state.extremeAvailable
        val mode = when {
            unlocked -> ExtremeMode.UNLOCKED
            max >= DimMath.MAX_TENTHS -> ExtremeMode.SUPPORTED
            else -> ExtremeMode.LOCKED
        }
        val key = mode.ordinal * 100000 + if (mode == ExtremeMode.LOCKED) max else 0
        if (key == extremeKey) return
        extremeKey = key
        when (mode) {
            ExtremeMode.UNLOCKED -> {
                cardTitle.text = getString(R.string.ui_extreme_title_unlocked)
                cardDesc.text = getString(R.string.ui_extreme_desc_unlocked)
                cardHint.visibility = View.GONE
                cardAction.visibility = View.GONE
            }

            ExtremeMode.SUPPORTED -> {
                cardTitle.text = getString(R.string.ui_extreme_title_supported)
                cardDesc.text = getString(R.string.ui_extreme_desc_supported)
                cardHint.visibility = View.GONE
                cardAction.visibility = View.GONE
            }

            ExtremeMode.LOCKED -> {
                cardTitle.text = getString(R.string.ui_extreme_title_locked)
                cardDesc.text = getString(
                    R.string.ui_extreme_desc_locked,
                    DimMath.formatPercent(max)
                )
                cardHint.visibility = View.VISIBLE
                cardAction.visibility = View.VISIBLE
            }
        }
    }

    private fun renderMainButton() {
        val mode = when {
            !state.canStart -> MainButtonMode.GRANT
            state.active -> MainButtonMode.STOP
            else -> MainButtonMode.START
        }
        if (mode != mainButtonMode) {
            mainButtonMode = mode
            mainButton.text = getString(
                when (mode) {
                    MainButtonMode.GRANT -> R.string.ui_btn_grant
                    MainButtonMode.START -> R.string.ui_btn_start
                    MainButtonMode.STOP -> R.string.ui_btn_stop
                }
            )
            mainButton.background = when (mode) {
                MainButtonMode.STOP -> stopBg
                else -> primaryBg
            }
            if (mode == MainButtonMode.STOP) {
                mainButton.setTextColor(UiPalette.TEXT_PRIMARY)
                mainButton.typeface = mediumTypeface
            } else {
                mainButton.setTextColor(UiPalette.BUTTON_TEXT_DARK)
                mainButton.typeface = boldTypeface
            }
            mainButton.setPadding(0, 0, 0, 0)
        }
        val enabled = controlsEnabled && !requestInFlight && !startWhenBound &&
            !startAfterNotifPermission
        if (mainButton.isEnabled != enabled) {
            mainButton.isEnabled = enabled
            mainButton.isClickable = enabled
        }
        val alpha = if (enabled) 1f else 0.4f
        if (mainButton.alpha != alpha) mainButton.alpha = alpha
    }

    private fun setControlsEnabled(enabled: Boolean) {
        controlsEnabled = enabled
        dial.isEnabled = enabled
        renderPresets()
        renderFineButtons()
        renderMainButton()
    }

    // ---------------------------------------------------------------------
    // 用户操作
    // ---------------------------------------------------------------------

    private fun onDialLevelChange(tenths: Int) {
        val max = state.maxTenths.coerceAtLeast(0)
        val target = tenths.coerceIn(0, max)
        desiredLevelTenths = target
        renderPresets()
        renderFineButtons()
        val local = binder ?: return
        try {
            local.setLevel(target)
        } catch (e: RuntimeException) {
            // 服务异常时保持本地显示，等待下次状态同步
        }
    }

    private fun onDialLevelFinished() {
        val local = binder ?: return
        val fresh = try {
            local.getState()
        } catch (e: RuntimeException) {
            null
        }
        if (fresh != null) applyState(fresh)
    }

    private fun onMainButtonClick() {
        if (!controlsEnabled || requestInFlight || startWhenBound ||
            startAfterNotifPermission
        ) {
            return
        }
        val current = state
        when {
            !current.canStart -> openOverlaySettings()
            current.active -> requestStopDim()
            else -> requestStartWithPermission()
        }
    }

    private fun onFineStep(delta: Int) {
        val max = state.maxTenths.coerceAtLeast(0)
        val current = desiredLevelTenths.coerceIn(0, max)
        val target = (current + delta).coerceIn(0, max)
        if (target == current) return
        desiredLevelTenths = target
        dial.setLevelValue(target, fromUser = false)
        renderPresets()
        renderFineButtons()
        val local = binder ?: return
        val updated = try {
            local.stepLevel(delta)
        } catch (e: RuntimeException) {
            null
        }
        if (updated != null) applyState(updated)
    }

    private fun userSetLevel(tenths: Int) {
        val max = state.maxTenths.coerceAtLeast(0)
        val target = tenths.coerceIn(0, max)
        desiredLevelTenths = target
        dial.setLevelValue(target, fromUser = false)
        renderPresets()
        renderFineButtons()
        val local = binder ?: return
        val updated = try {
            local.setLevel(target)
        } catch (e: RuntimeException) {
            null
        }
        if (updated != null) applyState(updated)
    }

    private fun onExtremeActionClick() {
        openAccessibilitySettings()
    }

    // ---------------------------------------------------------------------
    // 主按钮请求流程
    // ---------------------------------------------------------------------

    private fun requestStartWithPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !notifPermissionRequested &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionRequested = true
            awaitingNotifPermission = true
            startAfterNotifPermission = true
            requestInFlight = true
            pendingAction = PENDING_START
            renderMainButton()
            try {
                requestPermissions(
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    REQ_NOTIF
                )
            } catch (e: RuntimeException) {
                awaitingNotifPermission = false
                continueStartAfterPermission()
            }
            return
        }
        startDim()
    }

    /** 权限结果（或请求异常）后继续用户已确认的开启动作；不依赖此刻是否已绑定。 */
    private fun continueStartAfterPermission() {
        if (!startAfterNotifPermission) return
        startAfterNotifPermission = false
        awaitingNotifPermission = false
        clearPendingRequest()
        if (isFinishing || isDestroyed) return
        if (state.active) {
            renderMainButton()
            return
        }
        if (binder == null) {
            startWhenBound = true
            renderMainButton()
            return
        }
        startDim()
    }

    /** 服务重新连接后补做因权限等待/生命周期切换而排队的开启动作。 */
    private fun resumeQueuedStartIfNeeded() {
        if (state.active) {
            // 权限等待期间服务已被激活：清除所有待启动意图，避免重复开启
            startWhenBound = false
            startAfterNotifPermission = false
            awaitingNotifPermission = false
            renderMainButton()
            return
        }
        val queuedAfterPermission = startAfterNotifPermission
        val queuedForBind = startWhenBound
        if (!queuedAfterPermission && !queuedForBind) return
        startWhenBound = false
        if (queuedAfterPermission) {
            // Activity was recreated while the notification-permission prompt was pending. The
            // request callback may land on the new instance (or not at all), and starting does
            // not depend on the grant result, so continue now instead of waiting forever.
            startAfterNotifPermission = false
            awaitingNotifPermission = false
            if (requestInFlight) {
                startWhenBound = true
                renderMainButton()
                return
            }
            startDim()
            return
        }
        if (requestInFlight) {
            renderMainButton()
            return
        }
        startDim()
    }

    private fun startDim() {
        if (requestInFlight) return
        val local = binder
        if (local == null) {
            clearPendingRequest()
            startWhenBound = true
            renderMainButton()
            return
        }
        requestInFlight = true
        pendingAction = PENDING_START
        renderMainButton()
        val started = try {
            // Do not send the currently effective (possibly clamped) level as an explicit
            // override: the service already stores the user's desired level and preserves it while
            // the accessibility host is temporarily unavailable.
            DimService.requestStart(this)
        } catch (e: RuntimeException) {
            false
        }
        if (!started) {
            clearPendingRequest()
            renderMainButton()
            toast(R.string.ui_toast_start_failed)
        } else if (requestInFlight) {
            scheduleTimeout(TIMEOUT_START_MS)
        }
    }

    private fun requestStopDim() {
        if (binder == null) {
            renderMainButton()
            return
        }
        requestInFlight = true
        pendingAction = PENDING_STOP
        renderMainButton()
        val stopped = try {
            DimService.requestStop(this)
        } catch (e: RuntimeException) {
            false
        }
        if (!stopped) {
            clearPendingRequest()
            renderMainButton()
            toast(R.string.ui_toast_stop_failed)
        } else if (requestInFlight) {
            scheduleTimeout(TIMEOUT_STOP_MS)
        }
    }

    private fun scheduleTimeout(delayMs: Long) {
        cancelTimeout()
        val runnable = Runnable {
            timeoutRunnable = null
            if (!requestInFlight) return@Runnable
            val fresh = try {
                binder?.refreshHost()
            } catch (e: RuntimeException) {
                null
            }
            clearPendingRequest()
            if (fresh != null) {
                applyState(fresh)
            } else {
                applyState(DimService.peekState(this))
            }
            renderMainButton()
        }
        timeoutRunnable = runnable
        handler.postDelayed(runnable, delayMs)
    }

    private fun clearPendingRequest() {
        requestInFlight = false
        pendingAction = PENDING_NONE
        cancelTimeout()
    }

    private fun cancelTimeout() {
        timeoutRunnable?.let { handler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    // ---------------------------------------------------------------------
    // 系统设置跳转 / 提示
    // ---------------------------------------------------------------------

    private fun tryStartActivity(intent: Intent): Boolean {
        return try {
            startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    private fun openOverlaySettings() {
        val withPackage = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        if (tryStartActivity(withPackage)) return
        if (tryStartActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))) return
        toast(R.string.ui_toast_settings_unavailable)
    }

    private fun openAccessibilitySettings() {
        if (tryStartActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) return
        toast(R.string.ui_toast_accessibility_unavailable)
    }

    private fun toast(resId: Int) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    }

    private fun dpInt(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun dpFloat(value: Float): Float = value * resources.displayMetrics.density

    companion object {
        private const val REQ_NOTIF = 4101
        private const val PENDING_NONE = 0
        private const val PENDING_START = 1
        private const val PENDING_STOP = 2
        private const val TIMEOUT_START_MS = 900L
        private const val TIMEOUT_STOP_MS = 1500L
        private const val FINE_STEP = 1
        private const val MAX_CONTENT_DP = 440
        private const val KEY_START_AFTER_NOTIF = "anmu.start_after_notif"
        private const val KEY_START_WHEN_BOUND = "anmu.start_when_bound"
        private const val KEY_NOTIF_REQUESTED = "anmu.notif_requested"
        private const val KEY_AWAITING_NOTIF = "anmu.awaiting_notif"
    }
}
