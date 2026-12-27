package com.anmu.dimmer.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View.MeasureSpec
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout

/** 统一的界面配色（与 colors.xml 保持一致）。 */
internal object UiPalette {
    val BG_TOP: Int = 0xFF070A0F.toInt()
    val BG_MID: Int = 0xFF0A0F17.toInt()
    val BG_BOTTOM: Int = 0xFF0E131C.toInt()

    val SURFACE: Int = 0xFF141B26.toInt()
    val SURFACE_RAISED: Int = 0xFF101722.toInt()
    val STROKE: Int = 0xFF253040.toInt()
    val STROKE_SOFT: Int = 0xFF1E2A3A.toInt()

    val TEXT_PRIMARY: Int = 0xFFF4F1EA.toInt()
    val TEXT_SECONDARY: Int = 0xFF8C94A3.toInt()
    val TEXT_TERTIARY: Int = 0xFF5F6978.toInt()
    val TEXT_LABEL: Int = 0xFF7F8796.toInt()
    val TEXT_ON_SURFACE: Int = 0xFFB9C0CC.toInt()
    val TEXT_STATUS_OFF: Int = 0xFF9AA3B0.toInt()

    val ACCENT: Int = 0xFFFFB45A.toInt()
    val ACCENT_STRONG: Int = 0xFFFF7A3D.toInt()
    val ACCENT_SOFT: Int = 0xFFFFD9A8.toInt()
    val BUTTON_TEXT_DARK: Int = 0xFF1A1206.toInt()

    val DIAL_TRACK: Int = 0xFF1A2331.toInt()
    val DIAL_RIM: Int = 0x592C3A4D
    val DIAL_TICK_OFF: Int = 0xFF36424F.toInt()
    val DIAL_TEXT_LABEL: Int = 0xFF7F8796.toInt()
    val DIAL_TEXT_HINT: Int = 0xFF5E6878.toInt()
    val DIAL_TEXT_PCT: Int = 0xFFC4B39C.toInt()
    val DIAL_KNOB_RING: Int = 0xFF0A0E14.toInt()
    val DIAL_KNOB_DISABLED: Int = 0xFF8A93A3.toInt()
}

internal fun Context.dpInt(value: Int): Int =
    (value * resources.displayMetrics.density + 0.5f).toInt()

internal fun Context.dpFloat(value: Float): Float =
    value * resources.displayMetrics.density

/** 让 Button 回到纯自定义背景的最小状态，去掉平台抬升与默认内边距。 */
internal fun Button.flatten(): Button = apply {
    isAllCaps = false
    stateListAnimator = null
    minWidth = 0
    minimumWidth = 0
    minHeight = 0
    minimumHeight = 0
    backgroundTintList = null
    includeFontPadding = false
    elevation = 0f
    setPadding(0, 0, 0, 0)
}

internal fun makeCircleRippleButtonBackground(
    fillColor: Int,
    strokeColor: Int,
    strokeWidthPx: Int,
    rippleColor: Int
): Drawable {
    val content = GradientDrawable().apply {
        setShape(GradientDrawable.OVAL)
        setColor(fillColor)
        if (strokeWidthPx > 0) setStroke(strokeWidthPx, strokeColor)
    }
    val mask = GradientDrawable().apply {
        setShape(GradientDrawable.OVAL)
        setColor(Color.WHITE)
    }
    return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
}

internal fun makeRoundRectRipple(
    fillColor: Int,
    strokeColor: Int,
    strokeWidthPx: Int,
    radiusPx: Float,
    rippleColor: Int
): Drawable {
    val content = GradientDrawable().apply {
        setShape(GradientDrawable.RECTANGLE)
        setCornerRadius(radiusPx)
        setColor(fillColor)
        if (strokeWidthPx > 0) setStroke(strokeWidthPx, strokeColor)
    }
    val mask = GradientDrawable().apply {
        setShape(GradientDrawable.RECTANGLE)
        setCornerRadius(radiusPx)
        setColor(Color.WHITE)
    }
    return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
}

internal fun makeGradientRoundRectRipple(
    startColor: Int,
    endColor: Int,
    radiusPx: Float,
    rippleColor: Int
): Drawable {
    val content = GradientDrawable().apply {
        setShape(GradientDrawable.RECTANGLE)
        setCornerRadius(radiusPx)
        setOrientation(GradientDrawable.Orientation.TL_BR)
        setColors(intArrayOf(startColor, endColor))
    }
    val mask = GradientDrawable().apply {
        setShape(GradientDrawable.RECTANGLE)
        setCornerRadius(radiusPx)
        setColor(Color.WHITE)
    }
    return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
}

/**
 * 预设胶囊背景：48dp 的点击区域里绘制一枚 40dp 高的胶囊，视觉更轻，
 * 同时保留 48dp 触控高度。选中态使用暖色半透明底与暖橙描边。
 */
internal fun makePillBackground(selected: Boolean, density: Float): Drawable {
    val radiusPx = 999f * density
    val strokePx = (1f * density + 0.5f).toInt().coerceAtLeast(1)
    val fill = if (selected) 0x33FFB45A else UiPalette.SURFACE
    val stroke = if (selected) UiPalette.ACCENT else UiPalette.STROKE
    val content = GradientDrawable().apply {
        setShape(GradientDrawable.RECTANGLE)
        setCornerRadius(radiusPx)
        setColor(fill)
        setStroke(strokePx, stroke)
    }
    val mask = GradientDrawable().apply {
        setShape(GradientDrawable.RECTANGLE)
        setCornerRadius(radiusPx)
        setColor(Color.WHITE)
    }
    val rippleColor = if (selected) 0x40FFD79A else 0x26FFFFFF
    val ripple = RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    val inset = (4f * density + 0.5f).toInt()
    return InsetDrawable(ripple, 0, inset, 0, inset)
}

/** 全屏静态背景：纵向深空渐变 + 表盘后方极淡的暖色径向光晕。无动画。 */
internal class BackdropLayout(context: Context) : FrameLayout(context) {
    private val bgPaint = Paint()
    private val glowPaint = Paint()

    init {
        setWillNotDraw(false)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        bgPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            h.toFloat(),
            intArrayOf(UiPalette.BG_TOP, UiPalette.BG_MID, UiPalette.BG_BOTTOM),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        glowPaint.shader = RadialGradient(
            w * 0.5f,
            h * 0.30f,
            maxOf(w, h) * 0.55f,
            intArrayOf(0x1FFFA25A, 0x0CFF8A3D, 0x00FF8A3D),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        canvas.drawRect(0f, 0f, w, h, glowPaint)
    }
}

/** 内容列：按可用宽度撑满，但在大屏/横屏上限制最大宽度并居中由父容器负责。 */
internal class MaxWidthLinearLayout(context: Context) : LinearLayout(context) {
    var maxWidthPx: Int = Int.MAX_VALUE
        set(value) {
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val mode = MeasureSpec.getMode(widthMeasureSpec)
        if (mode != MeasureSpec.UNSPECIFIED) {
            val available = MeasureSpec.getSize(widthMeasureSpec)
            val target = if (maxWidthPx < available) maxWidthPx else available
            val capped = MeasureSpec.makeMeasureSpec(target, MeasureSpec.EXACTLY)
            super.onMeasure(capped, heightMeasureSpec)
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
}
