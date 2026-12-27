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


    private val PLAIN = Hue(0xFF2B3039.toInt(), 0xFFF3F4F6.toInt(), 0xFF2B3039.toInt(), 0xFFF3F4F6.toInt())
    val TV = PLAIN; val STREAM = PLAIN; val MUSIC = PLAIN; val COCKPIT = PLAIN; val MEDIA = PLAIN
    val BOOKS = PLAIN; val SAVER = PLAIN; val PHONE = PLAIN

    /** What a home tile looks like and whether it may open while driving (cockpit only; music has its own player). */
    class TileLook(val label: String, val icon: Int, val hue: Hue, val drivingOk: Boolean = false)

    fun tile(key: String, label: String): TileLook = when {
        key == "b:tv" -> TileLook(tr("Live TV"), R.drawable.ic_tv, TV)
        key.startsWith("s:") -> TileLook(label, R.drawable.ms_video, STREAM)
        key == "b:music" -> TileLook(tr("My music"), R.drawable.ms_music, MUSIC)
        key == "b:spaceship" -> TileLook(tr("Cockpit"), R.drawable.ms_rocket, COCKPIT, drivingOk = true)
        key == "b:media" -> TileLook(tr("My media"), R.drawable.ms_folder, MEDIA)
        key == "b:web" -> TileLook(tr("Web browser"), R.drawable.ms_web, STREAM)
        key == "b:books" -> TileLook(tr("Books"), R.drawable.ms_book, BOOKS)
        key == "b:saver" -> TileLook(tr("Screensaver"), R.drawable.ms_landscape, SAVER)
        key == "b:pause" -> TileLook(tr("Break"), R.drawable.ms_timer, BOOKS)
        key == "b:videos" -> TileLook(tr("Phone videos"), R.drawable.ms_video, MEDIA)
        key == "b:remoteplay" -> TileLook(tr("Phone screen"), R.drawable.ms_screen, PHONE)
        key.startsWith("a:") -> TileLook(label, R.drawable.ms_apps, PHONE)
        else -> TileLook(label, R.drawable.ms_apps, PHONE)
    }
}
