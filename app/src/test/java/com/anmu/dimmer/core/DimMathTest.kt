package com.anmu.dimmer.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/**
 * Pure-JVM contract tests for [DimMath] (docs/DESIGN.md §4.1).
 * No Android framework classes are referenced here.
 */
class DimMathTest {

    // ---- constants ----

    @Test
    fun constantsMatchContract() {
        assertEquals(995, DimMath.MAX_TENTHS)
        assertEquals(500, DimMath.DEFAULT_LEVEL_TENTHS)
        assertEquals(1, DimMath.FINE_STEP_TENTHS)
        assertEquals(5, DimMath.COARSE_STEP_TENTHS)
        assertEquals(50, DimMath.NOTIFICATION_STEP_TENTHS)
    }

    // ---- clamp ----

    @Test
    fun clampDefaultCapIs995() {
        assertEquals(0, DimMath.clamp(0))
        assertEquals(1, DimMath.clamp(1))
        assertEquals(500, DimMath.clamp(500))
        assertEquals(994, DimMath.clamp(994))
        assertEquals(995, DimMath.clamp(995))
        assertEquals(995, DimMath.clamp(996))
        assertEquals(995, DimMath.clamp(2000))
    }

    @Test
    fun clampNegativeTenthsBecomesZero() {
        assertEquals(0, DimMath.clamp(-1))
        assertEquals(0, DimMath.clamp(-100))
        assertEquals(0, DimMath.clamp(Int.MIN_VALUE))
    }

    @Test
    fun clampHonorsCustomMaxWithinContractRange() {
        assertEquals(0, DimMath.clamp(100, 0))
        assertEquals(0, DimMath.clamp(0, 0))
        assertEquals(0, DimMath.clamp(-1, 0))

        assertEquals(1, DimMath.clamp(1, 1))
        assertEquals(1, DimMath.clamp(5, 1))
        assertEquals(0, DimMath.clamp(-3, 1))

        assertEquals(3, DimMath.clamp(3, 5))
        assertEquals(5, DimMath.clamp(5, 5))
        assertEquals(5, DimMath.clamp(9, 5))

        assertEquals(798, DimMath.clamp(798, 799))
        assertEquals(799, DimMath.clamp(800, 799))
        assertEquals(799, DimMath.clamp(799, 799))

        assertEquals(995, DimMath.clamp(995, 995))
        assertEquals(995, DimMath.clamp(996, 995))
    }

    @Test
    fun clampCapsCustomMaxAbove995() {
        assertEquals(900, DimMath.clamp(900, 2000))
        assertEquals(995, DimMath.clamp(996, 2000))
        assertEquals(995, DimMath.clamp(1000, 2000))
        assertEquals(995, DimMath.clamp(5000, 2000))
    }

    @Test
    fun clampNegativeMaxReturnsZero() {
        assertEquals(0, DimMath.clamp(500, -1))
        assertEquals(0, DimMath.clamp(50, -10))
        assertEquals(0, DimMath.clamp(0, -1))
        assertEquals(0, DimMath.clamp(995, Int.MIN_VALUE))
    }

    // ---- alphaFor ----

    @Test
    fun alphaForMapsTenthsToWindowAlpha() {
        assertEquals(0f, DimMath.alphaFor(0), 1e-6f)
        assertEquals(0.001f, DimMath.alphaFor(1), 1e-6f)
        assertEquals(0.5f, DimMath.alphaFor(500), 1e-6f)
        assertEquals(0.799f, DimMath.alphaFor(799), 1e-6f)
        assertEquals(0.995f, DimMath.alphaFor(995), 1e-6f)
        assertEquals(1f, DimMath.alphaFor(1000), 1e-6f)
    }

    @Test
    fun alphaForClampsToUnitRange() {
        assertEquals(0f, DimMath.alphaFor(-1), 1e-6f)
        assertEquals(0f, DimMath.alphaFor(-500), 1e-6f)
        assertEquals(0f, DimMath.alphaFor(Int.MIN_VALUE), 1e-6f)
        assertEquals(1f, DimMath.alphaFor(1001), 1e-6f)
        assertEquals(1f, DimMath.alphaFor(2000), 1e-6f)
        assertEquals(1f, DimMath.alphaFor(Int.MAX_VALUE), 1e-6f)
    }

    // ---- formatPercent ----

    @Test
    fun formatPercentStandardValues() {
        assertEquals("0.0%", DimMath.formatPercent(0))
        assertEquals("0.1%", DimMath.formatPercent(1))
        assertEquals("1.0%", DimMath.formatPercent(10))
        assertEquals("50.0%", DimMath.formatPercent(500))
        assertEquals("79.9%", DimMath.formatPercent(799))
        assertEquals("99.5%", DimMath.formatPercent(995))
        assertEquals("100.0%", DimMath.formatPercent(1000))
    }

    @Test
    fun formatPercentAlwaysHasOneDecimalWithDot() {
        assertEquals("0.9%", DimMath.formatPercent(9))
        assertEquals("9.9%", DimMath.formatPercent(99))
        assertEquals("10.1%", DimMath.formatPercent(101))
        assertEquals("99.9%", DimMath.formatPercent(999))
        assertEquals("0.0%", DimMath.formatPercent(0))
    }

    @Test
    fun formatPercentClampsOutOfRangeValues() {
        assertEquals("0.0%", DimMath.formatPercent(-1))
        assertEquals("0.0%", DimMath.formatPercent(-100))
        assertEquals("0.0%", DimMath.formatPercent(Int.MIN_VALUE))
        assertEquals("100.0%", DimMath.formatPercent(1001))
        assertEquals("100.0%", DimMath.formatPercent(5000))
        assertEquals("100.0%", DimMath.formatPercent(Int.MAX_VALUE))
    }

    @Test
    fun formatPercentUsesEnglishDecimalPointRegardlessOfDefaultLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("99.5%", DimMath.formatPercent(995))
            assertEquals("0.1%", DimMath.formatPercent(1))
            assertEquals("100.0%", DimMath.formatPercent(1000))
        } finally {
            Locale.setDefault(previous)
        }
    }

    // ---- safeStandardMaxTenths ----

    @Test
    fun safeStandardMaxAlways995BelowApi31() {
        assertEquals(995, DimMath.safeStandardMaxTenths(null, api31Plus = false))
        assertEquals(995, DimMath.safeStandardMaxTenths(0f, api31Plus = false))
        assertEquals(995, DimMath.safeStandardMaxTenths(0.3f, api31Plus = false))
        assertEquals(995, DimMath.safeStandardMaxTenths(0.8f, api31Plus = false))
        assertEquals(995, DimMath.safeStandardMaxTenths(1f, api31Plus = false))
        assertEquals(995, DimMath.safeStandardMaxTenths(-1f, api31Plus = false))
        assertEquals(995, DimMath.safeStandardMaxTenths(Float.NaN, api31Plus = false))
    }

    @Test
    fun safeStandardMaxNullAndNaNTreatedAsPoint8() {
        assertEquals(799, DimMath.safeStandardMaxTenths(null, api31Plus = true))
        assertEquals(799, DimMath.safeStandardMaxTenths(Float.NaN, api31Plus = true))
    }

    @Test
    fun safeStandardMaxCapsAtPoint8MinusSafetyMargin() {
        // 0.8f - 0.001f must round to 799, never 798.
        assertEquals(799, DimMath.safeStandardMaxTenths(0.8f, api31Plus = true))
        assertEquals(799, DimMath.safeStandardMaxTenths(0.85f, api31Plus = true))
        assertEquals(799, DimMath.safeStandardMaxTenths(1f, api31Plus = true))
    }

    @Test
    fun safeStandardMaxScalesBelowPoint8() {
        assertEquals(749, DimMath.safeStandardMaxTenths(0.75f, api31Plus = true))
        assertEquals(499, DimMath.safeStandardMaxTenths(0.5f, api31Plus = true))
        assertEquals(299, DimMath.safeStandardMaxTenths(0.3f, api31Plus = true))
        assertEquals(789, DimMath.safeStandardMaxTenths(0.79f, api31Plus = true))
        assertEquals(798, DimMath.safeStandardMaxTenths(0.799f, api31Plus = true))
        // 0.7995 - 0.001 = 0.7985; * 1000 = 798.5; roundToInt -> 799.
        assertEquals(799, DimMath.safeStandardMaxTenths(0.7995f, api31Plus = true))
    }

    @Test
    fun safeStandardMaxFloorsAtZero() {
        assertEquals(0, DimMath.safeStandardMaxTenths(0.001f, api31Plus = true))
        assertEquals(0, DimMath.safeStandardMaxTenths(0.0f, api31Plus = true))
        assertEquals(0, DimMath.safeStandardMaxTenths(-0.5f, api31Plus = true))
        assertEquals(0, DimMath.safeStandardMaxTenths(1e-9f, api31Plus = true))
        assertEquals(0, DimMath.safeStandardMaxTenths(-1f, api31Plus = true))
    }
}
