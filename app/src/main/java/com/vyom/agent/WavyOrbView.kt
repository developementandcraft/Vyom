package com.vyom.agent

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.sin

class WavyOrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    companion object {
        @Volatile
        private var activelyListening = false

        fun setListening(listening: Boolean) {
            activelyListening = listening
        }
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var animator: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator = ValueAnimator.ofFloat(0f, (2 * PI).toFloat()).apply {
            duration = 12_000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return

        val radius = size * 0.42f
        val listening = activelyListening
        val motion = if (listening) phase * 3.2f else phase * 0.32f
        val waveStrength = if (listening) 1f else 0.32f
        val cx = width / 2f
        val cy = height / 2f
        canvas.save()
        canvas.translate(cx, cy)

        paint.shader = RadialGradient(
            -radius * 0.28f,
            -radius * 0.4f,
            radius * 1.55f,
            intArrayOf(0xFFB6A7FF.toInt(), 0xFF7968F8.toInt(), 0xFF302E85.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, radius, paint)
        paint.shader = null

        canvas.save()
        val clip = Path().apply { addCircle(0f, 0f, radius * 0.99f, Path.Direction.CW) }
        canvas.clipPath(clip)
        drawWave(canvas, radius, 0.15f, 0.62f, 0x8A78E5FF.toInt(), motion, waveStrength)
        drawWave(canvas, radius, 0.31f, 0.45f, 0x9A69C8FF.toInt(), motion + 2.0f, waveStrength)
        drawWave(canvas, radius, 0.48f, 0.28f, 0x997B7AFF.toInt(), motion + 4.1f, waveStrength)
        drawDottedWaves(canvas, radius, motion, waveStrength)
        canvas.restore()

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = maxOf(1.5f, size * 0.012f)
        paint.color = 0xA6D9D2FF.toInt()
        canvas.drawCircle(0f, 0f, radius, paint)
        paint.style = Paint.Style.FILL
        canvas.restore()
    }

    private fun drawDottedWaves(
        canvas: Canvas,
        radius: Float,
        offset: Float,
        waveStrength: Float
    ) {
        paint.style = Paint.Style.FILL
        val columns = 21
        val rows = 11
        for (row in 0 until rows) {
            val rowPosition = row / (rows - 1f)
            for (column in 0 until columns) {
                val columnPosition = column / (columns - 1f)
                val x = -radius * 0.88f + radius * 1.76f * columnPosition
                val normalizedY = -0.62f + rowPosition * 1.38f
                val wave = sin(
                    (x / radius * 2.8f + offset + row * 0.27f).toDouble()
                ).toFloat()
                val y = radius * (normalizedY + 0.09f * wave * waveStrength)
                if (x * x + y * y > radius * radius * 0.88f) continue

                paint.color = when (row % 3) {
                    0 -> 0xE6E8DFFF.toInt()
                    1 -> 0xD59DEEFF.toInt()
                    else -> 0xD794F3FF.toInt()
                }
                val pulse = 0.75f + 0.25f *
                    sin((offset + column * 0.4f + row).toDouble()).toFloat()
                canvas.drawCircle(x, y, maxOf(0.8f, radius * 0.018f * pulse), paint)
            }
        }
    }

    private fun drawWave(
        canvas: Canvas,
        radius: Float,
        base: Float,
        amplitude: Float,
        color: Int,
        offset: Float,
        waveStrength: Float
    ) {
        val path = Path()
        val startX = -radius * 1.3f
        val endX = radius * 1.3f
        val steps = 48
        for (i in 0..steps) {
            val x = startX + (endX - startX) * i / steps
            val y = radius * (base + amplitude * 0.22f * waveStrength *
                sin((x / radius * 2.4f + offset).toDouble()).toFloat())
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.lineTo(endX, radius * 1.3f)
        path.lineTo(startX, radius * 1.3f)
        path.close()

        paint.shader = LinearGradient(
            0f,
            radius * base,
            0f,
            radius,
            color,
            0x007B73D6,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, paint)
        paint.shader = null
    }
}
