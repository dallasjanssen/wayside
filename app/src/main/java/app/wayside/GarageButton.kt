package app.wayside

import android.content.Context
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL

/**
 * One Home Assistant button on the car screen (a garage door, a gate…), usable parked or driving. It calls a webhook
 * and nothing else, so the phone holds no Home Assistant sign-in. The address is a secret: anyone who has it can press
 * the button. It lives in its own settings file, which backups and reports leave out.
 */
object GarageButton {
    const val FILE = "home_button"
    private const val URL_KEY = "url"; private const val NAME = "name"; private const val CONFIRM = "confirm"
    enum class State { READY, ARMED, SENDING, SENT, FAILED }

    private fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    fun url(c: Context): String = sp(c).getString(URL_KEY, "").orEmpty()
    fun isSet(c: Context) = url(c).isNotBlank()
    fun name(c: Context): String = sp(c).getString(NAME, "").orEmpty().ifBlank { "Garage" }
    /** A second tap within 4 seconds, so a bump in the road doesn't open the door. On unless switched off. */
    fun confirm(c: Context) = sp(c).getBoolean(CONFIRM, true)

    fun save(c: Context, url: String, name: String, confirm: Boolean) =
        sp(c).edit().putString(URL_KEY, url.trim()).putString(NAME, name.trim().take(16)).putBoolean(CONFIRM, confirm).apply()
    fun clear(c: Context) = sp(c).edit().clear().apply()

    /** Why this address can't be used, or null when it can. */
    fun problem(address: String): String? = check(address.trim(), Uri.parse(address.trim()).let { it.scheme.orEmpty() to it.host.orEmpty() }, Uri.parse(address.trim()).path.orEmpty())

    /** Pure, for tests. Plain http would show the secret to anyone on the way, so it is for home networks only. */
    internal fun check(address: String, schemeHost: Pair<String, String>, path: String): String? {
        val (scheme, host) = schemeHost
        return when {
            address.isBlank() || host.isBlank() || scheme !in setOf("http", "https") -> "Enter the webhook's full address, starting with https://"
            !path.contains("/api/webhook/") || path.substringAfter("/api/webhook/").isBlank() -> "That isn't a Home Assistant webhook. It looks like https://your-address/api/webhook/your-secret-id"
            scheme == "http" && !isHome(host) -> "Use https:// for an address on the internet, so nobody can read the secret on the way."
            else -> null
        }
    }

    internal fun isHome(host: String): Boolean = host == "localhost" || host.endsWith(".local") || host.startsWith("10.") || host.startsWith("192.168.") ||
        Regex("""172\.(1[6-9]|2\d|3[01])\..*""").matches(host)

    /**
     * Presses it. [done] runs on the main thread: true when Home Assistant answered. It can't tell whether the door
     * moved: Home Assistant answers the same way for a webhook it doesn't know.
     */
    fun press(c: Context, done: (Boolean) -> Unit) {
        val address = url(c)
        if (problem(address) != null) { done(false); return }
        Net.io.execute {
            val ok = try {
                val con = URL(address).openConnection() as HttpURLConnection
                try {
                    con.requestMethod = "POST"; con.doOutput = true; con.instanceFollowRedirects = false; con.useCaches = false
                    con.connectTimeout = 8_000; con.readTimeout = 8_000
                    con.setRequestProperty("Content-Type", "application/json")
                    con.outputStream.use { it.write("{\"source\":\"wayside\"}".toByteArray()) }
                    con.responseCode in 200..299
                } finally { con.disconnect() }
            } catch (_: Exception) { false }
            Net.main.post { done(ok) }
        }
    }
}
