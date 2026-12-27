package com.anmu.dimmer.service

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.abs

/**
 * Owns the single dimming overlay window. Every WindowManager lookup and every overlay View is
 * built with the host's own context: an accessibility overlay must use the AccessibilityService
 * context and its View must not outlive that service instance.
 */
class OverlayController(@Suppress("UNUSED_PARAMETER") context: Context) {

    private var view: View? = null
    private var windowManager: WindowManager? = null
    private var params: WindowManager.LayoutParams? = null
    private var host: OverlayHost? = null
    private var currentAlpha: Float = 0f
    private var showing: Boolean = false

    val isShowing: Boolean
        get() = showing

    /**
     * Shows (or migrates) the overlay on [host] with window-level [alpha]. While the same host
     * stays active only the alpha is updated; otherwise the old window (and its host-context View)
     * is torn down and a fresh View(host.context) is added.
     */
    fun show(host: OverlayHost, alpha: Float): Boolean {
        val targetAlpha = alpha.coerceIn(0f, 1f)
        val currentHost = this.host
        if (showing && currentHost != null &&
            currentHost.context === host.context &&
            currentHost.windowType == host.windowType
        ) {
            return setAlpha(targetAlpha)
        }

        hide()

        val wm: WindowManager? = try {
            host.context.getSystemService(WindowManager::class.java)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to obtain WindowManager for host", e)
            null
        }
        if (wm == null) {
            clearReferences()
            return false
        }

        val newParams = createLayoutParams(host, targetAlpha)
        val overlayView = createOverlayView(host.context)
        return try {
            wm.addView(overlayView, newParams)
            view = overlayView
            windowManager = wm
            params = newParams
            this.host = host
            currentAlpha = targetAlpha
            showing = true
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to add overlay window", e)
            try {
                wm.removeViewImmediate(overlayView)
            } catch (_: RuntimeException) {
            }
            // Never hold a View whose add failed or may still be attached somewhere.
            view = null
            clearReferences()
            false
        }
    }

    fun setAlpha(alpha: Float): Boolean {
        val targetAlpha = alpha.coerceIn(0f, 1f)
        val wm = windowManager
        val v = view
        val p = params
        if (!showing || wm == null || v == null || p == null) return false
        if (abs(targetAlpha - currentAlpha) < ALPHA_EPSILON) return true

        val oldAlpha = p.alpha
        p.alpha = targetAlpha
        return try {
            wm.updateViewLayout(v, p)
            currentAlpha = targetAlpha
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to update overlay alpha", e)
            p.alpha = oldAlpha
            releaseWindow(removeView = true)
            false
        }
    }

    /**
     * Re-applies the current layout after a configuration change. Returns false when there is no
     * live window or the update failed; in both cases the controller has released all references
     * so the caller can rebuild or deactivate.
     */
    fun refreshLayout(): Boolean {
        val wm = windowManager
        val v = view
        val p = params
        if (!showing || wm == null || v == null || p == null) {
            releaseWindow(removeView = false)
            return false
        }
        return try {
            wm.updateViewLayout(v, p)
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to refresh overlay layout", e)
            releaseWindow(removeView = true)
            false
        }
    }

    fun hide() {
        releaseWindow(removeView = true)
    }

    private fun releaseWindow(removeView: Boolean) {
        val wm = windowManager
        val v = view
        if (removeView && wm != null && v != null) {
            try {
                wm.removeViewImmediate(v)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Unable to remove overlay window", e)
            }
        }
        // Always drop the View: it holds the host Context (possibly an AccessibilityService).
        view = null
        clearReferences()
    }

    private fun clearReferences() {
        windowManager = null
        params = null
        host = null
        showing = false
        currentAlpha = 0f
    }

    private fun createOverlayView(hostContext: Context): View {
        return View(hostContext).apply {
            setBackgroundColor(Color.BLACK)
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            filterTouchesWhenObscured = true
        }
    }

    private fun createLayoutParams(host: OverlayHost, alpha: Float): WindowManager.LayoutParams {
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            host.windowType,
            flags,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.x = 0
        p.y = 0
        p.alpha = alpha
        p.title = WINDOW_TITLE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            p.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            p.setFitInsetsTypes(0)
        }
        return p
    }

    private companion object {
        const val TAG = "AnmuCore"
        const val WINDOW_TITLE = "AnmuDimOverlay"
        const val ALPHA_EPSILON = 0.0005f
    }
}
