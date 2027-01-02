package app.wayside

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Process
import android.os.SystemClock
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Video thumbnails for the list: kept in memory and on the phone, and never allowed to wait forever on one file. */
object Thumbs {
    private val memory = object : LruCache<Long, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap) = value.byteCount
    }
    private val loading = ConcurrentHashMap.newKeySet<Long>()
    private val failedAt = ConcurrentHashMap<Long, Long>()
    private val timer = Executors.newSingleThreadScheduledExecutor()
    private const val TIMEOUT_S = 8L
    private const val RETRY_MS = 60_000L
    /** True while a video plays: making thumbnails uses the same video hardware, so waiting ones are dropped. */
    @Volatile var hold = false

    /** Only for files already on the phone: reading a frame from a cloud file would download it. */
    private val ON_PHONE = setOf(
        "media", "com.android.externalstorage.documents",
        "com.android.providers.downloads.documents", "com.android.providers.media.documents",
    )

    /** Shows the thumbnail in [into], whose tag is [id]. Call on the main thread. */
    fun show(c: Context, id: Long, uri: Uri, into: ImageView) {
        memory.get(id)?.let { into.setImageBitmap(it); return }
        if (failedAt[id]?.let { SystemClock.uptimeMillis() - it < RETRY_MS } == true || !loading.add(id)) return
        val app = c.applicationContext
        Net.thumbs.execute {
            if (hold) { loading.remove(id); return@execute } // asked again when the list is back
            // Below the screen's own work, so scrolling stays smooth while these are made.
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            val bmp = load(app, id, uri)
            if (bmp != null) { memory.put(id, bmp); failedAt.remove(id) } else failedAt[id] = SystemClock.uptimeMillis()
            loading.remove(id)
            if (bmp != null) Net.main.post { if (into.tag == id) into.setImageBitmap(bmp) }
        }
    }

    private fun load(c: Context, id: Long, uri: Uri): Bitmap? {
        val file = File(File(c.cacheDir, "thumbs").apply { mkdirs() }, "$id.jpg")
        if (file.exists()) BitmapFactory.decodeFile(file.path)?.let { return it }
        var why = "none"
        var bmp: Bitmap? = null
        if (Build.VERSION.SDK_INT >= 29) {
            val stop = CancellationSignal()
            val late = timer.schedule({ stop.cancel() }, TIMEOUT_S, TimeUnit.SECONDS)
            try { bmp = c.contentResolver.loadThumbnail(uri, Size(224, 126), stop) }
            catch (e: Exception) { why = e.javaClass.simpleName }
            finally { late.cancel(false) }
        }
        if (bmp == null && uri.authority in ON_PHONE) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(c, uri)
                bmp = if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 224, 126)
                    else r.getFrameAtTime(1_000_000)?.let { Bitmap.createScaledBitmap(it, 224, 126, true) }
            } catch (e: Exception) { why = e.javaClass.simpleName }
            finally { try { r.release() } catch (_: Exception) {} }
        }
        // Which app holds the file and what went wrong, never its name, so "Send full configuration" can tell why.
        if (bmp == null) { CarLog.add(c, "no thumbnail from ${uri.authority}: $why"); return null }
        try { file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) } } catch (_: Exception) {}
        return bmp
    }
}
