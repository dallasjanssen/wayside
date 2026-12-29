package app.wayside.tv

import app.wayside.tr
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.SubtitleView
import app.wayside.Net
import app.wayside.core.LiveRecovery
import android.net.NetworkCapabilities
import java.util.Locale

/**
 * Live TV player with automatic backup: if a stream errors or stalls, it moves to the same
 * channel on the next source, without the user doing anything. Also: audio and subtitle choice.
 */
class TvPlayer(
    private val ctx: Context,
    texture: TextureView,
    private val subtitles: SubtitleView,
    private val onStatus: (String) -> Unit,
    private val onVideoSize: (Int, Int) -> Unit,
    private val onTracks: () -> Unit,
) {

    /** One choice in the audio or subtitle list. group == null means "subtitles off". */
    class TrackOption(val label: String, val type: Int, val group: Tracks.Group?, val index: Int, val selected: Boolean)

    private val http = DefaultHttpDataSource.Factory()
        .setUserAgent(TvNet.UA)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(10_000)
        .setReadTimeoutMs(15_000)

    val player: ExoPlayer = app.wayside.MediaAudio.movie(ExoPlayer.Builder(ctx))
        .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, http)).setLoadErrorHandlingPolicy(LivePolicy()))
        .build()

    private var streams: List<Pair<String, String>> = emptyList()
    /** The quality of each link in [streams], by address. */
    private var qualities: Map<String, String> = emptyMap()
    /** No quality was picked for this channel, so Wayside may go lighter. */
    private var automatic = true
    private val rebuffers = ArrayList<Long>()
    private var index = 0
    var channel: Channel? = null; private set

    /** The link in front has shown a picture, whether the channel ever did, and how often the link was opened again. */
    private var played = false
    private var channelPlayed = false
    private var dropRetries = 0
    /** No network: nothing is tried until there is one. */
    private var waiting = false

    /** Watches for a picture that stops without an error: stuck loading, or "playing" without moving. */
    private var lastPosition = -1L
    private var movedAt = 0L
    private var loadingSince = 0L
    private val stallCheck: Runnable = object : Runnable {
        override fun run() {
            if (released) return
            val now = android.os.SystemClock.elapsedRealtime()
            val state = player.playbackState
            val wants = player.playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
            if (!wants || (state != Player.STATE_BUFFERING && state != Player.STATE_READY)) { resetStall() }
            else {
                if (player.currentPosition != lastPosition) {
                    lastPosition = player.currentPosition; movedAt = now
                    if (state == Player.STATE_READY) dropRetries = 0
                }
                if (state != Player.STATE_BUFFERING) loadingSince = 0 else if (loadingSince == 0L) loadingSince = now
                val stuck = (loadingSince != 0L && now - loadingSince >= 15_000) || (state == Player.STATE_READY && now - movedAt >= 6_000)
                if (stuck) { resetStall(); recover(tr("the stream stalled"), refused = false) }
            }
            Net.main.removeCallbacks(this); Net.main.postDelayed(this, 2_000)
        }
    }
    private fun resetStall() { lastPosition = -1L; movedAt = android.os.SystemClock.elapsedRealtime(); loadingSince = 0L }
    private val reopen = Runnable { if (!released && channel != null && !parked) start() }

    /** Why each source failed this round, for a clear message when none works. */
    private val reasons = LinkedHashMap<String, String>()
    /** Automatic retries while a playlist's account is still marked "in use" by the provider. */
    private var inUseRetries = 0
    private val retryAll = Runnable { if (!released && channel != null && !parked) { index = 0; played = false; dropRetries = 0; reasons.clear(); start() } }

    /**
     * Paused for over a minute, or the app was left: the stream is closed so the provider frees your
     * connection at once (many accounts allow only one). Play starts it again.
     */
    var parked = false; private set
    private val idleStop = Runnable { if (!released && !player.playWhenReady) park(tr("Paused for a while · stream closed to free your connection. Press play to resume…")) }

    /** When the phone changes network (Wi-Fi ↔ mobile data), start the stream again on the new one. */
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)
    private var lastNetwork: Network? = null
    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            Net.main.post {
                if (released) return@post
                val before = lastNetwork; lastNetwork = network
                if (waiting) { waiting = false; if (channel != null && !parked) reopenSoon(1500); return@post }
                if (before == null || before == network) return@post
                if (channel != null && !parked && player.playWhenReady) {
                    onStatus(tr("Network changed · reconnecting…"))
                    player.stop()
                    reopenSoon(1500)
                }
            }
        }
    }

    init {
        player.setVideoTextureView(texture)
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                // Fell so far behind that the server dropped that part: jump to what's live now.
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition(); player.prepare(); return
                }
                recover(describe(error), isRefused(error))
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) { played = true; channelPlayed = true; onStatus("") }
                // Stopping to load again and again: the signal can't carry this picture.
                if (state == Player.STATE_BUFFERING && played && player.playWhenReady) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    rebuffers.removeAll { now - it > 90_000 }; rebuffers += now
                    if (rebuffers.size >= 2) stepDown()
                }
                // A live stream has no end: the server or the network closed the connection.
                if (state == Player.STATE_ENDED) recover(tr("the stream stalled"), refused = false)
            }
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) onVideoSize((size.width * size.pixelWidthHeightRatio).toInt(), size.height)
            }
            override fun onCues(cueGroup: CueGroup) = subtitles.setCues(cueGroup.cues)
            override fun onTracksChanged(tracks: Tracks) = onTracks()
        })
        try { cm?.registerDefaultNetworkCallback(netCallback) } catch (_: Exception) {}
    }

    private fun isRefused(e: PlaybackException): Boolean {
        var c: Throwable? = e
        while (c != null) {
            if (c is HttpDataSource.InvalidResponseCodeException) return LiveRecovery.isRefusal(c.responseCode)
            c = c.cause
        }
        return false
    }

    private fun online(): Boolean = try {
        cm == null || cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) { true }

    private fun reopenSoon(ms: Long) { Net.main.removeCallbacks(reopen); Net.main.postDelayed(reopen, ms) }

    private fun recover(reason: String, refused: Boolean) {
        if (released || channel == null || parked) return
        // A downloaded or local file needs no network.
        val remote = currentUrl()?.startsWith("http", true) == true
        val up = !remote || online()
        // A picture that was playing and broke on a weak signal: a lighter one before the same one again.
        if (up && played && !refused && stepDown()) return
        when (LiveRecovery.next(up, played, refused, dropRetries)) {
            LiveRecovery.Step.WAIT -> { waiting = true; player.stop(); onStatus(tr("No signal · waiting for the network…")) }
            LiveRecovery.Step.RETRY -> { dropRetries++; player.stop(); onStatus(tr("Connecting…")); reopenSoon(2_000) }
            LiveRecovery.Step.NEXT -> failover(reason)
        }
    }

    /** Mobile data, or a signal that struggled in the last few minutes. Only while the quality is automatic. */
    private fun light(): Boolean = automatic &&
        (android.os.SystemClock.elapsedRealtime() < weakUntil || try { cm?.isActiveNetworkMetered == true } catch (_: Exception) { false })

    /** Moves to the best version lighter than the one playing. False when there is none, or a quality was picked. */
    private fun stepDown(): Boolean {
        if (!automatic || released || parked) return false
        rebuffers.clear()
        weakUntil = android.os.SystemClock.elapsedRealtime() + 5 * 60_000
        fun weight(i: Int) = Countries.weight(qualities[streams[i].second] ?: "")
        if (index >= streams.size) return false
        // Only links not tried yet (those after this one). This one stays next in line, in case the lighter one fails.
        val lighter = (index + 1 until streams.size).filter { weight(it) < weight(index) }.maxByOrNull { weight(it) } ?: return false
        val pick = streams[lighter]
        streams = streams.toMutableList().apply { removeAt(lighter); add(index, pick) }
        played = false; dropRetries = 0
        player.stop()
        onStatus(tr("Weak signal · switching to %1\$s…", qualities[pick.second]?.ifBlank { null } ?: "Standard"))
        reopenSoon(1_500)
        return true
    }

    /** Plain words for why a stream failed: the server can't be reached, or it answered but refused. */
    private fun describe(e: PlaybackException): String {
        var c: Throwable? = e
        while (c != null) {
            if (c is HttpDataSource.InvalidResponseCodeException) return tr("the server refused the stream (HTTP %1\$s)", c.responseCode)
            c = c.cause
        }
        return when (e.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> tr("couldn't reach the server from this network")
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> tr("the server refused the stream")
            else -> e.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' ')
        }
    }

    fun play(ch: Channel) {
        if (released) return
        channel = ch
        parked = false; inUseRetries = 0; reasons.clear()
        played = false; channelPlayed = false; dropRetries = 0; waiting = false
        Net.main.removeCallbacks(retryAll); Net.main.removeCallbacks(idleStop); Net.main.removeCallbacks(reopen)
        val cfgs = TvSources.all(ctx).associateBy { it.id }
        automatic = TvRepo.preferredQuality(ctx, ch.key) == null
        val q = HashMap<String, String>()
        streams = TvRepo.streamsFor(ctx, ch, light = light()).flatMap { (id, url) ->
            val quality = ch.variants.firstOrNull { it.url == url }?.quality ?: ""
            TvSources.alternatives(cfgs[id], url).map { q[it] = quality; id to it }
        }
        qualities = q
        rebuffers.clear()
        index = 0
        TvRepo.markWatched(ctx, ch.key)
        start()
    }

    private fun start() {
        // Late retries (network change, "account in use", a stall check) can arrive after the player was
        // closed: touching it then crashed Wayside (seen on Live TV up to 3.0.0).
        if (released) return
        subtitles.setCues(emptyList())
        // Streams that offer several sizes in one link: the player picks by speed, up to 720p when going light.
        val cap = if (light()) 1280 to 720 else Int.MAX_VALUE to Int.MAX_VALUE
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setMaxVideoSize(cap.first, cap.second).build()
        resetStall(); Net.main.removeCallbacks(stallCheck); Net.main.postDelayed(stallCheck, 2_000)
        if (index >= streams.size) {
            player.stop()
            allFailed()
            return
        }
        val link = streams[index].second
        TvRepo.playingSource = streams[index].first
        // A link that doesn't say what it is (Rai's "relinkerServlet.htm?cont=…") is a redirect: find the real
        // stream first, off the main thread, then play it.
        if (TvLink.needsResolve(link)) {
            val ch = channel; val at = index
            onStatus(tr("Connecting…"))
            Net.io.execute {
                val r = try { TvLink.resolve(link) } catch (_: Exception) { TvLink.Resolved(link, null) }
                Net.main.post { if (!released && channel === ch && index == at && !parked) startWith(r.url, r.mime) }
            }
            return
        }
        startWith(link, null)
    }

    private fun startWith(link: String, knownMime: String?) {
        if (released) return
        // Headers the playlist asks for (its user agent, referrer…): Mediaset's DASH links want "HbbTV/1.6.1".
        val (url, headers) = TvLink.split(link)
        http.setUserAgent(headers["User-Agent"] ?: TvNet.UA)
        http.setDefaultRequestProperties(headers.filterKeys { it != "User-Agent" })
        val item = MediaItem.Builder().setUri(url).apply {
            // Play a little behind the newest part, so a weak patch of signal is covered by what's already loaded.
            // No speeding up or slowing down to chase the live edge.
            setLiveConfiguration(MediaItem.LiveConfiguration.Builder()
                .setTargetOffsetMs(24_000).setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build())
            // DASH (.mpd) streams too, e.g. Mediaset in many Italian playlists (issue #15): they failed before.
            if (knownMime != null) setMimeType(knownMime)
            else if (url.contains(".m3u8", true)) setMimeType(MimeTypes.APPLICATION_M3U8)
            else if (url.contains(".mpd", true)) setMimeType(MimeTypes.APPLICATION_MPD)
        }.build()
        // A late retry (network change, "account in use") can arrive after the player was closed: skip it
        // instead of crashing Wayside (seen on Live TV in 2.1.1).
        if (released) return
        try {
            player.setMediaItem(item)
            player.prepare()
            player.playWhenReady = true
        } catch (e: IllegalStateException) {
            android.util.Log.w("Wayside", "TvPlayer.start skipped", e)
        }
    }

    private fun failover(reason: String) {
        if (released) return
        val failed = streams.getOrNull(index)?.first ?: return
        reasons[failed] = "$reason (${host(index)})"
        index++
        played = false; dropRetries = 0
        // All of its servers failed: only when none of this source's other streams is left to try. The list is
        // ordered by quality first, so the next one can be another source while this one's HD is still to come.
        // Once the channel has played, a break is likely the signal, so the playlist isn't marked as failing.
        if (!channelPlayed && streams.drop(index).none { it.first == failed }) TvSources.reportFailure(ctx, failed)
        if (index < streams.size) {
            onStatus(tr("%1\$s: %2\$s · trying %3\$s…", label(index - 1), reason, label(index)))
        }
        start()
    }

    /**
     * Every source failed. Ask each Xtream account whether its connections are all in use (often your own
     * previous stream, still counted for a few minutes after you moved or switched network). If so, wait
     * and try again by itself; otherwise say plainly why each one failed.
     */
    private fun allFailed() {
        val ch = channel ?: return
        val ids = reasons.keys.toList()
        onStatus(tr("Checking your playlists…"))
        Net.io.execute {
            val busy = ids.mapNotNull { id ->
                val cfg = TvSources.all(ctx).firstOrNull { it.id == id } ?: return@mapNotNull null
                val st = try { TvSources.checkXtream(cfg) } catch (_: Exception) { null } ?: return@mapNotNull null
                if (st.maxConn > 0 && st.activeConn >= st.maxConn) "${TvSources.letter(ctx, id)} (${st.activeConn} of ${st.maxConn})" else null
            }
            Net.main.post {
                if (channel !== ch || parked) return@post
                if (busy.isNotEmpty() && inUseRetries < 12) {
                    inUseRetries++
                    onStatus(tr("Account in use on playlist %1\$s. Usually your previous stream, still counted by the provider; it frees up within a few minutes. Trying again in 20 s…", busy.joinToString(", ")))
                    Net.main.postDelayed(retryAll, 20_000)
                } else if (channelPlayed && inUseRetries < 12) {
                    // It was playing a moment ago: a tunnel or a dead spot. Keep trying.
                    inUseRetries++
                    onStatus(tr("No signal · waiting for the network…"))
                    Net.main.postDelayed(retryAll, 10_000)
                } else {
                    val why = reasons.entries.joinToString(" · ") { "${TvSources.letter(ctx, it.key)}: ${it.value}" }
                    onStatus(if (why.isEmpty()) tr("No source is working for this channel right now…") else tr("Not playing · %1\$s…", why))
                }
            }
        }
    }

    private fun host(i: Int) = streams.getOrNull(i)?.second?.let { android.net.Uri.parse(TvLink.bare(it)).host } ?: "?"
    private fun label(i: Int) = tr("playlist %1\$s (%2\$s)", streams.getOrNull(i)?.first?.let { TvSources.letter(ctx, it) } ?: "?", host(i))

    /** The link that is playing now (for casting or another player app). */
    fun currentUrl(): String? = streams.getOrNull(index)?.second?.let { TvLink.bare(it) }

    /** Quality of the link playing now. */
    fun currentQuality(): String = streams.getOrNull(index)?.let { qualities[it.second] } ?: ""

    /** Rough stream speed in Mbit/s, from what the stream says about itself or from the picture size. */
    fun mbps(): Double {
        val v = player.videoFormat
        val bits = (v?.bitrate ?: -1).takeIf { it > 0 } ?: (v?.peakBitrate ?: -1).takeIf { it > 0 }
        if (bits != null) return bits / 1e6 + 0.2
        val h = v?.height ?: 0
        return when { h >= 2000 -> 20.0; h >= 1000 -> 7.0; h >= 700 -> 4.0; h > 0 -> 2.0; else -> 6.0 }
    }

    fun currentSourceLetter(): String = streams.getOrNull(index)?.first?.let { TvSources.letter(ctx, it) } ?: ""

    // ---------- audio & subtitles ----------

    fun options(type: Int): List<TrackOption> {
        val out = ArrayList<TrackOption>()
        val groups = player.currentTracks.groups.filter { it.type == type }
        var n = 0
        for (g in groups) for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val f = g.getTrackFormat(i)
            n++
            val lang = f.language?.takeIf { it.isNotBlank() && it != "und" }?.let { Locale(it).displayLanguage.replaceFirstChar { c -> c.uppercase() } }
            val extra = buildList {
                if (type == C.TRACK_TYPE_AUDIO && f.channelCount > 0) add(if (f.channelCount >= 6) "5.1" else if (f.channelCount == 2) "stereo" else "${f.channelCount} ch")
                if (f.sampleMimeType?.contains("ac3") == true || f.sampleMimeType?.contains("eac3") == true) add("Dolby")
            }
            val name = listOfNotNull(f.label?.takeIf { it.isNotBlank() } ?: lang ?: (if (type == C.TRACK_TYPE_AUDIO) "Audio $n" else "Subtitles $n"))
                .plus(extra).joinToString(" · ")
            out += TrackOption(name, type, g, i, g.isTrackSelected(i))
        }
        if (type == C.TRACK_TYPE_TEXT) {
            val off = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) || out.none { it.selected }
            out.add(0, TrackOption("Off", type, null, 0, off))
        }
        return out
    }

    fun choose(o: TrackOption) {
        val b = player.trackSelectionParameters.buildUpon()
        if (o.group == null) b.setTrackTypeDisabled(o.type, true)
        else b.setTrackTypeDisabled(o.type, false).setOverrideForType(TrackSelectionOverride(o.group.mediaTrackGroup, o.index))
        player.trackSelectionParameters = b.build()
    }

    /** Paused, closed or parked: nothing is playing now. */
    val isPaused: Boolean get() = released || parked || channel == null || !player.playWhenReady

    fun togglePause() {
        if (released) return
        if (parked) { resume(); return }
        if (player.playWhenReady) pause() else { Net.main.removeCallbacks(idleStop); player.playWhenReady = true }
    }

    /** Pause; if it stays paused for a minute, the stream is closed so it doesn't hold your connection. */
    fun pause() {
        if (released) return
        player.playWhenReady = false
        Net.main.removeCallbacks(idleStop); Net.main.postDelayed(idleStop, 60_000)
    }

    /** Close the stream now but remember the channel (the app was left, or another screen opened). */
    fun park(msg: String = tr("Stream closed when you left · press play to resume…")) {
        if (released || channel == null) return
        Net.main.removeCallbacks(stallCheck); Net.main.removeCallbacks(retryAll); Net.main.removeCallbacks(idleStop); Net.main.removeCallbacks(reopen); waiting = false
        val wasParked = parked
        parked = true
        player.stop(); player.clearMediaItems()
        TvRepo.playingSource = null
        if (!wasParked) onStatus(msg)
    }

    fun resume() {
        if (!parked) return
        parked = false; inUseRetries = 0; reasons.clear()
        played = false; dropRetries = 0
        index = 0 // start again from the best source, also after "nothing works" was shown
        start()
    }

    fun stop() {
        Net.main.removeCallbacks(stallCheck); Net.main.removeCallbacks(retryAll); Net.main.removeCallbacks(idleStop); Net.main.removeCallbacks(reopen); waiting = false
        if (released) return
        player.stop(); player.clearMediaItems()
        TvRepo.playingSource = null; subtitles.setCues(emptyList()); channel = null; parked = false
    }

    private var released = false

    private companion object {
        /** Kept between channels, so zapping on a weak signal doesn't start heavy every time. */
        var weakUntil = 0L
    }

    fun release() {
        if (released) return
        stop()
        released = true
        try { cm?.unregisterNetworkCallback(netCallback) } catch (_: Exception) {}
        player.release()
    }
}
