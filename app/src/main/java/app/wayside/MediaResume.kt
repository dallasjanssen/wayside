package app.wayside

import android.content.Context
import android.os.SystemClock

/** What you're in the middle of on your own media servers, for the home's Continue watching row. Kept in memory only. */
object MediaResume {
    class Entry(val server: MediaServers.Server, val item: MediaServers.Item)

    @Volatile var entries: List<Entry> = emptyList(); private set
    @Volatile private var at = 0L
    @Volatile private var loading = false

    /** Asks the servers at most once a minute; [changed] runs on the main thread when the list is different. */
    fun refresh(c: Context, force: Boolean = false, changed: () -> Unit) {
        val app = c.applicationContext
        val servers = MediaServers.all(app)
        if (servers.isEmpty()) { if (entries.isNotEmpty()) { entries = emptyList(); Net.main.post(changed) }; return }
        val now = SystemClock.elapsedRealtime()
        if (loading || (!force && at != 0L && now - at < 60_000)) return
        loading = true; at = now
        Net.io.execute {
            val out = ArrayList<Entry>()
            var failed = false
            for (s in servers) try {
                val list = MediaServers.resume(app, s).take(8)
                val more = MediaServers.nextUp(app, s).filter { n -> list.none { it.id == n.id } }.take(6)
                (list + more).filter { !it.isFolder }.forEach { out += Entry(s, it) }
            } catch (_: Exception) { failed = true }
            Net.main.post {
                loading = false
                // A server that can't be reached for a moment doesn't empty the row.
                if (failed && out.isEmpty()) return@post
                val same = out.map { it.item.id to it.item.posTicks } == entries.map { it.item.id to it.item.posTicks }
                entries = out
                if (!same) changed()
            }
        }
    }
}
