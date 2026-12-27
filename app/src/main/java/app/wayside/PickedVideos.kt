package app.wayside

import android.content.Context
import android.content.Intent
import android.net.Uri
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
        // The screensaver may use the same file: leave its right to read it alone.
        if (SaverLibrary.mine(c).none { it.uri == uri.toString() })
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

    private fun displayName(c: Context, uri: Uri): String = try {
        c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
            if (cur.moveToFirst()) cur.getString(0)?.substringBeforeLast('.') else null
        } ?: "Video"
    } catch (_: Exception) { "Video" }
}
