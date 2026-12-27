package app.wayside

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.wayside.core.History
import app.wayside.core.Playback

/**
 * Your music: one player with a queue, shared by the car screen, Android Auto's media list and the
 * steering-wheel buttons.
 */
object Listen {
    const val MUSIC = "music:"

    data class Item(val id: String, val title: String, val subtitle: String, val uri: String, val art: String?, val durationMs: Long?, val startMs: Long)

    private lateinit var app: Context
    private var p: ExoPlayer? = null
    private val watchers = LinkedHashSet<() -> Unit>()
    var queue: List<Item> = emptyList(); private set
    var index = 0; private set
    val current: Item? get() = queue.getOrNull(index)

    fun watch(cb: () -> Unit) { watchers += cb }
    fun unwatch(cb: () -> Unit) { watchers -= cb }
    private fun changed() = watchers.toList().forEach { try { it() } catch (_: Exception) {} }


    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            changed()
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            index = p?.currentMediaItemIndex ?: 0
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
                current?.startMs?.takeIf { it > 0 }?.let { p?.seekTo(it) }
            current?.let { History.add(app, "music", it.id, it.title) }
            changed()
        }
        override fun onPlaybackStateChanged(state: Int) { changed() }
        override fun onPlayerError(error: PlaybackException) {
            changed()
            CarController.ui?.let { u -> u.post { android.widget.Toast.makeText(u.context, tr("This song can't be played right now."), android.widget.Toast.LENGTH_SHORT).show() } }
        }
    }

    private fun player(c: Context): ExoPlayer = p ?: run {
        app = c.applicationContext
        Playback.register("listen") { pause() }
        val http = androidx.media3.datasource.DefaultHttpDataSource.Factory().setUserAgent("Wayside").setAllowCrossProtocolRedirects(true)
        val source = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(androidx.media3.datasource.DefaultDataSource.Factory(app, http))
        MediaAudio.music(ExoPlayer.Builder(app).setMediaSourceFactory(source)).setSeekBackIncrementMs(15_000).setSeekForwardIncrementMs(30_000)
            .build().also { it.addListener(listener); p = it }
    }

    /** Plays [items] from [start]. */
    fun play(c: Context, items: List<Item>, start: Int = 0) {
        if (items.isEmpty()) return
        val pl = player(c)
        queue = items; index = start.coerceIn(0, items.size - 1)
        Playback.claim("listen")
        pl.setMediaItems(items.map { MediaItem.Builder().setMediaId(it.id).setUri(it.uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(it.title).setArtist(it.subtitle).build()).build() }, index, items[index].startMs)
        pl.prepare(); pl.play()
        History.add(app, "music", items[index].id, items[index].title)
        changed()
    }

    val isPlaying get() = p?.isPlaying == true
    val isOn get() = p?.let { it.playWhenReady && it.playbackState != Player.STATE_IDLE && it.playbackState != Player.STATE_ENDED } == true
    val positionMs get() = p?.currentPosition ?: 0L
    val durationMs get() = p?.duration?.takeIf { it > 0 } ?: current?.durationMs ?: 0L

    fun playPause() { val pl = p ?: return; if (isOn) pl.pause() else { Playback.claim("listen"); if (pl.playbackState == Player.STATE_IDLE) pl.prepare(); pl.play() }; changed() }
    fun setPlaying(on: Boolean) { if (on != isOn) playPause() }
    fun pause() { p?.pause(); changed() }
    fun next() { p?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() } }
    fun previous() { p?.let { if (it.currentPosition > 5000 || !it.hasPreviousMediaItem()) it.seekTo(0) else it.seekToPreviousMediaItem() } }
    fun skip(forward: Boolean) { if (forward) next() else previous() }


    val nowInfo: NowInfo? get() {
        val it = current ?: return null
        val pl = p ?: return null
        return NowInfo(isOn, it.title, it.subtitle, it.art, positionMs = pl.currentPosition.coerceAtLeast(0), durationMs = durationMs)
    }

    fun release() { p?.release(); p = null; Playback.unregister("listen"); changed() }
}
