package app.wayside

import android.content.Context

/**
 * The look of the home screens (phone launchpad and car home), matching Cable TV.
 */
object Look {
    class Palette(
        val dark: Boolean,
        val bg: Int, val sidebar: Int, val card: Int, val card2: Int, val line: Int,
        val text: Int, val muted: Int,
        val accent: Int,        // amber: progress and small marks
        val accentStrong: Int,  // the main button: white, with dark on it
        val parkedBg: Int, val parkedFg: Int,
        val drivingBg: Int, val drivingFg: Int,
        val lockedBg: Int, val lockedFg: Int,
        val noteBg: Int, val noteFg: Int,
        /** Frosted-glass look (car home): see-through cards with a light edge over [GlassBackground]. */
        val glass: Boolean = false,
    )

    /** Cable TV's graphite: the picture stays the brightest thing on screen, amber marks what matters. */
    val DARK = Palette(
        dark = true,
        bg = 0xFF0D0F13.toInt(), sidebar = 0xFF0D0F13.toInt(), card = 0xFF171A20.toInt(), card2 = 0xFF20242C.toInt(), line = 0xFF2B3039.toInt(),
        text = 0xFFF3F4F6.toInt(), muted = 0xFFB3B9C4.toInt(),
        accent = 0xFFF6A723.toInt(), accentStrong = 0xFFFFFFFF.toInt(),
        parkedBg = 0x1F3DD68C, parkedFg = 0xFF3DD68C.toInt(),
        drivingBg = 0x2EF6A723, drivingFg = 0xFFF6A723.toInt(),
        lockedBg = 0xFF20242C.toInt(), lockedFg = 0xFFB3B9C4.toInt(),
        noteBg = 0xFF20242C.toInt(), noteFg = 0xFFF3F4F6.toInt(),
    )

    /** One look, day and night: a dark screen never glares, and Night mode still dims it further after dark. */
    @Suppress("UNUSED_PARAMETER") fun of(c: Context): Palette = DARK
    @Suppress("UNUSED_PARAMETER") fun car(c: Context): Palette = DARK

    /** A category's soft circle behind its icon, and the icon's colour (dark on pastel by day, light on deep at night). */
    class Hue(val bgDay: Int, val fgDay: Int, val bgNight: Int, val fgNight: Int) {
        fun bg(p: Palette) = if (p.dark) bgNight else bgDay
        fun fg(p: Palette) = if (p.dark) fgNight else fgDay
    }


    private fun hue(bg: Long, fg: Long) = Hue(bg.toInt(), fg.toInt(), bg.toInt(), fg.toInt())
    /** Sites and phone apps bring their own coloured icons; Wayside's own parts each get a colour to tell them apart. */
    private val PLAIN = hue(0xFF2B3039, 0xFFF3F4F6)
    val TV = hue(0xFF4D1F27, 0xFFFF8F8F)
    val STREAM = PLAIN
    val MEDIA = hue(0xFF35244F, 0xFFC9A7FF)
    val WEB = hue(0xFF17324F, 0xFF8CC8FF)
    val VIDEOS = hue(0xFF46340F, 0xFFFFC659)
    val PHONE = hue(0xFF143F2F, 0xFF6FE0AE)

    /** What a home tile looks like. */
    class TileLook(val label: String, val icon: Int, val hue: Hue)

    fun tile(key: String, label: String): TileLook = when {
        key == "b:tv" -> TileLook(tr("Live TV"), R.drawable.ic_tv, TV)
        key.startsWith("s:") -> TileLook(label, R.drawable.ms_video, STREAM)
        key == "b:media" -> TileLook(tr("My media"), R.drawable.ms_folder, MEDIA)
        key == "b:web" -> TileLook(tr("Web browser"), R.drawable.ms_web, WEB)
        key == "b:videos" -> TileLook(tr("Videos"), R.drawable.ms_film, VIDEOS)
        key == "b:remoteplay" -> TileLook(tr("Phone screen"), R.drawable.ms_screen, PHONE)
        key.startsWith("a:") -> TileLook(label, R.drawable.ms_apps, PLAIN)
        else -> TileLook(label, R.drawable.ms_apps, PLAIN)
    }
}
