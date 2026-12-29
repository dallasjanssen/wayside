package app.wayside

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject

/**
 * Videos the user picked on the phone with Android's file picker, from Google Drive or any other app that offers
 * files there. No sign-in and no extra permission: Android lets Wayside read just the files picked. The app that
 * holds a file fetches it when it plays.
 */
object PickedVideos {
    class Picked(val uri: Uri, val name: String)

    private const val KEY = "picked"
    private fun prefs(c: Context) = c.getSharedPreferences("phone_videos", Context.MODE_PRIVATE)

    /** Newest additions first. */
    fun all(c: Context): List<Picked> = try {
        val a = JSONArray(prefs(c).getString(KEY, "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Picked(Uri.parse(it.getString("uri")), it.getString("name")) }
    } catch (_: Exception) { emptyList() }

    private fun save(c: Context, list: List<Picked>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("uri", it.uri.toString()).put("name", it.name)) }
        prefs(c).edit().putString(KEY, a.toString()).apply()
    }

    /** A folder the user chose. While there is one, Phone videos lists what's in the folders, not every video. */
    class Folder(val uri: Uri, val name: String)

    /** A video found in a chosen folder. */
    class Found(val uri: Uri, val name: String, val modified: Long, val size: Long)

    private const val FOLDERS = "folders"
    private const val MAX_DEPTH = 6
    private const val MAX_VIDEOS = 2000
    private val EXTENSIONS = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ts", "mpg", "mpeg")

    fun folders(c: Context): List<Folder> = try {
        val a = JSONArray(prefs(c).getString(FOLDERS, "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Folder(Uri.parse(it.getString("uri")), it.getString("name")) }
    } catch (_: Exception) { emptyList() }

    private fun saveFolders(c: Context, list: List<Folder>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("uri", it.uri.toString()).put("name", it.name)) }
        prefs(c).edit().putString(FOLDERS, a.toString()).apply()
    }

    fun addFolder(c: Context, tree: Uri) {
        try { c.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
        val name = displayName(c, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), stripExtension = false)
        saveFolders(c, (folders(c) + Folder(tree, name)).distinctBy { it.uri })
    }

    fun removeFolder(c: Context, tree: Uri) {
        saveFolders(c, folders(c).filter { it.uri != tree })
        try { c.contentResolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
    }

    fun isVideo(name: String, mime: String?): Boolean =
        mime?.startsWith("video/") == true || name.substringAfterLast('.', "").lowercase() in EXTENSIONS

    /** The videos in the chosen folders and their subfolders, read fresh each time. Call off the main thread. */
    fun inFolders(c: Context): List<Found> {
        val out = LinkedHashMap<Uri, Found>()
        val cols = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)
        folders(c).forEach { folder ->
            fun walk(id: String, depth: Int) {
                val inside = ArrayList<String>()
                try {
                    c.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(folder.uri, id), cols, null, null, null)?.use { cur ->
                        while (cur.moveToNext() && out.size < MAX_VIDEOS) {
                            val child = cur.getString(0) ?: continue
                            val name = cur.getString(1) ?: continue
                            val mime = cur.getString(2)
                            if (name.startsWith(".")) continue // hidden files and folders
                            if (mime == Document.MIME_TYPE_DIR) inside += child
                            else if (isVideo(name, mime)) {
                                val uri = DocumentsContract.buildDocumentUriUsingTree(folder.uri, child)
                                out[uri] = Found(uri, name.substringBeforeLast('.'), cur.getLong(3), cur.getLong(4))
                            }
                        }
                    }
                } catch (_: Exception) {} // the folder was deleted, or its app is gone
                if (depth < MAX_DEPTH) inside.forEach { walk(it, depth + 1) }
            }
            try { walk(DocumentsContract.getTreeDocumentId(folder.uri), 0) } catch (_: Exception) {}
        }
        return out.values.toList()
    }

    /** Keeps the right to read each file after a restart, and lists it once. */
    fun add(c: Context, uris: List<Uri>) {
        val new = uris.map { uri ->
            try { c.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            Picked(uri, displayName(c, uri))
        }
        save(c, (new + all(c)).distinctBy { it.uri })
    }

    fun remove(c: Context, uri: Uri) {
        save(c, all(c).filter { it.uri != uri })
        try { c.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
    }

    /**
     * A number for a picked file, to remember where it was left. Always negative, so it never meets the number of a
     * video saved on the phone.
     */
    fun id(uri: String): Long {
        var h = -3750763034362895579L
        for (ch in uri) h = (h xor ch.code.toLong()) * 1099511628211L
        return h or Long.MIN_VALUE
    }

    private fun displayName(c: Context, uri: Uri, stripExtension: Boolean = true): String = try {
        c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
            if (cur.moveToFirst()) cur.getString(0)?.let { if (stripExtension) it.substringBeforeLast('.') else it } else null
        } ?: "Video"
    } catch (_: Exception) { "Video" }
}
