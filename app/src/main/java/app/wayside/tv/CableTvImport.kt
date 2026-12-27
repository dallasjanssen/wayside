package app.wayside.tv

import android.content.Context
import android.net.Uri
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import app.wayside.MediaServers
import app.wayside.Net
import app.wayside.Prefs
import app.wayside.tr
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * One-time import of a Cable TV backup into Wayside's own playlists, favourites and Jellyfin sign-ins.
 * The file is read where it is and never copied or logged.
 */
object CableTvImport {
    private const val PENDING = "tv_import_fav"
    private const val MAX_CHARS = 20_000_000

    /** Call while the activity is being created; launch the result to pick the file. */
    fun picker(a: AppCompatActivity, onDone: () -> Unit): ActivityResultLauncher<Array<String>> =
        a.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            val app = a.applicationContext
            Net.io.execute {
                var imported = false
                val (title, message) = try {
                    tr("Imported from Cable TV") to run(app, uri).also { imported = true }
                } catch (e: CableTvBackup.Rejected) {
                    tr("Import from Cable TV") to
                        if (e.newerVersion) tr("That Cable TV backup is a version Wayside can't read.")
                        else tr("That file isn't a Cable TV backup.")
                } catch (e: Throwable) {
                    tr("Import from Cable TV") to tr("Couldn't read that file.")
                }
                Net.main.post {
                    if (imported) reload(app)
                    if (a.isFinishing || a.isDestroyed) return@post
                    onDone()
                    AlertDialog.Builder(a).setTitle(title).setMessage(message).setPositiveButton(tr("OK"), null).show()
                }
            }
        }

    /** Reads and saves everything; returns what to tell the user. Background thread. */
    private fun run(c: Context, uri: Uri): String {
        val data = CableTvBackup.parse(read(c, uri))
        val merge = CableTvBackup.merge(TvSources.all(c), data.logins) { UUID.randomUUID().toString().take(8) }
        if (data.logins.isNotEmpty()) TvSources.save(c, merge.sources)
        val jellyfinAdded = data.jellyfin?.let { MediaServers.addSignedIn(c, it.url, it.userId, it.token) }
        val favourites = CableTvBackup.pending(data.favourites, merge.ids)
        synchronized(this) { save(c, (load(c) + favourites).distinctBy { it.sourceId to it.id }) }
        applyPending(c)

        val lines = ArrayList<String>()
        if (merge.added > 0) lines += tr("Playlists added: %1\$s", merge.added)
        if (merge.existing > 0) lines += tr("Playlists already here: %1\$s", merge.existing)
        if (jellyfinAdded == true) lines += tr("Jellyfin sign-in added")
        if (jellyfinAdded == false) lines += tr("Jellyfin sign-in already here")
        if (favourites.isNotEmpty())
            lines += tr("Favourite channels: %1\$s. They are marked as their channels load.", favourites.size)
        if (lines.isEmpty()) lines += tr("The backup has no Live TV login or Jellyfin sign-in that Wayside can use.")
        if (data.hasStalker) lines += tr("Stalker portal logins aren't supported and were skipped.")
        lines += "\n" + tr("Delete the backup file now: it holds your passwords in plain text.")
        return lines.joinToString("\n")
    }

    private fun read(c: Context, uri: Uri): String = c.contentResolver.openInputStream(uri)!!.bufferedReader().use { r ->
        val out = StringBuilder()
        val buffer = CharArray(16_384)
        while (true) {
            val n = r.read(buffer)
            if (n < 0) break
            out.append(buffer, 0, n)
            if (out.length > MAX_CHARS) throw CableTvBackup.Rejected(false)
        }
        out.toString()
    }

    /** Loads the channels of the new playlists. A load already running started without them, so wait for it. */
    private fun reload(c: Context) {
        if (!TvRepo.loading) { TvRepo.refresh(c); return }
        lateinit var after: () -> Unit
        after = { if (!TvRepo.loading) { TvRepo.removeListener(after); TvRepo.refresh(c) } }
        TvRepo.addListener(after)
    }

    /** Marks imported favourites whose channels are now known. Also called after every channel load. */
    @Synchronized
    fun applyPending(c: Context) {
        val pending = load(c)
        if (pending.isEmpty()) return
        val sources = TvSources.all(c).map { it.id }.toSet()
        val (keys, left) = CableTvBackup.match(pending.filter { it.sourceId in sources }, TvRepo.channels)
        val have = TvRepo.favourites(c).toSet()
        keys.filter { it !in have }.asReversed().forEach { TvRepo.toggleFavourite(c, it) }
        save(c, left)
    }

    private fun load(c: Context): List<CableTvBackup.Pending> = try {
        val a = JSONArray(Prefs.sp(c).getString(PENDING, "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }
            .map { CableTvBackup.Pending(it.getString("id"), it.optString("name"), it.getString("src")) }
    } catch (e: Exception) { emptyList() }

    private fun save(c: Context, list: List<CableTvBackup.Pending>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("src", it.sourceId)) }
        Prefs.sp(c).edit().apply { if (list.isEmpty()) remove(PENDING) else putString(PENDING, a.toString()) }.apply()
    }
}
