package app.wayside

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * "Phone videos" on the car: the videos saved on the phone (camera, downloads, recordings), newest first.
 * Tap one to play it full screen; Back returns to the list. Each video continues where you left it.
 */
class VideosView(ctx: Context) : FrameLayout(ctx) {
    /** [durationMs] is 0 when not known: asking would download a file picked from Drive. */
    class Video(val id: Long, val uri: Uri, val name: String, val durationMs: Long, val picked: Boolean = false)

    private val listBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(24)) }
    private val scroll = ScrollView(ctx).apply { addView(listBox) }
    private val playerView = PlayerView(ctx).apply {
        visibility = GONE
        setBackgroundColor(Color.BLACK)
        controllerShowTimeoutMs = 3000
        setShowNextButton(false); setShowPreviousButton(false)
        setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS) // a file from Drive can take a while to arrive
    }
    private var playerOrNull: ExoPlayer? = null
    private val player: ExoPlayer
        get() = playerOrNull ?: MediaAudio.player(context).also { playerOrNull = it; playerView.player = it; MediaAudio.explainSilence(it, playerView) }
    private var current: Video? = null

    init {
        setBackgroundColor(0xFF101614.toInt())
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> thumbsSoon() }
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> thumbsSoon() }
        listBox.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> thumbsSoon() }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(playerView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** The player is on screen (not the list); [onPlayerChanged] tells when that changes. */
    val playerShown: Boolean get() = playerView.visibility == VISIBLE
    var onPlayerChanged: (() -> Unit)? = null

    val isPlaying: Boolean get() = playerOrNull?.isPlaying == true
    val title: String get() = current?.name ?: ""

    /** The phone video for the car's displays: its name, its thumbnail, where we are in it. */
    val nowInfo: NowInfo? get() {
        val v = current ?: return null; val p = playerOrNull ?: return null
        return NowInfo(p.isPlaying, v.name, tr("Phone videos"), null, v.uri, p.currentPosition.coerceAtLeast(0), p.duration.takeIf { it > 0 } ?: v.durationMs)
    }

    /** Simple controls: play the video picked in the car's own list. */
    fun playById(id: Long) {
        Net.io.execute {
            val v = load(context, rescan = false).firstOrNull { it.id == id }
            if (v != null) post { play(v) }
        }
    }

    fun start() { if (playerView.visibility != VISIBLE) { if (shownList == null) render(thenCheck = true) else refresh() } }

    fun playPause() {
        val p = playerOrNull ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun setPlaying(on: Boolean) { val p = playerOrNull ?: return; if (on) p.play() else p.pause() }

    fun seekBy(ms: Long) { val p = playerOrNull ?: return; p.seekTo((p.currentPosition + ms).coerceAtLeast(0)) }

    fun pause() { if (playerOrNull?.isPlaying == true) playerOrNull?.pause(); savePosition() }

    /** Back: from the player to the list. False when already on the list. */
    fun back(): Boolean {
        if (playerView.visibility != VISIBLE) return false
        savePosition()
        playerOrNull?.stop()
        current = null
        Thumbs.hold = false
        playerView.visibility = GONE
        scroll.visibility = VISIBLE
        // The list is still there, scrolled where you left it: only the "continue from" lines change.
        if (shownList == null) render() else rows.values.forEach { it.line.text = subtitle(it.video) }
        thumbsSoon()
        onPlayerChanged?.invoke()
        return true
    }

    /** The car screen is closing: free the player. */
    fun release() {
        savePosition()
        playerOrNull?.release(); playerOrNull = null
        playerView.player = null
        current = null
        Thumbs.hold = false
        playerView.visibility = GONE
        scroll.visibility = VISIBLE
    }

    private fun play(v: Video) {
        current = v
        Thumbs.hold = true
        scroll.visibility = GONE
        playerView.visibility = VISIBLE
        onPlayerChanged?.invoke()
        val p = player
        p.setMediaItem(MediaItem.fromUri(v.uri))
        p.prepare()
        val at = prefs().getLong("pos_${v.id}", 0L)
        if (at > 5000 && (v.durationMs <= 0 || at < v.durationMs - 10_000)) p.seekTo(at)
        p.playWhenReady = true
        endListener?.let { p.removeListener(it) }
        endListener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                // Watched to the end: next time it starts from the beginning.
                if (state == Player.STATE_ENDED) prefs().edit().remove("pos_${v.id}").apply()
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                if (v.picked) android.widget.Toast.makeText(context, tr("Can't open this video. Check the connection, or add it again on the phone."), android.widget.Toast.LENGTH_LONG).show()
            }
        }.also { p.addListener(it) }
    }
    private var endListener: Player.Listener? = null

    private fun savePosition() {
        val v = current ?: return
        val p = playerOrNull ?: return
        if (p.playbackState == Player.STATE_ENDED) return
        prefs().edit().putLong("pos_${v.id}", p.currentPosition).apply()
    }

    private fun prefs() = context.getSharedPreferences("phone_videos", Context.MODE_PRIVATE)

    private var renderGen = 0

    /** The list's order (kept for next time) and the name filter typed with the keyboard button (#43). */
    private var sort: String
        get() = Prefs.sp(context).getString("videos_sort", "new") ?: "new"
        set(v) { Prefs.sp(context).edit().putString("videos_sort", v).apply() }
    private var query = ""

    /** The keyboard button's text: shows only the videos whose name contains it. */
    fun search(q: String) { query = q.trim(); if (playerView.visibility != VISIBLE) render() else shownList = null }

    private fun chip(label: String, onTap: () -> Unit) = text(label, 14f, bold = true).apply {
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = GradientDrawable().apply { setColor(0xFF222C28.toInt()); cornerRadius = dp(18).toFloat() }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) }
        setOnClickListener { onTap() }
    }

    /** What the list on screen was built from; null when there is no finished list to keep. */
    private var shownList: List<Any>? = null
    private var shownRows = 0
    private val rows = HashMap<Long, Row>()
    private class Row(val video: Video, val line: TextView, val box: View, val thumb: ImageView)

    private val showThumbs = Runnable {
        // Only the rows on screen and a screen either side: asking for all of them at once held up the ones in view.
        val h = scroll.height
        if (h == 0 || scroll.visibility != VISIBLE) return@Runnable
        rows.values.forEach { r ->
            if (r.thumb.drawable == null && r.box.bottom >= scroll.scrollY - h && r.box.top <= scroll.scrollY + 2 * h)
                Thumbs.show(context, r.video.id, r.video.uri, r.thumb)
        }
    }

    /** Once the list has settled (laid out, or done scrolling). */
    private fun thumbsSoon() { removeCallbacks(showThumbs); postDelayed(showThumbs, 120) }

    private fun listKey(vids: List<Video>): List<Any> =
        listOf(sort, query, PickedVideos.folders(context).isNotEmpty()) + vids.map { Triple(it.id, it.name, it.durationMs) }

    private fun mayList() = PickedVideos.folders(context).isNotEmpty() || hasAccess(context) || PickedVideos.all(context).isNotEmpty()

    private fun header() {
        listBox.removeAllViews()
        rows.clear()
        listBox.addView(text(tr("Phone videos"), 22f, bold = true))
        if (PickedVideos.folders(context).isEmpty() && !hasAccess(context))
            listBox.addView(text(tr("On the phone, open Wayside › Phone videos on the car and tap Allow, so Wayside can show the videos saved on your phone."), 15f, 0xFFB3B9C4.toInt()).apply { setPadding(0, dp(10), 0, 0) })
    }

    /**
     * A new list, from the top, from the last folder scan if there is one: Drive is slow to answer.
     * [thenCheck] reads the folders again afterwards, when the list came from that earlier scan.
     */
    private fun render(thenCheck: Boolean = false) {
        val g = ++renderGen // two quick opens must not both add their list (every video twice)
        shownList = null
        header()
        scroll.scrollTo(0, 0)
        if (!mayList()) return
        val loading = text(tr("Loading…"), 14f, 0xFFB3B9C4.toInt())
        listBox.addView(loading)
        val order = sort; val q = query
        Net.io.execute {
            val saved = lastScan(context) != null
            val vids = load(context, order, q, rescan = false)
            post {
                if (g != renderGen) return@post
                listBox.removeView(loading)
                show(vids, PAGE)
                if (thenCheck && saved) refresh()
            }
        }
    }

    /** The list stays on screen while the folders are read again; it is rebuilt, in place, only if they changed. */
    private fun refresh() {
        val g = ++renderGen
        if (!mayList()) { render(); return }
        rows.values.forEach { it.line.text = subtitle(it.video) }
        val order = sort; val q = query
        Net.io.execute {
            val vids = load(context, order, q)
            post {
                if (g != renderGen || listKey(vids) == shownList) return@post
                val had = shownRows
                header()
                show(vids, maxOf(PAGE, had))
            }
        }
    }

    private fun show(vids: List<Video>, count: Int) {
        shownList = listKey(vids)
        shownRows = 0
        val q = query
        val folders = PickedVideos.folders(context).isNotEmpty()
        if (vids.isEmpty() && q.isEmpty()) {
            listBox.addView(text(if (folders) tr("No videos in your folders yet.") else tr("No videos saved on this phone yet."), 15f, 0xFFB3B9C4.toInt()).apply { setPadding(0, dp(10), 0, 0) })
            return
        }
        // Order and search: one chip changes the order (newest, oldest, name, size), the other clears a search.
        listBox.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(4))
            addView(chip("⇅  " + tr("Change order")) {
                sort = when (sort) { "new" -> "old"; "old" -> "name"; "name" -> "size"; else -> "new" }; render()
            })
            if (q.isNotEmpty()) addView(chip("✕  " + tr("Clear search")) { query = ""; render() })
        })
        val total = when (sort) {
            "old" -> tr("%1\$s videos · oldest first", vids.size)
            "name" -> tr("%1\$s videos · by name", vids.size)
            "size" -> tr("%1\$s videos · largest first", vids.size)
            else -> tr("%1\$s videos · newest first", vids.size)
        }
        listBox.addView(text(if (q.isEmpty()) total else tr("Results for “%1\$s” · %2\$s", q, vids.size), 13f, 0xFFB3B9C4.toInt()).apply { setPadding(0, dp(4), 0, dp(2)) })
        if (q.isEmpty()) listBox.addView(text(tr("Search by name with the keyboard button on the left."), 12f, 0xFF7E8090.toInt()).apply { setPadding(0, 0, 0, dp(8)) })
        if (vids.isEmpty()) { listBox.addView(text(tr("No videos match “%1\$s”.", q), 15f, 0xFFB3B9C4.toInt()).apply { setPadding(0, dp(10), 0, 0) }); return }
        addRows(vids, 0, count)
    }

    /**
     * Rows a page at a time: a phone with thousands of videos used to build every row and thumbnail at once,
     * which filled the memory and held up everything else (#7).
     */
    private fun addRows(vids: List<Video>, from: Int, count: Int = PAGE) {
        val to = minOf(vids.size, from + count)
        shownRows = to
        thumbsSoon()
        for (i in from until to) listBox.addView(row(vids[i]))
        if (to < vids.size) listBox.addView(text(tr("Show more (%1\$s)", vids.size - to), 16f, bold = true).apply {
            gravity = Gravity.CENTER; setPadding(dp(12), dp(14), dp(12), dp(14))
            background = GradientDrawable().apply { setColor(0xFF222C28.toInt()); cornerRadius = dp(12).toFloat() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) }
            setOnClickListener { listBox.removeView(this); addRows(vids, to) }
        })
    }

    private fun row(v: Video): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), dp(8), dp(8), dp(8))
        background = GradientDrawable().apply { setColor(0xFF1E1E2A.toInt()); cornerRadius = dp(12).toFloat() }
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        val thumb = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFF222C28.toInt())
        }
        addView(thumb, LinearLayout.LayoutParams(dp(112), dp(63)))
        thumb.tag = v.id
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        col.addView(text(v.name, 16f, bold = true).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
        val line = text(subtitle(v), 13f, 0xFFB3B9C4.toInt())
        rows[v.id] = Row(v, line, this, thumb)
        col.addView(line)
        addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        setOnClickListener { play(v) }
    }

    private fun subtitle(v: Video): String {
        val pos = prefs().getLong("pos_${v.id}", 0L)
        return (if (v.picked) tr("Added on the phone") else duration(v.durationMs)) + if (pos > 5000) tr(" · continue from %1\$s", duration(pos)) else ""
    }

    private fun duration(ms: Long): String {
        if (ms <= 0) return "Video"
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    private fun text(t: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(context).apply {
        text = t; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val PAGE = 40
        val PERMISSION: String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE

        fun hasAccess(c: Context) = c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED ||
            (Build.VERSION.SDK_INT >= 34 && c.checkSelfPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED") == PackageManager.PERMISSION_GRANTED)

        /** The last scan of the chosen folders, and which folders it was of. Also saved, for the next start. */
        @Volatile private var scan: Pair<List<String>, List<PickedVideos.Found>>? = null

        private fun scanFile(c: Context) = File(c.cacheDir, "folder_videos.json")

        /** What the chosen folders held last time, or null if they haven't been read (or have changed since). */
        private fun lastScan(c: Context): List<PickedVideos.Found>? {
            val folders = PickedVideos.folders(c).map { it.uri.toString() }
            if (folders.isEmpty()) return null
            val last = scan ?: try {
                val saved = JSONObject(scanFile(c).readText())
                val of = saved.getJSONArray("folders"); val found = saved.getJSONArray("videos")
                Pair(List(of.length()) { of.getString(it) }, List(found.length()) {
                    val v = found.getJSONObject(it)
                    PickedVideos.Found(Uri.parse(v.getString("uri")), v.getString("name"), v.getLong("modified"), v.getLong("size"))
                }).also { scan = it }
            } catch (_: Exception) { null }
            return last?.takeIf { it.first == folders }?.second
        }

        private fun folderVideos(c: Context, rescan: Boolean): List<PickedVideos.Found> {
            if (!rescan) lastScan(c)?.let { return it }
            val folders = PickedVideos.folders(c).map { it.uri.toString() }
            val found = PickedVideos.inFolders(c)
            scan = folders to found
            try {
                val list = JSONArray()
                found.forEach { list.put(JSONObject().put("uri", it.uri.toString()).put("name", it.name).put("modified", it.modified).put("size", it.size)) }
                scanFile(c).writeText(JSONObject().put("folders", JSONArray(folders)).put("videos", list).toString())
            } catch (_: Exception) {} // no room: the next start reads the folders again
            return found
        }

        /** [rescan] false answers from the last folder scan, if there is one for these folders. */
        fun load(c: Context, sort: String = "new", query: String = "", rescan: Boolean = true): List<Video> {
            val added = PickedVideos.all(c).filter { it.name.contains(query, ignoreCase = true) }
                .map { Video(PickedVideos.id(it.uri.toString()), it.uri, it.name, 0, picked = true) }
            // Added videos come first; by name, they are sorted in with the rest.
            fun joined(phone: List<Video>) = if (sort == "name") (added + phone).sortedBy { it.name.lowercase() } else added + phone
            // Chosen folders replace "every video on the phone".
            if (PickedVideos.folders(c).isNotEmpty()) {
                val found = folderVideos(c, rescan).filter { it.name.contains(query, ignoreCase = true) }
                val sorted = when (sort) {
                    "old" -> found.sortedBy { it.modified }
                    "name" -> found.sortedBy { it.name.lowercase() }
                    "size" -> found.sortedByDescending { it.size }
                    else -> found.sortedByDescending { it.modified }
                }
                return joined(sorted.take(500).map { Video(PickedVideos.id(it.uri.toString()), it.uri, it.name, 0) })
            }
            if (!hasAccess(c)) return joined(emptyList())
            val out = ArrayList<Video>()
            val coll = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val cols = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION)
            val order = when (sort) {
                "old" -> MediaStore.Video.Media.DATE_ADDED + " ASC"
                "name" -> MediaStore.Video.Media.DISPLAY_NAME + " COLLATE NOCASE ASC"
                "size" -> MediaStore.Video.Media.SIZE + " DESC"
                else -> MediaStore.Video.Media.DATE_ADDED + " DESC"
            }
            // Part of the name, any case; % and _ typed by the user are taken literally.
            val esc = query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
            val where = if (query.isEmpty()) null else MediaStore.Video.Media.DISPLAY_NAME + " LIKE ? ESCAPE '\\'"
            val args = if (query.isEmpty()) null else arrayOf("%$esc%")
            try {
                c.contentResolver.query(coll, cols, where, args, order)?.use { cur ->
                    val iId = cur.getColumnIndexOrThrow(cols[0]); val iName = cur.getColumnIndexOrThrow(cols[1]); val iDur = cur.getColumnIndexOrThrow(cols[2])
                    while (cur.moveToNext() && out.size < 500) {
                        val id = cur.getLong(iId)
                        out += Video(id, ContentUris.withAppendedId(coll, id), cur.getString(iName)?.substringBeforeLast('.') ?: "Video", cur.getLong(iDur))
                    }
                }
            } catch (e: Exception) {}
            return joined(out)
        }
    }
}
