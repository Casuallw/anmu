package com.anmu.dimmer.service

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import com.anmu.dimmer.accessibility.DimAccessibilityService
import com.anmu.dimmer.core.DimMath

data class OverlayHost(
    val context: Context,
    val windowType: Int,
    val trusted: Boolean,
    val maxTenths: Int
)

object OverlayHosts {
    /**
     * Maximum safe opacity for an untrusted application overlay on this device, in tenths of a
     * percent. Does not check overlay permission.
     */
    fun standardMaxTenths(context: Context): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return DimMath.MAX_TENTHS
        val cap: Float? = try {
            val app = context.applicationContext ?: context
            app.getSystemService(InputManager::class.java)?.maximumObscuringOpacityForTouch
        } catch (e: RuntimeException) {
            null
        }
        return DimMath.safeStandardMaxTenths(cap, api31Plus = true)
    }

    fun standardHostOrNull(context: Context): OverlayHost? {
        val app = context.applicationContext ?: context
        if (!Settings.canDrawOverlays(app)) return null
        val max = standardMaxTenths(app)
        if (max <= 0) return null
        return OverlayHost(
            context = app,
            windowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            trusted = false,
            maxTenths = max
        )
    }

    fun accessibilityHostOrNull(): OverlayHost? {
        val service = DimAccessibilityService.activeInstance ?: return null
        return OverlayHost(
            context = service,
            windowType = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            trusted = true,
            maxTenths = DimMath.MAX_TENTHS
        )
    }

    fun resolve(context: Context): OverlayHost? =
        accessibilityHostOrNull() ?: standardHostOrNull(context.applicationContext ?: context)

    fun canStart(context: Context): Boolean = resolve(context) != null
}
