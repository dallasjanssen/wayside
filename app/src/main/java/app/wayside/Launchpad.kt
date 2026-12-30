package app.wayside

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

/**
 * The top of the phone's main screen. With the car connected it is a launchpad: a small remote, continue watching,
 * every tile of the car's home and what plays now; tap a tile and it opens on the car. Without the car, your sites
 * open on the phone. The car checks every command again when it runs. [problems] goes under the header and [footer]
 * (sources and Settings) at the end.
 */
class LaunchpadView(private val a: Activity, private val problems: View, private val footer: View) : LinearLayout(a) {
    private var p = Look.of(a)
    private var shown = ""          // what the page was built for: connected or not + look
    private var nowTitle: TextView? = null
    private var nowSub: TextView? = null
    private var nowArt: ImageView? = null
    private var nowBar: ProgressBar? = null
    private var nowPlayBtn: ImageView? = null
    private var lastArt: String? = null
    private var nowSource: TextView? = null
    init {
        orientation = VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(24))
    }

    private val tick = object : Runnable {
        override fun run() { refresh(); postDelayed(this, 1000) }
    }

    /** What plays now comes from [CarMedia]'s own read of the car screen. */
    private val nowListener: (NowInfo) -> Unit = { showNow(it) }

    fun start() {
        removeCallbacks(tick); post(tick)
        if (nowListener !in CarMedia.listeners) CarMedia.listeners.add(nowListener)
        CarMedia.pollNow()
    }
    fun stop() { removeCallbacks(tick); CarMedia.listeners.remove(nowListener) }

    /** Draw everything again on the next tick (back from a screen that may have changed the sites or tiles). */
    fun rebuild() { shown = "" }

    /** Rebuilds when the car connects or the look changes; the player updates on its own. */
    fun refresh() {
        p = Look.of(a)
        val ui = CarController.ui
        val state = (if (ui == null) "off" else "in") + p.dark + WatchStore.version + Tiles.sectionsOff(a).sorted().joinToString()
        (parent as? View)?.setBackgroundColor(p.bg)
        if (state != shown) {
            shown = state; build(ui)
            if (ui != null) { CarMedia.current?.let(::showNow); CarMedia.pollNow() }
        }
    }

    private fun build(ui: CarUi?) {
        removeAllViews()
        nowTitle = null; nowSub = null; nowArt = null; nowBar = null; nowPlayBtn = null; lastArt = null
        nowSource = null
        // Header: name and the car's state
        addView(LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(text(tr("Wayside"), 24f, p.text, bold = true).also { Look.brand(it, 24) }, LayoutParams(0, WRAP, 1f))
            val (label, bg, fg) = when {
                ui == null -> Triple(tr("Car not connected"), p.lockedBg, p.lockedFg)
                else -> Triple(tr("Car connected"), p.parkedBg, p.parkedFg)
            }
            addView(text(label, 13f, fg, bold = true).apply { setPadding(dp(12), dp(6), dp(12), dp(6)); background = round(bg, 99) })
        })
        addView(problems, lp(top = 8))
        if (ui == null) buildOff() else buildConnected()
        addView(footer, lp())
    }

    // ---------- not connected ----------

    private fun buildOff() {
        continueWatching()
        val sites = if (Tiles.on(a, "x:streaming")) Sites.load(a) else emptyList()
        if (sites.isNotEmpty()) {
            addView(section(tr("Your sites")))
            grid(sites, cols = 3) { site -> launchTile("s:" + site.url, site.name) { openOnPhone(site.url, site.desktop, site.name) } }
        }
        addView(text(tr("Open Wayside on the car screen, then come back here: tap a tile and it opens on the car."), 13f, p.muted)
            .apply { setPadding(dp(2), dp(12), dp(2), 0) })
    }

    // ---------- connected ----------

    private fun buildConnected() {
        // Remote for the car screen
        addView(LinearLayout(a).apply {
            fun btn(icon: Int, label: String, act: (CarUi) -> Unit) = remoteButton(icon, label) { CarController.ui?.let(act) }
            addView(btn(R.drawable.ic_home, tr("Home")) { it.showHome() }, LayoutParams(0, dp(64), 1f).apply { rightMargin = dp(8) })
            addView(btn(R.drawable.ic_back, tr("Back")) { it.back() }, LayoutParams(0, dp(64), 1f).apply { rightMargin = dp(8) })
            addView(btn(R.drawable.ic_fill, tr("Fill screen")) { it.toggleFill() }, LayoutParams(0, dp(64), 1f).apply { rightMargin = dp(8) })
            addView(btn(R.drawable.ic_playpause, tr("Play/Pause")) { it.mediaPlayPause(null) }, LayoutParams(0, dp(64), 1f))
        }, lp(top = 14))

        continueWatching()

        // Every tile of the car's home
        addView(section(tr("Open on the car")))
        grid(Tiles.visible(a).map { it.key to it.label }, cols = 3) { (key, label) -> launchTile(key, label) { result(CarController.ui?.openFromPhone(key)) } }

        nowPlaying()
    }

    /** What you were watching: opens on the car when it's connected, else on the phone. */
    private fun continueWatching() {
        val watched = if (Tiles.on(a, "x:continue") && Tiles.on(a, "x:streaming")) WatchStore.all(a) else emptyList()
        if (watched.isNotEmpty()) {
            addView(section(tr("Continue watching")))
            val row = LinearLayout(a)
            val sites = Sites.load(a)
            watched.take(12).forEach { e ->
                val site = sites.firstOrNull { it.name == e.platform }
                row.addView(LinearLayout(a).apply {
                    orientation = VERTICAL
                    val frame = FrameLayout(a).apply { background = round(p.card2, 12); clipToOutline = true }
                    frame.addView(ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; Images.load(e.poster, this) }, FrameLayout.LayoutParams(MATCH, MATCH))
                    if (e.duration > 0) {
                        val f = (e.position.toFloat() / e.duration).coerceIn(0f, 1f)
                        frame.addView(View(a).apply { setBackgroundColor(p.accent) }, FrameLayout.LayoutParams((dp(148) * f).toInt(), dp(4), Gravity.BOTTOM))
                    }
                    addView(frame, LayoutParams(dp(148), dp(84)))
                    addView(text(e.title, 13f, p.text).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(4), 0, 0) }, LayoutParams(dp(148), WRAP))
                    contentDescription = e.title
                    setOnClickListener {
                        Haptics.tap(a)
                        val car = CarController.ui
                        if (car != null) result(car.openUrlFromPhone(e.resumeUrl, site?.desktop ?: true))
                        else openOnPhone(e.resumeUrl, site?.desktop ?: true, e.platform)
                    }
                }, LayoutParams(WRAP, WRAP).apply { rightMargin = dp(10) })
            }
            addView(HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        }

    }

    private fun nowPlaying() {
        // What plays now
        addView(section(tr("What's playing")))
        addView(card().apply {
            // Compact, so the player fits the phone's screen without scrolling.
            setPadding(dp(14), dp(12), dp(14), dp(12))
            addView(LinearLayout(a).apply {
                gravity = Gravity.CENTER_VERTICAL
                val art = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = round(p.card2, 12); clipToOutline = true }
                nowArt = art
                addView(art, LayoutParams(dp(64), dp(64)).apply { rightMargin = dp(12) })
                addView(LinearLayout(a).apply {
                    orientation = VERTICAL
                    nowSource = text("", 12f, p.muted, bold = true).apply { maxLines = 1 }
                    addView(nowSource)
                    nowTitle = text("", 17f, p.text, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
                    nowSub = text("", 14f, p.muted).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
                    addView(nowTitle); addView(nowSub)
                }, LayoutParams(0, WRAP, 1f))
            })
            // Progress you can see, not drag (no fiddly seeking on a bumpy road)
            nowBar = ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000; progressTintList = ColorStateList.valueOf(p.accent); progressBackgroundTintList = ColorStateList.valueOf(p.line)
            }
            addView(nowBar, LayoutParams(MATCH, dp(5)).apply { topMargin = dp(10) })
            addView(LinearLayout(a).apply {
                gravity = Gravity.CENTER
                addView(roundButton(R.drawable.ms_prev, tr("Previous"), p.card2, p.text, 52) { mediaSkip(false) })
                nowPlayBtn = roundButton(R.drawable.ms_pause, tr("Play/Pause"), p.accentStrong, Fonts.on(p.accentStrong), 64) { mediaPlayPause() }
                addView(nowPlayBtn, LayoutParams(dp(64), dp(64)).apply { leftMargin = dp(22); rightMargin = dp(22) })
                addView(roundButton(R.drawable.ms_next, tr("Next"), p.card2, p.text, 52) { mediaSkip(true) })
            }, lp(top = 10))
        }, lp(top = 10))
    }

    // ---------- the player ----------

    private fun showNow(n: NowInfo) {
        val t = nowTitle ?: return
        nowSource?.text = if (n.title.isBlank()) "" else "Wayside"
        if (n.title.isBlank()) { t.text = tr("Nothing playing"); nowSub?.text = ""; nowBar?.progress = 0; setPlaying(false); return }
        t.text = n.title; nowSub?.text = n.subtitle
        nowBar?.progress = if (n.durationMs > 0) ((n.positionMs * 1000) / n.durationMs).toInt().coerceIn(0, 1000) else 0
        if (n.art != lastArt) { lastArt = n.art; nowArt?.let { Images.load(n.art, it) } }
        setPlaying(n.playing)
    }

    private fun setPlaying(on: Boolean) {
        nowPlayBtn?.setImageResource(if (on) R.drawable.ms_pause else R.drawable.ms_play)
    }

    private fun mediaPlayPause() {
        CarController.ui?.mediaPlayPause(null)
        postDelayed({ CarMedia.pollNow() }, 300)
    }

    private fun mediaSkip(forward: Boolean) {
        CarController.ui?.mediaSkip(forward)
        postDelayed({ CarMedia.pollNow() }, 500)
    }

    // ---------- building blocks ----------

    private fun openOnPhone(url: String, desktop: Boolean, name: String) = a.startActivity(
        Intent(a, PhoneWebActivity::class.java).putExtra("url", url).putExtra("desktop", desktop).putExtra("name", name))

    private fun launchTile(key: String, label: String, open: () -> Unit): View {
        val t = Look.tile(key, label)
        val v = bigTile(t.label, t.icon, t.hue, open)
        // Sites and phone apps show their own icon over the category's circle, as on the car
        if (key.startsWith("a:")) PhoneApps.info(a, key.removePrefix("a:"))?.icon?.let { d -> (v.tag as? ImageView)?.apply { setImageDrawable(d); imageTintList = null } }
        if (key.startsWith("s:")) Sites.load(a).firstOrNull { it.url == key.removePrefix("s:") }?.let { s ->
            (v.tag as? ImageView)?.let { iv -> Sites.iconUrl(s)?.let { u -> Images.load(u, iv) { _ -> iv.post { iv.imageTintList = null } } } }
        }
        return v
    }

    private fun bigTile(label: String, ic: Int, hue: Look.Hue, onClick: () -> Unit): View = LinearLayout(a).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        setPadding(dp(6), dp(12), dp(6), dp(10))
        background = ripple(round(p.card, 16, stroke = if (!p.dark) p.line else 0), dp(16).toFloat(), p.card)
        val circle = FrameLayout(a).apply { background = round(hue.bg(p), 99) }
        val iv = ImageView(a).apply {
            setImageResource(ic)
            imageTintList = ColorStateList.valueOf(hue.fg(p))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        circle.addView(iv, FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER))
        addView(circle, LayoutParams(dp(48), dp(48)))
        addView(text(label, 13f, p.text, bold = true).apply {
            gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(8), 0, 0)
        })
        tag = iv
        contentDescription = label
        isClickable = true; isFocusable = true
        setOnClickListener { Haptics.tap(a); onClick() }
    }

    private fun <T> grid(items: List<T>, cols: Int, make: (T) -> View) {
        val height = 108
        items.chunked(cols).forEach { group ->
            val row = LinearLayout(a)
            group.forEachIndexed { i, it -> row.addView(make(it), LayoutParams(0, dp(height), 1f).apply { if (i < cols - 1) rightMargin = dp(10) }) }
            repeat(cols - group.size) { i -> row.addView(View(a), LayoutParams(0, dp(height), 1f).apply { if (group.size + i < cols - 1) rightMargin = dp(10) }) }
            addView(row, lp(top = 10))
        }
    }

    private fun remoteButton(ic: Int, label: String, onClick: () -> Unit): View = LinearLayout(a).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER
        background = ripple(round(p.card, 14, stroke = if (p.dark) 0 else p.line), dp(14).toFloat(), p.card)
        addView(icon(ic, p.text), LayoutParams(dp(22), dp(22)))
        addView(text(label, 12f, p.text).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(2), dp(4), dp(2), 0) })
        contentDescription = label
        isClickable = true; isFocusable = true
        setOnClickListener { Haptics.tap(a); if (CarController.ui == null) result(tr("Car not connected")) else onClick() }
    }

    private fun roundButton(ic: Int, label: String, bg: Int, fg: Int, size: Int, onClick: () -> Unit) = ImageView(a).apply {
        setImageResource(ic); imageTintList = ColorStateList.valueOf(fg)
        val pad = dp(size / 4); setPadding(pad, pad, pad, pad)
        background = round(bg, 99)
        contentDescription = label
        layoutParams = LayoutParams(dp(size), dp(size))
        setOnClickListener { Haptics.tap(a); onClick() }
    }

    /** Says on the phone why the car didn't open it; nothing when it worked. */
    private fun result(why: String?) {
        if (CarController.ui == null) { Toast.makeText(a, tr("Car not connected"), Toast.LENGTH_SHORT).show(); refresh(); return }
        if (why != null) Toast.makeText(a, why, Toast.LENGTH_SHORT).show()
    }

    private fun card() = LinearLayout(a).apply { orientation = VERTICAL; background = round(p.card, 18, stroke = if (p.dark) 0 else p.line) }
    private fun section(t: String) = text(t, 17f, p.text, bold = true).apply { setPadding(dp(2), dp(20), 0, dp(2)) }
    private fun icon(res: Int, tint: Int) = ImageView(a).apply { setImageResource(res); imageTintList = ColorStateList.valueOf(tint) }
    private fun text(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(a).apply {
        text = t; textSize = size; setTextColor(color); if (bold) typeface = Fonts.bold
    }
    private fun round(color: Int, r: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat(); if (stroke != 0) setStroke(dp(1), stroke)
    }
    private fun lp(top: Int = 0, h: Int = 0) = LayoutParams(MATCH, if (h > 0) dp(h) else WRAP).apply { topMargin = dp(top) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
