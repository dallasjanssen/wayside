package app.wayside

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.wayside.core.SleepTimer

/**
 * Your music on the car screen (parked): the songs in the folders you picked on the phone, with search from the
 * car's keyboard. The sound carries on while driving, where the driving screen and the steering wheel control it.
 */
@SuppressLint("ViewConstructor")
class MusicView(ctx: Context) : FrameLayout(ctx) {
    private var tracks: List<app.wayside.core.db.Track>? = null
    private var loading = false
    private var query = ""

    private val listBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(ctx)
    private val art = ImageView(ctx)
    private val nowName = TextView(ctx)
    private val nowArtist = TextView(ctx)
    private val nowTime = TextView(ctx)
    private val playBtn = ImageView(ctx)
    private val sleepBtn = TextView(ctx)
    private val watcher: () -> Unit = { post { updateNow() } }
    private val tick = object : Runnable { override fun run() { updateNow(); postDelayed(this, 1000) } }

    init {
        setBackgroundColor(0xFF0D0F13.toInt())
        isClickable = true
        val row = LinearLayout(ctx)
        row.addView(buildNow(), LinearLayout.LayoutParams(dp(280), MATCH))
        scroll.addView(listBox, LayoutParams(MATCH, WRAP))
        row.addView(scroll, LinearLayout.LayoutParams(0, MATCH, 1f))
        addView(row, LayoutParams(MATCH, MATCH))
    }

    fun start() {
        Listen.watch(watcher)
        load()
        removeCallbacks(tick); post(tick)
    }
    fun stop() { removeCallbacks(tick); Listen.unwatch(watcher) }

    /** The car screen closed: the music stops, unless Android Auto's media list still controls it. */
    fun release() { stop(); if (!WaysideMediaService.running) Listen.release() }

    /** Back: from a search to every song. False when there's nothing to go back to. */
    fun back(): Boolean {
        if (query.isEmpty()) return false
        query = ""; render(); return true
    }

    /** Typed with the car keyboard: a song, artist or album. */
    fun search(q: String) { query = q.trim(); render() }

    /** The songs come from the phone's database, read off the main thread. */
    private fun load() {
        if (loading) return
        loading = true; render()
        val c = context.applicationContext
        Net.io.execute {
            val t = try { LocalMusic.all(c) } catch (_: Exception) { emptyList() }
            Net.main.post { tracks = t; loading = false; if (visibility == VISIBLE) render() }
        }
    }

    private fun shown(): List<app.wayside.core.db.Track> = tracks.orEmpty().filter { t ->
        query.isEmpty() || listOf(t.title, t.artist, t.album).any { it.contains(query, ignoreCase = true) }
    }

    private fun render() {
        updateNow()
        listBox.removeAllViews()
        listBox.setPadding(dp(18), dp(14), dp(18), dp(20))
        listBox.addView(label(if (query.isEmpty()) tr("My music") else "“$query”", 22f, bold = true).apply { setPadding(0, 0, 0, dp(10)) })
        if (tracks == null) { listBox.addView(label(tr("Loading…"), 15f, color = 0xFFB3B9C4.toInt())); return }
        val list = shown()
        if (list.isEmpty()) {
            listBox.addView(label(if (query.isEmpty()) tr("No music yet. On the phone: Wayside › Explore › My music, then Add a folder.")
                else tr("Nothing found. Try another title."), 15f, color = 0xFFDDDDDD.toInt()))
            return
        }
        val items = list.map { LocalMusic.asItem(it) }
        // A very long list is slow to draw on the car: search finds the rest, and next goes on through every song.
        list.take(MAX_ROWS).forEachIndexed { i, t ->
            listBox.addView(songRow(t, Listen.current?.id == items[i].id) { Listen.play(context, items, i); render() },
                LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(6) })
        }
        if (list.size > MAX_ROWS) listBox.addView(label(tr("Use the keyboard button to search the other %1\$s songs.", (list.size - MAX_ROWS).toString()), 13f, color = 0xFFB3B9C4.toInt()))
    }

    private fun songRow(t: app.wayside.core.db.Track, current: Boolean, onClick: () -> Unit): View = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(64)
        setPadding(dp(10), dp(8), dp(10), dp(8))
        background = rounded(if (current) 0xFF2B3039.toInt() else 0xFF171A20.toInt(), 12)
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ms_music); setColorFilter(Color.WHITE)
            background = rounded(0xFF20242C.toInt(), 10); setPadding(dp(10), dp(10), dp(10), dp(10))
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(12) })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(t.title, 16f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            val sub = listOf(t.artist, t.album).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotBlank()) addView(label(sub, 12f, color = 0xFFB3B9C4.toInt()).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        }, LinearLayout.LayoutParams(0, WRAP, 1f))
        setOnClickListener { onClick() }
    }

    private fun buildNow(): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(18), dp(16), dp(12), dp(12))
        setBackgroundColor(0xFF171A20.toInt())
        addView(art.apply {
            setImageResource(R.drawable.ms_music); scaleType = ImageView.ScaleType.FIT_CENTER
            background = rounded(0xFF20242C.toInt(), 16); setPadding(dp(24), dp(24), dp(24), dp(24))
        }, LinearLayout.LayoutParams(dp(124), dp(124)))
        fun line(v: TextView, size: Float, color: Int, top: Int) = addView(v.apply {
            textSize = size; setTextColor(color); gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(top), 0, 0)
        }, LinearLayout.LayoutParams(MATCH, WRAP))
        line(nowName, 18f, Color.WHITE, 10); nowName.setTypeface(nowName.typeface, Typeface.BOLD)
        line(nowArtist, 14f, 0xFFF6A723.toInt(), 4)
        line(nowTime, 12f, 0xFFB3B9C4.toInt(), 4)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0)
            addView(button(ImageView(context), R.drawable.ms_prev, false) { Listen.skip(false) })
            addView(button(playBtn, R.drawable.ms_play, true) { Listen.playPause() })
            addView(button(ImageView(context), R.drawable.ms_next, false) { Listen.skip(true) })
        })
        // Off, 15, 30, 45, 60 minutes, then the sound pauses.
        addView(sleepBtn.apply {
            textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = rounded(0x33FFFFFF, 999); setPadding(dp(14), dp(10), dp(14), dp(10)); minHeight = dp(48)
            setOnClickListener { SleepTimer.set(SleepTimer.next(SleepTimer.minutes.takeIf { SleepTimer.minutesLeft() > 0 } ?: 0)); updateNow() }
        }, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(12) })
    }

    private fun updateNow() {
        val it = Listen.current
        nowName.text = it?.title ?: tr("My music")
        nowArtist.text = it?.subtitle.orEmpty()
        val pos = Listen.positionMs / 1000; val dur = Listen.durationMs / 1000
        nowTime.text = if (it != null && dur > 0) "%d:%02d / %d:%02d".format(pos / 60, pos % 60, dur / 60, dur % 60) else ""
        playBtn.setImageResource(if (Listen.isOn) R.drawable.ms_pause else R.drawable.ms_play)
        val left = SleepTimer.minutesLeft()
        sleepBtn.text = if (left > 0) tr("Sleep timer: %1\$s min", left.toString()) else tr("Sleep timer: off")
        sleepBtn.visibility = if (it == null) GONE else VISIBLE
    }

    private fun button(v: ImageView, icon: Int, main: Boolean, onClick: () -> Unit) = v.apply {
        setImageResource(icon); setColorFilter(if (main) Color.BLACK else Color.WHITE)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (main) Color.WHITE else 0x33FFFFFF) }
        val p = dp(if (main) 16 else 13); setPadding(p, p, p, p)
        layoutParams = LinearLayout.LayoutParams(dp(if (main) 64 else 54), dp(if (main) 64 else 54)).apply { setMargins(dp(6), 0, dp(6), 0) }
        setOnClickListener { onClick() }
    }

    private fun label(t: String, size: Float, bold: Boolean = false, color: Int = Color.WHITE) = TextView(context).apply {
        text = t; textSize = size; setTextColor(color); if (bold) setTypeface(typeface, Typeface.BOLD)
    }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val MATCH = LayoutParams.MATCH_PARENT
        const val WRAP = LayoutParams.WRAP_CONTENT
        const val MAX_ROWS = 300
    }
}
