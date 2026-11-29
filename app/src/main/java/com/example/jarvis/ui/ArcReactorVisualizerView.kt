package com.example.jarvis.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.example.jarvis.voice.VoiceState
import kotlin.math.cos
import kotlin.math.sin

class ArcReactorVisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var voiceState: VoiceState = VoiceState.IDLE
    private var rmsLevel: Float = 0f
    private var rotationAngle: Float = 0f
    private var pulseFactor: Float = 1.0f

    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.parseColor("#00E5FF")
    }

    private val middleSegmentsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = Color.parseColor("#8000E5FF")
    }

    private val innerCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#4000E5FF")
    }

    private val centerDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#00E5FF")
    }

    private val rotationAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 6000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            rotationAngle = it.animatedValue as Float
            invalidate()
        }
    }

    private val pulseAnimator = ValueAnimator.ofFloat(0.95f, 1.05f).apply {
        duration = 1800L
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        addUpdateListener {
            pulseFactor = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        rotationAnimator.start()
        pulseAnimator.start()
    }

    fun setVoiceState(state: VoiceState) {
        if (voiceState != state) {
            voiceState = state
            updateColorsForState(state)
            invalidate()
        }
    }

    fun setRmsLevel(rms: Float) {
        rmsLevel = rms.coerceIn(0f, 1f)
        invalidate()
    }

    private fun updateColorsForState(state: VoiceState) {
        val (primaryColor, glowColor) = when (state) {
            VoiceState.IDLE -> Pair("#00E5FF", "#4000E5FF")
            VoiceState.LISTENING -> Pair("#00E5FF", "#8000E5FF")
            VoiceState.PROCESSING -> Pair("#F59E0B", "#60F59E0B")
            VoiceState.SPEAKING -> Pair("#10B981", "#6010B981")
            VoiceState.ERROR -> Pair("#EF4444", "#60EF4444")
        }

        val primaryInt = Color.parseColor(primaryColor)
        val glowInt = Color.parseColor(glowColor)

        outerRingPaint.color = primaryInt
        middleSegmentsPaint.color = glowInt
        innerCorePaint.color = glowInt
        centerDotPaint.color = primaryInt

        rotationAnimator.duration = when (state) {
            VoiceState.PROCESSING -> 1500L
            VoiceState.LISTENING -> 3500L
            VoiceState.SPEAKING -> 2000L
            else -> 6000L
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val cx = width / 2f
        val cy = height / 2f
        val minDim = minOf(width, height) / 2f
        if (minDim <= 0) return

        val scale = pulseFactor + (rmsLevel * 0.35f)
        val radius = minDim * 0.78f * scale

        // Draw translucent glow core
        canvas.drawCircle(cx, cy, radius * 0.45f, innerCorePaint)

        // Draw center dot
        canvas.drawCircle(cx, cy, radius * 0.15f, centerDotPaint)

        // Draw outer ring
        canvas.drawCircle(cx, cy, radius, outerRingPaint)

        // Draw animated segmented arc rings
        val rect = RectF(cx - radius * 0.72f, cy - radius * 0.72f, cx + radius * 0.72f, cy + radius * 0.72f)
        for (i in 0 until 6) {
            val startAngle = rotationAngle + (i * 60f)
            canvas.drawArc(rect, startAngle, 38f, false, middleSegmentsPaint)
        }

        // Draw inner ticks
        val tickRadiusInner = radius * 0.5f
        val tickRadiusOuter = radius * 0.62f
        for (i in 0 until 12) {
            val angleRad = Math.toRadians((i * 30.0) - rotationAngle)
            val startX = cx + (tickRadiusInner * cos(angleRad)).toFloat()
            val startY = cy + (tickRadiusInner * sin(angleRad)).toFloat()
            val endX = cx + (tickRadiusOuter * cos(angleRad)).toFloat()
            val endY = cy + (tickRadiusOuter * sin(angleRad)).toFloat()
            canvas.drawLine(startX, startY, endX, endY, outerRingPaint)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        rotationAnimator.cancel()
        pulseAnimator.cancel()
    }
}
