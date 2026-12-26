package app.layby

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.random.Random

/** Popcorn falling slowly behind the welcome: little clusters of cream and yellow puffs, turning as they fall. */
internal class PopcornView(c: Context) : View(c) {
    private class Kernel(var x: Float, var y: Float, val speed: Float, val size: Float, var angle: Float, val spin: Float, val warm: Boolean)
    private val kernels = ArrayList<Kernel>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rnd = Random(7)
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { step(); invalidate() }
    }
    private var last = 0L

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        kernels.clear()
        val d = resources.displayMetrics.density
        repeat(22) { kernels += Kernel(rnd.nextFloat() * w, rnd.nextFloat() * h, (30 + rnd.nextFloat() * 50) * d, (7 + rnd.nextFloat() * 8) * d,
            rnd.nextFloat() * 360f, (rnd.nextFloat() - 0.5f) * 90f, rnd.nextBoolean()) }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); last = 0L; anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    private fun step() {
        val now = System.nanoTime(); val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f); last = now
        for (k in kernels) {
            k.y += k.speed * dt; k.angle += k.spin * dt
            if (k.y - k.size * 2 > height) { k.y = -k.size * 2; k.x = rnd.nextFloat() * width }
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFF0F1B3D.toInt())
        for (k in kernels) {
            canvas.save(); canvas.translate(k.x, k.y); canvas.rotate(k.angle)
            val s = k.size
            paint.color = if (k.warm) 0x55FFC94A else 0x55F6EBD3
            canvas.drawCircle(-s * 0.55f, 0f, s * 0.7f, paint)
            canvas.drawCircle(s * 0.55f, -s * 0.15f, s * 0.75f, paint)
            canvas.drawCircle(0f, -s * 0.6f, s * 0.65f, paint)
            paint.color = if (k.warm) 0x88FFE3A0.toInt() else 0x88FFFFFF.toInt()
            canvas.drawCircle(0f, s * 0.15f, s * 0.45f, paint)
            canvas.restore()
        }
    }
}
