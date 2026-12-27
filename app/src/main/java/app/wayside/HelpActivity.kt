package app.wayside

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Help & settings: setting Wayside up for Android Auto (with a check of how it was installed), reporting a
 * problem with the details we need, beta versions, and backing up / restoring your settings.
 */
class HelpActivity : AppCompatActivity() {
    private lateinit var ui: PhoneUi
    private lateinit var page: android.widget.LinearLayout

    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            toast(tr("Saving the backup…"))
            Backup.exportAll(this, uri) { ok -> toast(if (ok) tr("Backup saved") else tr("Couldn't save the backup")) }
        }
    }
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmRestore(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = if (faq) tr("Questions and answers") else tr("Advanced")
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        ui = PhoneUi(this)
        page = ui.page()
        render()
    }

    // Back from Android's notification-access screen: show the new On/Off
    override fun onResume() { super.onResume(); render() }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    /** The second page: technical settings, the setup check, questions and answers, diagnostics and backup. */
    private val faq by lazy { intent.getBooleanExtra("faq", false) }
    /** 5.0: everything else moved to the Settings tab; this page is Advanced, or the questions and answers. */
    private val advanced by lazy { !faq }

    /** Whether the phone is connected to Android Auto now (null = not known yet). */
    private var carConnected: Boolean? = null
    private var watchingCar = false

    private fun render() {
        if (!watchingCar) { watchingCar = true; SetupCheck.watchCar(this, this) { c -> if (c != carConnected) { carConnected = c; window.decorView.post { render() } } } }
        page.removeAllViews()
        val u = ui

        if (faq) {
        // ---- FAQ ----
        val steps = u.card()
        listOf(
            "1. Install with the right app" to "Tap Fix now on Wayside's home page, or install the Wayside APK with AAAI, UnknownAuto or KingInstaller. Installing it by tapping the file isn't enough: Android Auto hides it.",
            "2. Is \"Unknown sources\" needed?" to "Not for Wayside: Google says Android Auto's Unknown sources option doesn't apply to apps built like Wayside (with the Car App Library). It only matters for the test media card next to navigation.",
            "3. Still not on the car?" to "Uninstall Wayside, clear Android Auto's storage (Settings › Apps › Android Auto › Storage › Clear cache), then install again with step 1.",
            "\"Android could not parse this APK\"" to "The file was incomplete or the wrong one. Download it again, wait until it's finished (about 8 MB), and pick it from Downloads.",
            "Sound but no picture?" to "Wayside draws with Android Auto's own screen, so it works on Android 15 and 16. If the screen stays black, open Wayside on the phone once, then reconnect the car.",
            "Picture hidden while driving" to "That's on purpose: the picture only shows when the car is parked. Sound and the steering-wheel buttons keep working.",
            "The notification access switch is grey" to "Android protects that setting for apps installed from outside a store (\"Controlled by restricted setting\"). Open Settings › Apps › Wayside › ⋮ › Allow restricted settings, then turn notification access on.",
            "A panel covers part of the car screen" to "On wide screens Android Auto can show a side panel (music, widgets) next to Wayside: Wayside moves beside it. Some cars show Android Auto in a window instead of the whole screen: that's the car's choice.",
            "Web pages black on the car, but Wayside's buttons work" to "On some phones the screen behind the steering wheel takes what the web page needs. In Settings › Car screen, turn Screen behind the steering wheel off (or set \"Ask the car: off\"), turn off the moving background in Preferences, then reconnect the car.",
            "The skip button jumps in the video instead of the next one" to "In Settings › Car screen › Next/previous buttons in videos, choose \"Next video\". It works on YouTube; other sites keep jumping 30 seconds.",
            "A Live TV channel doesn't play" to "Playlists change often. If a source stops working, the next one takes over by itself; check them in Explore › IPTV playlists. Some channels only work in their own country.",
            "A streaming service doesn't play" to "Some services limit playback inside apps like Wayside. In Your services, tap the service › Reset sign-in, then sign in again.",
        ).forEach { (t, d) -> u.addRow(steps, u.row(null, tr(t), tr(d))) }
        page.addView(steps)

            page.addView(u.note(tr("More on GitHub: the install guide and the issues other people reported.")))
            return
        }

        if (advanced) {
        // ---- Technical settings ----
        page.addView(u.section(tr("Technical settings")))
        val st = u.card()
        val delay = Prefs.sp(this).getInt("audio_delay_ms", 0)
        u.addRow(st, u.row(u.icon(res = R.drawable.ms_lyrics, bg = 0xFF00897B.toInt()), tr("Sound and picture in sync"),
            if (delay > 0) tr("Sound held back by %1\$s ms on websites", delay) else tr("Off · if the sound on the car comes before the picture, set a delay"),
            { audioDelayDialog() }, u.pill(if (delay > 0) "$delay ms" else tr("Off"), if (delay > 0) PhoneUi.GREEN else PhoneUi.MUTED, filled = delay > 0) { audioDelayDialog() }))
        u.addRow(st, u.row(u.icon(res = R.drawable.ms_shield, bg = 0xFF455A64.toInt()), tr("Block ads and trackers on websites"),
            if (AdBlock.enabled) tr("On · uses a public list of ad and tracking sites") else tr("Off · some sites may look different when on"),
            null,
            u.pill(if (AdBlock.enabled) tr("On") else tr("Off"), if (AdBlock.enabled) PhoneUi.GREEN else PhoneUi.MUTED, filled = AdBlock.enabled) {
                val on = !AdBlock.enabled
                if (on) toast(tr("Downloading the block list…"))
                AdBlock.setEnabled(this, on) { ok ->
                    if (on && !ok) toast(tr("Couldn't download the block list. Check the connection and try again."))
                    else if (on) toast(tr("Ad blocking on (%1\$s sites)", AdBlock.count()))
                    render()
                }
                render()
            }))
        val simple = Prefs.simpleControls(this)
        u.addRow(st, u.row(u.icon(res = R.drawable.ms_list, bg = 0xFF6D4C41.toInt()), tr("Simple controls"),
            tr("For cars with a knob or touchpad: a highlight moves across Wayside and inside websites. ▲ ▼ move it, ✓ opens, the menu button shows Android Auto's own lists. In move mode, turning the knob moves it too."), null,
            u.pill(if (simple) tr("On") else tr("Off"), if (simple) PhoneUi.GREEN else PhoneUi.MUTED, filled = simple) {
                Prefs.setSimpleControls(this, !simple)
                toast(tr("Applies the next time Wayside opens on the car"))
                render()
            }))
        page.addView(st)

        // ---- Setting up ----
        val again = u.card()
        u.addRow(again, u.row(u.icon(res = R.drawable.ms_update, bg = PhoneUi.ACCENT), tr("Run the set-up guide again"),
            tr("Your car, what you'd like to do, permissions and notifications, from the first step. Nothing already set is lost."),
            { WelcomeActivity.runAgain(this) }, u.chevron()))
        page.addView(again, u.lp(12))
        page.addView(u.section(tr("Setup check")))
        // Setup check: one row per thing Wayside can see, green / red / grey, with a button to fix the red ones.
        val check = u.card()
        SetupCheck.items(this, carConnected).forEach { it ->
            val color = when (it.ok) { true -> PhoneUi.GREEN; false -> PhoneUi.RED; null -> PhoneUi.MUTED }
            val fix = it.fix
            val right = if (it.fixLabel != null && fix != null) arrayOf<View>(u.pill(it.fixLabel, if (it.ok == false) PhoneUi.RED else PhoneUi.BLUE) { fix(this) }) else emptyArray()
            u.addRow(check, u.row(u.icon(res = R.drawable.ms_shield, bg = color), it.title, it.detail, null, *right))
        }
        page.addView(check)
        // ---- Diagnostics ----
        page.addView(u.section(tr("Diagnostics")))
        val diag = u.card()
        u.addRow(diag, u.row(u.icon(res = R.drawable.ms_web, bg = PhoneUi.BLUE), tr("Report a problem"),
            tr("Opens a GitHub issue with your Wayside version, phone, Android and browser details filled in. Add what happened and a screenshot."),
            { openLink(Diagnostics.reportUrl(this)) }, u.chevron()))
        u.addRow(diag, u.row(u.icon(res = R.drawable.ms_list, bg = 0xFF455A64.toInt()), tr("Performance report"),
            tr("If Wayside gets slow or freezes on the car: memory, slow frames and screen changes from the last drive. Nothing is sent unless you share it."),
            { showPerfReport() }, u.chevron()))
        u.addRow(diag, u.row(u.icon(res = R.drawable.ms_list, bg = PhoneUi.GREEN), tr("Send full configuration"),
            tr("A file with Wayside's settings, your phone, Android, Android Auto and Google app versions and the car's last state, for debugging. No sign-ins, codes, links or history. You choose who gets it."),
            { ConfigReport.share(this) }, u.chevron()))
        page.addView(diag)

        // ---- Android Auto install ----
        val fixCard = u.card()
        u.addRow(fixCard, u.row(u.icon(res = R.drawable.ms_folder), tr("Fix for Android Auto"),
            tr("Installed by %1\$s. Reinstalls Wayside (or installs the newest version) so Android Auto lists it. Settings are kept.", Diagnostics.installerName(Diagnostics.installer(this))) + " " + tr("Experimental: it may not work on every phone."),
            { AaInstall.start(this) }, u.chevron()))
        page.addView(fixCard, u.lp(12))

        page.addView(u.note(tr("Wayside %1\$s · Android %2\$s · %3\$s %4\$s", Updates.current(this), Build.VERSION.RELEASE, Build.MANUFACTURER, Build.MODEL)).apply {
            // Hidden developer menu: tap the version 5 times
            setOnClickListener {
                val now = android.os.SystemClock.elapsedRealtime()
                devTaps = if (now - devTapAt < 1500) devTaps + 1 else 1; devTapAt = now
                if (devTaps >= 5) { devTaps = 0; developerMenu() }
            }
        })
            return
        }


    }

    private var devTaps = 0
    private var devTapAt = 0L

    /** Hidden developer menu (5 taps on the version). Testing aids only: nothing here can show video while moving. */
    private fun developerMenu() {
        val pretend = CarController.pretendDriving
        val items = arrayOf(
            "Pretend to be driving: " + if (pretend) "on" else "off",
            "Car state now",
            "Last crash",
            "Setup check summary",
        )
        AlertDialog.Builder(this).setTitle("Developer menu")
            .setItems(items) { _, i ->
                when (i) {
                    0 -> { CarController.pretendDriving = !pretend
                        toast(if (!pretend) "The car screen now behaves as if moving, until you turn this off or Wayside restarts" else "Back to the real speed") }
                    1 -> showText("Car state now", CarController.debugState())
                    2 -> showText("Last crash", CrashLog.last(this) ?: "No crash recorded")
                    3 -> showText("Setup check summary", SetupCheck.summary(this))
                }
            }
            .setNegativeButton("Close", null).show()
    }

    private fun showText(title: String, text: String) {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val body = android.widget.ScrollView(this).apply {
            addView(android.widget.TextView(this@HelpActivity).apply { this.text = text; textSize = 13f; setTextIsSelectable(true); setPadding(pad, pad / 2, pad, 0) })
        }
        AlertDialog.Builder(this).setTitle(title).setView(body)
            .setNeutralButton(tr("Copy")) { _, _ ->
                getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Wayside", text))
                toast(tr("Copied"))
            }
            .setPositiveButton(tr("Close")) { _, _ -> developerMenu() }.show()
    }

    /** The performance report, to copy or share (for example into a GitHub issue). It stays on the phone otherwise. */
    private fun showPerfReport() {
        val text = Perf.report(this)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val body = android.widget.ScrollView(this).apply {
            addView(android.widget.TextView(this@HelpActivity).apply { this.text = text; textSize = 13f; setTextIsSelectable(true); setPadding(pad, pad / 2, pad, 0) })
        }
        AlertDialog.Builder(this).setTitle(tr("Performance report")).setView(body)
            .setPositiveButton(tr("Share")) { _, _ ->
                try { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), tr("Performance report"))) } catch (_: Exception) {}
            }
            .setNeutralButton(tr("Copy")) { _, _ ->
                getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Wayside", text))
                toast(tr("Copied"))
            }
            .setNegativeButton(tr("Close"), null).show()
    }

    private fun confirmRestore(uri: Uri) {
        AlertDialog.Builder(this).setTitle(tr("Restore these settings?"))
            .setMessage(tr("Your current settings are replaced by the ones in the file. Sign-ins stay as they are."))
            .setPositiveButton(tr("Restore")) { _, _ ->
                toast(tr("Restoring…"))
                Backup.importAll(this, uri) { ok ->
                    if (ok) { toast(tr("Restored. Wayside is restarting…")); page.postDelayed({ Backup.restart(this) }, 600) }
                    else toast(tr("That file isn't a Wayside backup"))
                }
            }
            .setNegativeButton(tr("Cancel"), null).show()
    }

    private fun openLink(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { toast(tr("Open %1\$s in your browser", url)) }
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    /** Audio delay: 0–1000 ms in 20 ms steps, applied live to the car screen while you adjust it. */
    private fun audioDelayDialog() {
        val sp = Prefs.sp(this); val start = sp.getInt("audio_delay_ms", 0)
        val label = android.widget.TextView(this).apply { textSize = 22f; gravity = android.view.Gravity.CENTER }
        fun show(ms: Int) { label.text = if (ms == 0) tr("Off") else "$ms ms" }
        val bar = android.widget.SeekBar(this).apply { max = 50; progress = start / 20
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: android.widget.SeekBar, p: Int, user: Boolean) { val ms = p * 20; show(ms); sp.edit().putInt("audio_delay_ms", ms).apply(); CarController.applyAudioDelay(ms) }
                override fun onStartTrackingTouch(b: android.widget.SeekBar) {}
                override fun onStopTrackingTouch(b: android.widget.SeekBar) {}
            }) }
        show(start)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val box = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(pad, pad / 2, pad, 0); addView(label); addView(bar) }
        AlertDialog.Builder(this).setTitle(tr("Sound and picture in sync"))
            .setMessage(tr("On the car the picture often arrives a little after the sound. Play a video with people talking and slide until their lips match. Works on websites like YouTube; most people need 100–300 ms."))
            .setView(box).setPositiveButton(tr("Done")) { _, _ -> recreate() }
            .setOnCancelListener { recreate() }.show()
    }
}

/** Details for "Report a problem" and the install check. */
object Diagnostics {
    private const val NEW_ISSUE = "https://github.com/dallasjanssen/wayside/issues/new"

    fun installer(c: Context): String? = try {
        if (Build.VERSION.SDK_INT >= 30) c.packageManager.getInstallSourceInfo(c.packageName).installingPackageName
        else @Suppress("DEPRECATION") c.packageManager.getInstallerPackageName(c.packageName)
    } catch (e: Exception) { null }

    /** The app that started the install ("requested by"), or null when Android doesn't say (Android 10 and older). */
    fun initiator(c: Context): String? = try {
        if (Build.VERSION.SDK_INT >= 30) c.packageManager.getInstallSourceInfo(c.packageName).initiatingPackageName else null
    } catch (e: Exception) { null }

    /**
     * Will Android Auto list this app? It checks two things: the recorded installer must be Google Play, and the
     * install must have been started by Android's own installer (or Google Play). An install started from a computer
     * or the shell ("com.android.shell") is refused even when it names Google Play as the installer.
     */
    fun aaAccepts(installer: String?, initiator: String?): Boolean =
        installerLooksOk(installer) && (initiator == null || installerLooksOk(initiator) || initiator.contains("packageinstaller"))
    fun aaAccepts(c: Context): Boolean = aaAccepts(installer(c), initiator(c))

    /** Who installed it, naming the shell when that's what Android Auto objects to. */
    fun installedBy(c: Context): String {
        val i = installer(c)
        return if (installerLooksOk(i) && !aaAccepts(c)) tr("a computer or Shizuku command (Android Auto refuses those)") else installerName(i)
    }

    /** The recorded installer is Google Play. Only half of Android Auto's check: see [aaAccepts]. */
    fun installerLooksOk(pkg: String?) = pkg == "com.android.vending" || pkg == "com.google.android.feedback"

    fun installerName(pkg: String?) = when (pkg) {
        null -> tr("an unknown app")
        "com.android.vending" -> tr("Google Play (as Android Auto expects)")
        "com.google.android.packageinstaller", "com.android.packageinstaller" -> tr("Android's file installer")
        "org.fdroid.fdroid", "org.fdroid.basic" -> "F-Droid"
        else -> pkg
    }

    private fun versionOf(c: Context, pkg: String) = try { c.packageManager.getPackageInfo(pkg, 0).versionName ?: "?" } catch (e: Exception) { tr("not installed") }

    fun webViewVersion(): String = try {
        if (Build.VERSION.SDK_INT >= 26) android.webkit.WebView.getCurrentWebViewPackage()?.versionName ?: "?" else "?"
    } catch (e: Exception) { "?" }

    fun text(c: Context): String = buildString {
        appendLine("- Wayside: ${Updates.current(c)}${if (Updates.beta(c)) " (beta versions on)" else ""}")
        appendLine("- Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("- Android Auto: ${versionOf(c, "com.google.android.projection.gearhead")}")
        appendLine("- Browser engine (WebView): ${webViewVersion()}")
        appendLine("- Installed by: ${installer(c) ?: "unknown"}, started by ${initiator(c) ?: "unknown"} (Android Auto ${if (aaAccepts(c)) "should list it" else "will hide it"})")
        appendLine("- Setup check: ${SetupCheck.summary(c)}")
        appendLine("- Services: ${Sites.load(c).joinToString { it.name + if (it.desktop) " (computer)" else " (phone)" }.ifBlank { "none" }}")
        CrashLog.last(c)?.let { appendLine("- Last crash: ${it.lines().firstOrNull()?.take(200)}") }
    }

    fun reportUrl(c: Context): String {
        val body = "**What happened?**\n\n\n**What did you expect?**\n\n\n**Screenshots** (drag them here)\n\n\n**Details** (filled in by Wayside)\n" + text(c)
        return Uri.parse(NEW_ISSUE).buildUpon()
            .appendQueryParameter("title", "")
            .appendQueryParameter("body", body)
            .build().toString()
    }
}

/** Backup of every setting file as one zip. Sign-ins (cookies) live elsewhere and stay out. */
object Backup {
    private const val PREFS_FILE = "carhub.xml"
    private val SERVERS = Regex("""<string name="media_servers">[^<]*</string>""")
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun dir(c: Context) = File(c.applicationInfo.dataDir, "shared_prefs")

    /** Wayside's own settings only: not the update check, nor files Android's browser or Google libraries keep. */
    private fun keep(name: String) = name.endsWith(".xml") && name != "updates.xml" && name != "vpn.xml" && name != GarageButton.FILE + ".xml" && name != "stats.xml" &&
        !name.startsWith("WebView") && !name.startsWith("com.google") && !name.startsWith("androidx")

    /** In the background; [done] runs on the main thread. */
    fun exportAll(a: android.app.Activity, uri: Uri, done: (Boolean) -> Unit) {
        Thread { val ok = export(a, uri); a.runOnUiThread { done(ok) } }.start()
    }

    fun importAll(a: android.app.Activity, uri: Uri, done: (Boolean) -> Unit) {
        Thread { val ok = import(a, uri); a.runOnUiThread { done(ok) } }.start()
    }

    fun export(c: Context, uri: Uri): Boolean = try {
        c.contentResolver.openOutputStream(uri)!!.use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("wayside-backup.txt")); zip.write("Wayside ${Updates.current(c)}".toByteArray()); zip.closeEntry()
                dir(c).listFiles { f -> keep(f.name) }?.forEach { f ->
                    zip.putNextEntry(ZipEntry("prefs/" + f.name))
                    // My media sign-ins (tokens) stay on the phone.
                    if (f.name == PREFS_FILE) zip.write(f.readText().replace(SERVERS, "").toByteArray()) else f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        true
    } catch (e: Exception) { false }

    // Limits for a restore: a damaged or hostile zip must not fill the phone or run out of memory.
    private const val MAX_ENTRIES = 3000
    private const val MAX_SETTING_BYTES = 2L * 1024 * 1024         // one settings file
    private const val MAX_TOTAL_BYTES = 32L * 1024 * 1024    // everything together

    private class TooBig : Exception()

    /** Copies at most [max] bytes of the current zip entry; more = the restore stops. */
    private fun readLimited(zip: ZipInputStream, max: Long, total: LongArray, out: java.io.OutputStream) {
        val buf = ByteArray(64 * 1024)
        var n = 0L
        while (true) {
            val r = zip.read(buf); if (r < 0) break
            n += r; total[0] += r
            if (n > max || total[0] > MAX_TOTAL_BYTES) throw TooBig()
            out.write(buf, 0, r)
        }
    }

    /**
     * Restores the settings: everything is read first, with size limits, and checked (it must be a Wayside or Wayside
     * backup). Anything wrong, and nothing on the phone has changed.
     */
    fun import(c: Context, uri: Uri): Boolean = try { importChecked(c, uri) } catch (e: Exception) { false }

    private fun importChecked(c: Context, uri: Uri): Boolean {
        val files = HashMap<String, ByteArray>()
        var marked = false
        val total = LongArray(1)
        var entries = 0
        c.contentResolver.openInputStream(uri)!!.use { inp ->
            ZipInputStream(inp).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (++entries > MAX_ENTRIES) return false
                    if (e.isDirectory) continue
                    if (e.name.endsWith("-backup.txt")) { marked = true; continue }
                    val name = e.name.removePrefix("prefs/")
                    // Only plain setting files: no folders, no "../" tricks.
                    if (e.name.startsWith("prefs/") && keep(name) && '/' !in name && !name.startsWith(".")) {
                        val b = java.io.ByteArrayOutputStream(); readLimited(zip, MAX_SETTING_BYTES, total, b)
                        files[name] = b.toByteArray()
                    }
                }
            }
        }
        if (!marked || files.isEmpty()) return false
        return run {
            dir(c).mkdirs()
            val myServers = Prefs.sp(c).getString("media_servers", null)
            files.forEach { (n, b) ->
                var bytes = b
                if (n == PREFS_FILE) {
                    val xml = String(b, Charsets.UTF_8)
                    var cleaned = xml
                    // Keep the servers already added on this phone.
                    cleaned = cleaned.replace(SERVERS, "")
                    if (myServers != null) {
                        cleaned = cleaned.replace(Regex("<map\\s*/>"), "<map></map>") // an empty settings file has no </map> to add to
                        cleaned = cleaned.replace("</map>", "    <string name=\"media_servers\">${esc(myServers)}</string>\n</map>")
                    }
                    bytes = cleaned.toByteArray(Charsets.UTF_8)
                }
                File(dir(c), n).writeBytes(bytes)
            }
            true
        }
    }

    /** Settings are kept in memory while Wayside runs: start it again so it reads the restored files. */
    fun restart(c: Context) {
        // Ask Android to open Wayside's home screen, then end this process: Android starts a fresh one for it.
        val i = c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        c.startActivity(i)
        Runtime.getRuntime().exit(0)
    }
}
