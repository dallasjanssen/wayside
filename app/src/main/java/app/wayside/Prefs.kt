package app.wayside

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    fun sp(c: Context): SharedPreferences = c.getSharedPreferences("carhub", Context.MODE_PRIVATE)

    /** Car screen zoom, 0.6 – 1.5. Lower = more content fits on the screen. */
    fun carScale(c: Context): Float = sp(c).getFloat("scale", 1f)
    /** Simple controls: for cars without a touchscreen, the car side uses Android Auto's own lists and buttons. */
    /** Extra space Wayside leaves on the car screen, in dp: left, top, right, bottom (0–160 each). */
    fun carMargins(c: Context): IntArray = listOf("l", "t", "r", "b").map { sp(c).getInt("margin_$it", 0).coerceIn(0, 160) }.toIntArray()
    fun setCarMargin(c: Context, side: Int, dp: Int) = sp(c).edit().putInt("margin_" + "ltrb"[side], dp.coerceIn(0, 160)).apply()

    fun simpleControls(c: Context): Boolean = sp(c).getBoolean("simple_controls", false)
    fun setSimpleControls(c: Context, on: Boolean) = sp(c).edit().putBoolean("simple_controls", on).apply()
    fun setCarScale(c: Context, v: Float) = sp(c).edit().putFloat("scale", v.coerceIn(0.6f, 1.5f)).apply()
}
