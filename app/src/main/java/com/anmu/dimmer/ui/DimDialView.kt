package com.anmu.dimmer.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.accessibility.AccessibilityNodeInfo
import com.anmu.dimmer.R
import com.anmu.dimmer.core.DimMath
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 270° 环形调光表盘：开口朝上，0% 在左上端，顺时针沿弧线到右上端 100%。
 * 纯静态自绘：所有 Paint / Path / RectF / Shader 复用，onDraw 不分配对象、无动画循环。
 */
class DimDialView(context: Context) : View(context) {

    /** 用户拖动/点按导致的值变化（fromUser 恒为 true）。 */
    var onLevelChangeListener: ((tenths: Int, fromUser: Boolean) -> Unit)? = null

    /** 一次拖动/点按（或无障碍调整）结束。 */
    var onLevelChangeFinished: ((tenths: Int) -> Unit)? = null

    var maxTenths: Int = DimMath.MAX_TENTHS
        set(value) {
            val clamped = value.coerceIn(0, DimMath.MAX_TENTHS)
            if (field == clamped) return
            field = clamped
            if (levelTenths > clamped) {
                levelTenths = clamped
                if (!dragging) dragTickPercent = clamped / 10
                bigText = "${clamped / 10}.${clamped % 10}"
            }
            maxHintText = context.getString(R.string.ui_dial_max_hint, DimMath.formatPercent(clamped))
            updateTextWidths()
            updateKnobPosition()
            invalidate()
        }

    /** 直接赋值不会触发回调，供 Activity 同步权威状态使用。 */
    var levelTenths: Int = DimMath.DEFAULT_LEVEL_TENTHS
        set(value) {
            val clamped = value.coerceIn(0, maxTenths.coerceAtLeast(0))
            if (field == clamped) return
            field = clamped
            if (!dragging) dragTickPercent = clamped / 10
            bigText = "${clamped / 10}.${clamped % 10}"
            updateTextWidths()
            updateKnobPosition()
            invalidate()
        }

    val isDragging: Boolean
        get() = dragging

    private val density: Float = resources.displayMetrics.density

    private fun dp(value: Float): Float = value * density

    // 几何常量（画布角度：0° = 3 点方向，顺时针为正）
    private val startAngle = 225f          // 左上端（0%）
    private val sweepAngle = 270f          // 经过左下、底部、右下到右上端
    private val gapStart = 225f            // 顶部缺口起点
    private val gapEnd = 315f              // 顶部缺口终点
    private val gapMid = 270f

    private val trackWidth = dp(12f)
    private val knobRadius = dp(10.5f)
    private val tickDotRadius = dp(1.7f)

    // 绘制工具
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = trackWidth
        color = UiPalette.DIAL_TRACK
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = dp(1f)
        color = UiPalette.DIAL_RIM
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = trackWidth
    }
    private val tickOnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = UiPalette.ACCENT
        alpha = 230
    }
    private val tickOffPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = UiPalette.DIAL_TICK_OFF
    }
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val knobRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = UiPalette.DIAL_KNOB_RING
    }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val knobDisabledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = UiPalette.DIAL_KNOB_DISABLED
    }
    private val knobHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x8CFFFDF7.toInt()
    }

    private val bigTextPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        textSize = dp(58f)
        color = UiPalette.TEXT_PRIMARY
        textAlign = Paint.Align.LEFT
        letterSpacing = -0.03f
    }
    private val pctTextPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textSize = dp(22f)
        color = UiPalette.DIAL_TEXT_PCT
        textAlign = Paint.Align.LEFT
        letterSpacing = 0.01f
    }
    private val labelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = dp(12f)
        color = UiPalette.DIAL_TEXT_LABEL
        textAlign = Paint.Align.LEFT
        letterSpacing = 0.16f
    }
    private val maxHintPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        textSize = dp(10.5f)
        color = UiPalette.DIAL_TEXT_HINT
        textAlign = Paint.Align.LEFT
        letterSpacing = 0.02f
    }

    // 几何缓存
    private val arcRect = RectF()
    private val rimRect = RectF()
    private val shaderMatrix = Matrix()
    private val tickX = FloatArray(11)
    private val tickY = FloatArray(11)
    private var centerX = 0f
    private var centerY = 0f
    private var radius = 0f
    private var haloRadius = dp(24f)
    private var knobX = 0f
    private var knobY = 0f

    // 文案缓存
    private var bigText = "50.0"
    private val pctText = "%"
    private val labelText: String = context.getString(R.string.ui_dial_label)
    private var maxHintText = ""
    private var bigTextWidth = 0f
    private var pctTextWidth = 0f
    private var labelTextWidth = 0f
    private var maxHintTextWidth = 0f
    private var bigTextX = 0f
    private var pctTextX = 0f
    private var bigBaseline = 0f
    private var labelBaseline = 0f
    private var maxHintBaseline = 0f

    // 触摸状态
    private var dragging = false
    private var dragTickPercent = 0

    init {
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        setWillNotDraw(false)
        maxHintText = context.getString(
            R.string.ui_dial_max_hint,
            DimMath.formatPercent(maxTenths)
        )
        pctTextX = 0f
        labelTextWidth = labelTextPaint.measureText(labelText)
        updateTextWidths()
    }

    // ---------------------------------------------------------------------
    // 对外 API
    // ---------------------------------------------------------------------

    fun setLevelValue(tenths: Int, fromUser: Boolean = false) {
        applyLevel(tenths, fromUser)
    }

    // ---------------------------------------------------------------------
    // 尺寸 / 几何 / 文案缓存
    // ---------------------------------------------------------------------

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val maxSide = dp(312f).toInt()
        val measuredWidth = if (widthMode == MeasureSpec.UNSPECIFIED) maxSide else widthSize
        val desiredSide = minOf(measuredWidth, maxSide)
        val measuredHeight = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.EXACTLY -> MeasureSpec.getSize(heightMeasureSpec)
            MeasureSpec.AT_MOST -> minOf(desiredSide, MeasureSpec.getSize(heightMeasureSpec))
            else -> desiredSide
        }
        setMeasuredDimension(measuredWidth, measuredHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val side = minOf(w, h).toFloat()
        centerX = w / 2f
        centerY = h / 2f
        radius = (side / 2f - dp(26f)).coerceAtLeast(dp(32f))

        arcRect.set(centerX - radius, centerY - radius, centerX + radius, centerY + radius)
        val rimRadius = radius + trackWidth / 2f - dp(0.5f)
        rimRect.set(centerX - rimRadius, centerY - rimRadius, centerX + rimRadius, centerY + rimRadius)

        val tickRadius = radius + trackWidth / 2f + dp(9f)
        for (i in 0..10) {
            val angle = Math.toRadians((startAngle - sweepAngle * (i / 10f)).toDouble())
            tickX[i] = centerX + tickRadius * cos(angle).toFloat()
            tickY[i] = centerY + tickRadius * sin(angle).toFloat()
        }

        // 进度渐变：沿 0% → 100%（#FF7A3D → #FFB45A → #FFD79A）铺满整段弧线
        val sweep = SweepGradient(
            centerX,
            centerY,
            intArrayOf(
                0xFFFFD79A.toInt(),
                0xFFFFB45A.toInt(),
                0xFFFF7A3D.toInt(),
                0xFFFF7A3D.toInt()
            ),
            floatArrayOf(0f, 135f / 360f, 270f / 360f, 1f)
        )
        shaderMatrix.setRotate(315f, centerX, centerY)
        sweep.setLocalMatrix(shaderMatrix)
        progressPaint.shader = sweep

        val scale = (side / dp(320f)).coerceIn(0.80f, 1f)

        bigTextPaint.textSize = dp(58f) * scale
        pctTextPaint.textSize = dp(22f) * scale
        labelTextPaint.textSize = dp(12f)
        maxHintPaint.textSize = dp(10.5f)

        haloRadius = dp(24f) * scale
        haloPaint.shader = RadialGradient(
            0f,
            0f,
            haloRadius,
            intArrayOf(0x80FFA94D.toInt(), 0x2EFF8A3D.toInt(), 0x00FF8A3D),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )

        knobPaint.shader = LinearGradient(
            -knobRadius,
            -knobRadius,
            knobRadius,
            knobRadius,
            intArrayOf(0xFFFFF6E4.toInt(), 0xFFFFC273.toInt(), 0xFFFF8A45.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        val bigFm = bigTextPaint.fontMetrics
        val labelFm = labelTextPaint.fontMetrics
        val hintFm = maxHintPaint.fontMetrics
        bigBaseline = centerY - dp(10f) - (bigFm.ascent + bigFm.descent) / 2f
        labelBaseline = centerY + dp(28f) - (labelFm.ascent + labelFm.descent) / 2f
        maxHintBaseline = centerY + dp(47f) - (hintFm.ascent + hintFm.descent) / 2f
        labelTextWidth = labelTextPaint.measureText(labelText)

        updateTextWidths()
        updateKnobPosition()
    }

    private fun updateTextWidths() {
        bigTextWidth = bigTextPaint.measureText(bigText)
        pctTextWidth = pctTextPaint.measureText(pctText)
        maxHintTextWidth = maxHintPaint.measureText(maxHintText)
        val gap = dp(4f)
        val total = bigTextWidth + gap + pctTextWidth
        bigTextX = centerX - total / 2f
        pctTextX = bigTextX + bigTextWidth + gap
    }

    private fun updateKnobPosition() {
        if (radius <= 0f) return
        val progress = if (maxTenths > 0) levelTenths.toFloat() / maxTenths else 0f
        val angle = Math.toRadians((startAngle - sweepAngle * progress).toDouble())
        knobX = centerX + radius * cos(angle).toFloat()
        knobY = centerY + radius * sin(angle).toFloat()
    }

    // ---------------------------------------------------------------------
    // 绘制
    // ---------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val enabled = isEnabled
        val progress = if (maxTenths > 0) levelTenths.toFloat() / maxTenths else 0f
        val layer = if (enabled) -1 else canvas.saveLayerAlpha(0f, 0f, w, h, 115)

        // 轨道与细边缘高光（开口朝上）
        val trackStart = startAngle - sweepAngle
        canvas.drawArc(arcRect, trackStart, sweepAngle, false, trackPaint)
        canvas.drawArc(rimRect, trackStart, sweepAngle, false, rimPaint)

        // 刻度点：每 10% 一颗，已点亮暖色，未点亮暗灰
        for (i in 0..10) {
            val on = i / 10f <= progress + 0.0005f
            canvas.drawCircle(tickX[i], tickY[i], tickDotRadius, if (on) tickOnPaint else tickOffPaint)
        }

        // 进度弧：从左端沿弧线顺时针延伸到当前值
        val sweep = sweepAngle * progress
        if (sweep > 0.05f) {
            canvas.drawArc(arcRect, startAngle - sweep, sweep, false, progressPaint)
        }

        // 旋钮
        if (enabled) {
            val scale = if (dragging) 1.12f else 1f
            canvas.save()
            canvas.translate(knobX, knobY)
            canvas.drawCircle(0f, 0f, haloRadius * (if (dragging) 1.08f else 1f), haloPaint)
            canvas.scale(scale, scale)
            canvas.drawCircle(0f, 0f, knobRadius + dp(2f), knobRingPaint)
            canvas.drawCircle(0f, 0f, knobRadius, knobPaint)
            canvas.drawCircle(-knobRadius * 0.30f, -knobRadius * 0.34f, knobRadius * 0.26f, knobHighlightPaint)
            canvas.restore()
        } else {
            canvas.save()
            canvas.translate(knobX, knobY)
            canvas.drawCircle(0f, 0f, knobRadius + dp(2f), knobRingPaint)
            canvas.drawCircle(0f, 0f, knobRadius, knobDisabledPaint)
            canvas.restore()
        }

        // 中心文字
        canvas.drawText(bigText, bigTextX, bigBaseline, bigTextPaint)
        canvas.drawText(pctText, pctTextX, bigBaseline, pctTextPaint)
        canvas.drawText(labelText, centerX - labelTextWidth / 2f, labelBaseline, labelTextPaint)
        canvas.drawText(maxHintText, centerX - maxHintTextWidth / 2f, maxHintBaseline, maxHintPaint)

        if (layer >= 0) canvas.restoreToCount(layer)
    }

    // ---------------------------------------------------------------------
    // 触摸
    // ---------------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!isEnabled || maxTenths <= 0 || !isInRing(event.x, event.y)) return false
                val parentView = parent
                parentView?.requestDisallowInterceptTouchEvent(true)
                dragging = true
                val oldPercent = levelTenths / 10
                val changed = applyLevel(levelForTouch(event.x, event.y), notify = true)
                dragTickPercent = levelTenths / 10
                if (changed && levelTenths / 10 != oldPercent) tickHaptic()
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return false
                val parentView = parent
                parentView?.requestDisallowInterceptTouchEvent(true)
                if (applyLevel(levelForTouch(event.x, event.y), notify = true)) {
                    val percent = levelTenths / 10
                    if (percent != dragTickPercent) {
                        dragTickPercent = percent
                        tickHaptic()
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!dragging) return false
                val oldPercent = levelTenths / 10
                val changed = applyLevel(levelForTouch(event.x, event.y), notify = true)
                if (changed && levelTenths / 10 != oldPercent) tickHaptic()
                finishDrag()
                performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (!dragging) return false
                finishDrag()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun finishDrag() {
        if (!dragging) return
        dragging = false
        dragTickPercent = levelTenths / 10
        parent?.requestDisallowInterceptTouchEvent(false)
        invalidate()
        onLevelChangeFinished?.invoke(levelTenths)
    }

    private fun tickHaptic() {
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    private fun isInRing(x: Float, y: Float): Boolean {
        val dx = x - centerX
        val dy = y - centerY
        val distance = sqrt(dx * dx + dy * dy)
        val inner = radius - trackWidth / 2f - dp(8f)
        val outer = radius + trackWidth / 2f + dp(18f)
        return distance in inner..outer
    }

    private fun progressForTouch(x: Float, y: Float): Float {
        var deg = Math.toDegrees(Math.atan2((y - centerY).toDouble(), (x - centerX).toDouble())).toFloat()
        if (deg < 0f) deg += 360f
        return when {
            // 顶部缺口：吸附到最近端点
            deg > gapStart && deg < gapEnd -> if (deg < gapMid) 0f else 1f
            // 0% 起点（左上方）逆时针经过左侧、底部到 0°（3 点方向）
            deg <= gapStart -> (gapStart - deg) / sweepAngle
            // 3 点方向继续逆时针向上到右上端 100%
            else -> (gapStart - deg + 360f) / sweepAngle
        }
    }

    private fun levelForTouch(x: Float, y: Float): Int {
        val max = maxTenths
        if (max <= 0) return 0
        val progress = progressForTouch(x, y)
        if (progress >= 0.985f) return max
        if (progress <= 0f) return 0
        val steps = Math.round(progress * max / 5f)
        return (steps * 5).coerceIn(0, max)
    }

    private fun applyLevel(value: Int, notify: Boolean): Boolean {
        val clamped = value.coerceIn(0, maxTenths.coerceAtLeast(0))
        if (clamped == levelTenths) return false
        levelTenths = clamped
        if (notify) onLevelChangeListener?.invoke(clamped, true)
        return true
    }

    // ---------------------------------------------------------------------
    // 可用性 / 生命周期
    // ---------------------------------------------------------------------

    override fun setEnabled(enabled: Boolean) {
        if (isEnabled == enabled) return
        super.setEnabled(enabled)
        if (!enabled && dragging) {
            finishDrag()
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        if (dragging) {
            dragging = false
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        super.onDetachedFromWindow()
    }

    // ---------------------------------------------------------------------
    // 无障碍
    // ---------------------------------------------------------------------

    @Suppress("DEPRECATION")
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        val max = maxTenths
        val current = if (max > 0) (levelTenths.toFloat() / max).coerceIn(0f, 1f) else 0f
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT,
            0f,
            1f,
            current
        )
        info.contentDescription = context.getString(
            R.string.ui_dial_content_desc,
            DimMath.formatPercent(levelTenths),
            DimMath.formatPercent(max)
        )
        if (isEnabled) {
            if (levelTenths < max) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            }
            if (levelTenths > 0) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
            }
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)
        }
    }

    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        if (super.performAccessibilityAction(action, args)) return true
        if (!isEnabled) return false
        return when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> {
                adjustFromAccessibility(5)
                true
            }

            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> {
                adjustFromAccessibility(-5)
                true
            }

            AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id -> {
                if (args == null ||
                    !args.containsKey(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)
                ) {
                    return false
                }
                val raw = args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)
                if (raw.isNaN()) return false
                val target = Math.round(raw.coerceIn(0f, 1f) * maxTenths)
                if (applyLevel(target, notify = true)) {
                    onLevelChangeFinished?.invoke(levelTenths)
                }
                true
            }

            else -> false
        }
    }

    private fun adjustFromAccessibility(delta: Int) {
        val target = (levelTenths + delta).coerceIn(0, maxTenths.coerceAtLeast(0))
        if (applyLevel(target, notify = true)) {
            onLevelChangeFinished?.invoke(levelTenths)
        }
    }
}
