package com.anmu.dimmer.core

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure Kotlin dimming math. Must stay free of Android dependencies so it can be unit tested on
 * the JVM.
 */
object DimMath {
    const val MAX_TENTHS: Int = 995
    const val DEFAULT_LEVEL_TENTHS: Int = 500
    const val FINE_STEP_TENTHS: Int = 1
    const val COARSE_STEP_TENTHS: Int = 5
    const val NOTIFICATION_STEP_TENTHS: Int = 50

    fun clamp(tenths: Int, maxTenths: Int = MAX_TENTHS): Int {
        val upper = maxTenths.coerceIn(0, MAX_TENTHS)
        return tenths.coerceIn(0, upper)
    }

    fun alphaFor(tenths: Int): Float = tenths.coerceIn(0, 1000) / 1000f

    fun formatPercent(tenths: Int): String =
        String.format(Locale.US, "%.1f%%", tenths.coerceIn(0, 1000) / 10.0)

    fun safeStandardMaxTenths(touchCap: Float?, api31Plus: Boolean): Int {
        if (!api31Plus) return MAX_TENTHS
        val cap = if (touchCap == null || touchCap.isNaN()) 0.8f else touchCap
        val bounded = minOf(0.8f, cap.coerceAtLeast(0f))
        val safe = bounded - 0.001f
        if (safe <= 0f) return 0
        return (safe * 1000f).roundToInt().coerceIn(0, MAX_TENTHS)
    }
}
