package app.wayside

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Small set of building blocks so the phone screens share one dark, card-based look. */
class PhoneUi(private val a: Activity) {
    companion object {
        val BG = Look.DARK.bg
        val CARD = Look.DARK.card
        val LINE = Look.DARK.line
        val TEXT = Look.DARK.text
        val MUTED = Look.DARK.muted
        val ACCENT = Look.DARK.accent
        /** The plain (near-white) button and icon colour. */
        val PLAIN = Look.DARK.text
        const val GREEN = 0xFF4AC07A.toInt()
        const val AMBER = 0xFFE0B64A.toInt()
        const val RED = 0xFFE0594A.toInt()
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }

    fun dp(v: Int) = (v * a.resources.displayMetrics.density).toInt()

    /** Sets up a dark scrolling page and returns the column to fill. */
    fun page(): LinearLayout {
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(40)) }
        a.window.decorView.setBackgroundColor(BG)
        a.setContentView(ScrollView(a).apply { setBackgroundColor(BG); addView(col) })
        return col
    }

    fun rounded(color: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat(); if (stroke != 0) setStroke(dp(1), stroke)
    }

    /** [content] with a ripple while pressed, light or dark to show on the [under] colour. */
    private fun pressable(content: Drawable?, r: Int, under: Int): Drawable = ripple(content, dp(r).toFloat(), under)

    fun text(t: CharSequence, size: Float, color: Int = TEXT, bold: Boolean = false) = TextView(a).apply {
        text = t; textSize = size; setTextColor(color); typeface = if (bold) Fonts.bold else Fonts.regular
    }

    fun title(t: String, sub: String? = null): View = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4), dp(12), dp(4), dp(4))
        addView(text(t, 26f, bold = true))
        if (sub != null) addView(text(sub, 14f, MUTED).apply { setPadding(0, dp(4), 0, 0) })
    }

    fun section(t: String): View = text(t.uppercase(), 12f, MUTED, bold = true).apply {
        letterSpacing = 0.08f; setPadding(dp(6), dp(22), dp(6), dp(8))
    }

    /** A rounded card; rows added to it get thin separators. */
    fun card(): LinearLayout = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(CARD, 18)
        clipToOutline = true
    }

    fun addRow(card: LinearLayout, row: View) {
        if (card.childCount > 0) card.addView(View(a).apply { setBackgroundColor(LINE) }, LinearLayout.LayoutParams(MATCH, 1).apply { leftMargin = dp(68) })
        card.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
    }

    /** Square icon tile: a drawable, a web icon, or an emoji. */
    fun icon(sizeDp: Int = 40, bg: Int = Look.DARK.line, drawable: Drawable? = null, url: String? = null, emoji: String? = null, res: Int = 0): View =
        FrameLayout(a).apply {
            // One calm tile for every symbol; only green, red and grey carry a meaning (on, a problem, off).
            background = rounded(if (res == 0 || bg == GREEN || bg == RED || bg == MUTED) bg else LINE, 11)
            clipToOutline = true
            if (emoji != null) addView(text(emoji, sizeDp * 0.45f).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(MATCH, MATCH))
            if (drawable != null || url != null || res != 0) addView(ImageView(a).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                val pad = if (res != 0) dp(sizeDp) / 5 else dp(sizeDp) / 9
                setPadding(pad, pad, pad, pad)
                when { drawable != null -> setImageDrawable(drawable); res != 0 -> setImageResource(res); else -> Images.load(url, this) }
            }, FrameLayout.LayoutParams(MATCH, MATCH))
        }

    /** Icon, title and detail on the left; anything (buttons, chevron) on the right. */
    fun row(icon: View?, title: String, sub: String? = null, onClick: (() -> Unit)? = null, vararg right: View): LinearLayout = LinearLayout(a).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(12), dp(12), dp(12))
        if (icon != null) addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(14) })
        addView(LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(title, 16f, bold = true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            if (!sub.isNullOrBlank()) addView(text(sub, 13f, MUTED).apply { maxLines = 6; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(2), 0, 0) })
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        right.forEach { addView(it, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = dp(8) }) }
        // The row has no background of its own (the card's shows through): only the press is drawn.
        if (onClick != null) { background = pressable(null, 0, CARD); isClickable = true; setOnClickListener { onClick() } }
    }

    fun chevron(): View = text("›", 24f, MUTED).apply { setPadding(dp(6), 0, dp(2), dp(2)) }

    /** Small rounded button. filled = coloured background; otherwise outlined. */
    fun pill(label: String, color: Int = PLAIN, filled: Boolean = false, onClick: () -> Unit): TextView = text(label, 13f, if (filled) Fonts.on(color) else color, bold = true).apply {
        gravity = Gravity.CENTER
        minWidth = dp(44)
        minHeight = dp(48)
        background = if (filled) pressable(rounded(color, 999), 999, color) else pressable(rounded(Color.TRANSPARENT, 999, color), 999, CARD)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        setOnClickListener { onClick() }
    }

    /** Full-width button. */
    fun bigButton(label: String, color: Int = ACCENT, filled: Boolean = true, onClick: () -> Unit): View = text(label, 16f, if (filled) Fonts.on(color) else color, bold = true).apply {
        gravity = Gravity.CENTER
        background = pressable(rounded(if (filled) color else CARD, 14), 14, if (filled) color else CARD)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        setOnClickListener { onClick() }
    }

    fun space(h: Int = 10): View = View(a).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }

    fun note(t: String): View = text(t, 12f, MUTED).apply { setPadding(dp(6), dp(10), dp(6), 0) }

    /** Coloured dot + text, for statuses. */
    fun status(t: String, color: Int): TextView = text(t, 13f, color).apply {
        setCompoundDrawablesRelativeWithIntrinsicBounds(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color); setSize(dp(8), dp(8)) }, null, null, null)
        compoundDrawablePadding = dp(8)
    }

    fun lp(top: Int = 0) = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(top) }
}

/** A touch ripple over [content] (or nothing), clipped to corners of [radius] px, visible on the [under] colour. */
internal fun ripple(content: Drawable?, radius: Float, under: Int): Drawable = RippleDrawable(
    ColorStateList.valueOf((Fonts.on(under) and 0x00FFFFFF) or 0x40000000), content,
    GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = radius })
