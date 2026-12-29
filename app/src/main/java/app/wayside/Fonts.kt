package app.wayside

import android.content.Context
import android.graphics.Typeface

/** Figtree, the typeface of every Wayside screen (the theme sets it too; this is for text styled in code). */
object Fonts {
    @Volatile var regular: Typeface = Typeface.DEFAULT; private set
    @Volatile var bold: Typeface = Typeface.DEFAULT_BOLD; private set

    /** Once, before any screen is drawn. If the font can't be read, Android's own stays. */
    fun init(c: Context) {
        try {
            val f = c.resources.getFont(R.font.figtree)
            regular = f; bold = Typeface.create(f, Typeface.BOLD)
        } catch (_: Exception) {}
    }

    /** Text that can be read on this colour: dark on light ones (white, yellow), white on the rest. */
    fun on(color: Int): Int {
        val l = 0.299 * android.graphics.Color.red(color) + 0.587 * android.graphics.Color.green(color) + 0.114 * android.graphics.Color.blue(color)
        return if (l > 140) 0xFF101614.toInt() else android.graphics.Color.WHITE
    }
}
