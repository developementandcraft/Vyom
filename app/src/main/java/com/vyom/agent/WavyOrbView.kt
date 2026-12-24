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

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var animator: ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator = ValueAnimator.ofFloat(0f, (2 * PI).toFloat()).apply {
            duration = 3600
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
        drawWave(canvas, radius, 0.15f, 0.62f, 0x8A78E5FF.toInt(), phase)
        drawWave(canvas, radius, 0.31f, 0.45f, 0x9A69C8FF.toInt(), phase + 2.0f)
        drawWave(canvas, radius, 0.48f, 0.28f, 0x997B7AFF.toInt(), phase + 4.1f)
        canvas.restore()

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = maxOf(1.5f, size * 0.012f)
        paint.color = 0xA6D9D2FF.toInt()
        canvas.drawCircle(0f, 0f, radius, paint)
        paint.style = Paint.Style.FILL
        canvas.restore()
    }

    private fun drawWave(
        canvas: Canvas,
        radius: Float,
        base: Float,
        amplitude: Float,
        color: Int,
        offset: Float
    ) {
        val path = Path()
        val startX = -radius * 1.3f
        val endX = radius * 1.3f
        val steps = 48
        for (i in 0..steps) {
            val x = startX + (endX - startX) * i / steps
            val y = radius * (base + amplitude * 0.22f *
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
