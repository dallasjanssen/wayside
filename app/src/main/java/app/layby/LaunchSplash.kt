package app.layby

import android.app.Activity
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 6.0: the opening of Layby on the phone, at every start: popcorn falling (as in the welcome) and the popcorn
 * bucket popping in. About two seconds over the app, which is already loading underneath; a tap skips it.
 * Not on the car screen, not when the welcome opens (it has its own popcorn), not with animations turned off.
 */
object LaunchSplash {
    /** Once per start of the app (the process), not each time the screen turns or the app comes back. */
    @Volatile private var shown = false

    fun show(a: Activity) {
        if (shown) return
        shown = true
        val scale = try { Settings.Global.getFloat(a.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) } catch (_: Exception) { 1f }
        if (scale == 0f) return
        val root = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        val d = a.resources.displayMetrics.density
        val overlay = FrameLayout(a).apply {
            setBackgroundColor(0xFF0F1B3D.toInt())
            isClickable = true
            elevation = 100f
        }
        overlay.addView(PopcornView(a), FrameLayout.LayoutParams(-1, -1))
        val bucket = ImageView(a).apply {
            setImageResource(R.drawable.layer_foreground)
            scaleX = 0.4f; scaleY = 0.4f; alpha = 0f; rotation = -14f
        }
        val name = TextView(a).apply {
            text = "Layby"; textSize = 34f; setTextColor(0xFFFFD166.toInt())
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            alpha = 0f; translationY = 12 * d; gravity = Gravity.CENTER
        }
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(bucket, LinearLayout.LayoutParams((220 * d).toInt(), (220 * d).toInt()))
            addView(name, LinearLayout.LayoutParams(-2, -2).apply { topMargin = (-30 * d).toInt() })
        }
        overlay.addView(col, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))

        var gone = false
        fun close() {
            if (gone) return
            gone = true
            overlay.animate().alpha(0f).setDuration(400).withEndAction { (overlay.parent as? ViewGroup)?.removeView(overlay) }.start()
        }
        overlay.setOnClickListener { close() }
        bucket.animate().scaleX(1f).scaleY(1f).alpha(1f).rotation(0f).setDuration(550).setInterpolator(OvershootInterpolator(2.2f)).start()
        name.animate().alpha(1f).translationY(0f).setStartDelay(350).setDuration(500).start()
        overlay.postDelayed({ close() }, 2000)
        overlay.visibility = View.VISIBLE
    }
}
