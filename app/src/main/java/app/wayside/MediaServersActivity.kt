package app.wayside

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** My media on the phone: sign in to your Jellyfin server once; the car uses the same sign-in. */
class MediaServersActivity : AppCompatActivity() {
    private lateinit var ui: PhoneUi
    private lateinit var col: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = tr("My media")
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        ui = PhoneUi(this)
        val page = ui.page()
        page.addView(ui.note(tr("Your own media server on the car: continue watching, films, series and music, played in Wayside's own player. ") +
            "Films and series play while parked; music also while driving. Wayside keeps only the server address and a sign-in token on this phone, never your password."))
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(col, ui.lp(8))
        render()
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    private fun render() {
        col.removeAllViews()
        val u = ui
        col.addView(u.section(tr("Your servers")))
        val card = u.card()
        val list = MediaServers.all(this)
        if (list.isEmpty()) u.addRow(card, u.row(u.icon(emoji = "🎬"), tr("No servers yet"), "Add your Jellyfin server below"))
        list.forEach { s ->
            u.addRow(card, u.row(u.icon(emoji = "🟣"), s.name, if (s.user.isBlank()) s.url else "${s.user} · ${s.url}", null,
                u.pill(tr("Remove"), PhoneUi.RED) { MediaServers.remove(this, s.id); render() }))
        }
        col.addView(card)
        col.addView(u.space(12))
        col.addView(u.bigButton(tr("Add Jellyfin server")) { add() })
        col.addView(u.section("Picture quality"))
        val qc = u.card()
        val q = MediaServers.quality(this)
        u.addRow(qc, u.row(u.icon(res = R.drawable.ms_video), MediaServers.QUALITIES.first { it.first == q }.second,
            "Automatic plays the original file on Wi-Fi and asks for a lighter 4 Mbps version on mobile data. A file this phone can't play is always converted.",
            { pickQuality() }, u.chevron()))
        col.addView(qc)
        col.addView(u.note("The phone must be able to reach the server: at home on the same Wi-Fi, or anywhere with a public address."))
        col.addView(u.space(24))
    }

    private fun pickQuality() {
        val all = MediaServers.QUALITIES
        AlertDialog.Builder(this).setTitle("Picture quality")
            .setSingleChoiceItems(all.map { it.second }.toTypedArray(), all.indexOfFirst { it.first == MediaServers.quality(this) }) { d, i -> MediaServers.setQuality(this, all[i].first); d.dismiss(); render() }
            .setNegativeButton(tr("Cancel"), null).show()
    }

    private fun add() {
        val addr = EditText(this).apply { hint = tr("Server address (e.g. 192.168.1.20:8096)"); inputType = InputType.TYPE_TEXT_VARIATION_URI; setSingleLine() }
        val user = EditText(this).apply { hint = tr("Username"); setSingleLine() }
        val pass = EditText(this).apply { hint = tr("Password"); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setSingleLine() }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0); addView(addr); addView(user); addView(pass) }
        AlertDialog.Builder(this).setTitle(tr("Sign in to Jellyfin")).setView(box)
            .setPositiveButton(tr("Sign in")) { _, _ ->
                val a = addr.text.toString(); val n = user.text.toString().trim(); val p = pass.text.toString()
                if (a.isBlank() || n.isBlank()) { toast(tr("Enter the address and the username")); return@setPositiveButton }
                toast(tr("Signing in…"))
                Net.io.execute {
                    val res = try { Result.success(MediaServers.signIn(this, a, n, p)) } catch (e: Exception) { Result.failure(e) }
                    runOnUiThread { if (isFinishing || isDestroyed) return@runOnUiThread;
                        res.onSuccess { toast(tr("Signed in to %1\$s", it.name)); render() }
                            .onFailure { AlertDialog.Builder(this).setTitle(tr("Couldn't sign in")).setMessage(it.message ?: "").setPositiveButton("OK", null).show() }
                    }
                }
            }
            .setNegativeButton(tr("Cancel"), null).show()
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
}
