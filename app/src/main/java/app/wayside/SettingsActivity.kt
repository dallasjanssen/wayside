package app.wayside

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** Everything that isn't a source, grouped by what you're trying to do. Opened from the main screen. */
class SettingsActivity : AppCompatActivity() {
    private lateinit var list: LinearLayout
    private lateinit var ui: PhoneUi

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = tr("Settings")
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        ui = PhoneUi(this)
        list = ui.page()
    }

    override fun onResume() { super.onResume(); render() } // back from Android's settings: read the real state again

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    private fun render() {
        list.removeAllViews()
        val u = ui

        list.addView(u.section(tr("What shows on the car")))
        val shows = u.card()
        val off = Tiles.SECTIONS.count { !Tiles.on(this, it.key) }
        u.addRow(shows, u.row(u.icon(res = R.drawable.ms_order, bg = PhoneUi.ACCENT), tr("Sections"),
            if (off == 0) tr("Choose what Wayside shows: Live TV, streaming, videos and more") else tr("%1\$s turned off · tap to change", off),
            { startActivity(Intent(this, SectionsActivity::class.java)) }, u.chevron()))
        u.addRow(shows, u.row(u.icon(res = R.drawable.ms_order), tr("Car screen tiles"), tr("Put the tiles in your order, hide the ones you don't use"),
            { startActivity(Intent(this, TilesActivity::class.java)) }, u.chevron()))
        val mc = WaysideMediaService.enabled(this)
        u.addRow(shows, u.row(u.icon(res = R.drawable.ic_fill), tr("Wayside in Android Auto's media list"),
            tr("What plays in Wayside on Android Auto's media card, next to Waze or Maps. Reconnect the car after switching."), null,
            u.pill(if (mc) tr("On") else tr("Off"), if (mc) PhoneUi.GREEN else PhoneUi.MUTED, filled = mc) { WaysideMediaService.setEnabled(this, !mc); render() }))
        val moving = AmbientView.isOn(this)
        u.addRow(shows, u.row(u.icon(res = R.drawable.ms_landscape, bg = 0xFF2A2F6B.toInt()), tr("Moving background"),
            tr("Soft waves of light behind the car's home screen"), null,
            u.pill(if (moving) tr("On") else tr("Off"), if (moving) PhoneUi.GREEN else PhoneUi.MUTED, filled = moving) { AmbientView.setOn(this, !moving); render() }))
        list.addView(shows)

        list.addView(u.section(tr("Fit the car screen")))
        val screen = u.card()
        val pct = (Prefs.carScale(this) * 100).toInt()
        u.addRow(screen, u.row(u.icon(res = R.drawable.ms_zoom), tr("Size: %1\$s%%", pct), tr("Applies the next time you connect to the car"), null,
            u.pill("−", PhoneUi.PLAIN) { changeScale(-0.1f) }, u.pill("+", PhoneUi.PLAIN) { changeScale(0.1f) }))
        val mg = Prefs.carMargins(this)
        u.addRow(screen, u.row(u.icon(res = R.drawable.ms_screen), tr("Car screen margins"),
            if (mg.all { it == 0 }) tr("If Android Auto covers part of Wayside, move it inward") else tr("Left %1\$s · top %2\$s · right %3\$s · bottom %4\$s", mg[0], mg[1], mg[2], mg[3]),
            { pickMargins() }, u.chevron()))
        val vf = Prefs.sp(this).getBoolean("video_fill", true)
        u.addRow(screen, u.row(u.icon(res = R.drawable.ic_fill), tr("Videos fill the screen"),
            tr("When a programme starts, it takes the whole car screen. ✕ or Back brings the buttons back."), null,
            u.pill(if (vf) tr("On") else tr("Off"), if (vf) PhoneUi.GREEN else PhoneUi.MUTED, filled = vf) { Prefs.sp(this).edit().putBoolean("video_fill", !vf).apply(); render() }))
        val nm = Night.mode(this)
        u.addRow(screen, u.row(u.icon(res = R.drawable.ms_rocket, bg = 0xFF1A237E.toInt()), tr("Night mode on the car"),
            when (nm) { Night.NIGHT -> tr("Always night colours"); Night.DAY -> tr("Always day colours")
                else -> tr("Automatic · follows the car (its lights), else sunset where you are") },
            { Night.setMode(this, (nm + 1) % 3); render() },
            u.pill(when (nm) { Night.NIGHT -> tr("Night"); Night.DAY -> tr("Day"); else -> tr("Auto") }, PhoneUi.PLAIN, filled = true) { Night.setMode(this, (nm + 1) % 3); render() }))
        val claim = Prefs.sp(this).getBoolean("cluster_claim", false)
        val cl = Cluster.wanted(this)
        u.addRow(screen, u.row(u.icon(res = R.drawable.ms_rocket, bg = if (Cluster.active) PhoneUi.GREEN else 0xFF37474F.toInt()), tr("Screen behind the steering wheel"),
            if (!cl) tr("Off: Google Maps keeps the screen behind the wheel and its turn messages while Wayside is open.") +
                (if (Cluster.pending) " " + tr("Changes the next time you connect.") else "")
            else (if (Cluster.active) tr("Shown on the car now.") + " " else "") +
                tr("Wayside shows what plays there, on cars that offer it. While Wayside is open, Google Maps leaves that screen.") +
                (if (Cluster.pending) " " + tr("Changes the next time you connect.") else ""),
            { Cluster.setWanted(this, !cl); render() },
            u.pill(if (cl) tr("On") else tr("Off"), if (cl) PhoneUi.GREEN else PhoneUi.MUTED, filled = cl) { Cluster.setWanted(this, !cl); render() }))
        if (cl) u.addRow(screen, u.row(u.icon(res = R.drawable.ms_rocket, bg = 0xFF37474F.toInt()), tr("Ask the car"),
            tr("If nothing appears behind the wheel: the car then treats Wayside as the navigation app, which stops a Google Maps route.") + " " +
                tr("On some phones it makes web pages black on the car: if that happens, turn it off."),
            null,
            u.pill(if (claim) tr("Ask the car: on") else tr("Ask the car: off"), if (claim) PhoneUi.GREEN else PhoneUi.MUTED, filled = claim) {
                Prefs.sp(this).edit().putBoolean("cluster_claim", !claim).apply(); render()
            }))
        val nav = NowPlaying.hasAccess(this)
        u.addRow(screen, u.row(u.icon(res = R.drawable.ms_screen), tr("Navigation turns behind the wheel"),
            if (nav) tr("On · shows your navigation app's next turn on the screen behind the steering wheel") else tr("Tap to allow “notification access”, so Wayside can show your navigation app's next turn behind the steering wheel"),
            { if (!NowPlaying.openAccessSettings(this)) toast(tr("Open Settings › Notifications › Notification access")) },
            u.pill(if (nav) tr("On") else tr("Off"), if (nav) PhoneUi.GREEN else PhoneUi.MUTED, filled = nav) {
                if (!NowPlaying.openAccessSettings(this)) toast(tr("Open Settings › Notifications › Notification access"))
            }))
        list.addView(screen)

        list.addView(u.section(tr("Buttons in the car")))
        val buttons = u.card()
        val next = Prefs.sp(this).getString("skip_mode", "seek") == "next"
        u.addRow(buttons, u.row(u.icon(res = R.drawable.ms_rocket, bg = 0xFF5E35B1.toInt()), tr("Next/previous buttons in videos"),
            tr("The steering wheel's skip buttons on YouTube: jump 30 seconds, or go to the next video. Other sites always jump."), null,
            u.pill(if (next) tr("Next video") else tr("Jump 30 s"), PhoneUi.PLAIN, filled = true) {
                Prefs.sp(this).edit().putString("skip_mode", if (next) "seek" else "next").apply(); render()
            }))
        u.addRow(buttons, u.row(u.icon(res = SideButton.icon(this)), tr("Second side button"), SideButton.label(this), {
            val ch = SideButton.choices(this); val cur = SideButton.get(this)
            android.app.AlertDialog.Builder(this).setTitle(tr("Second side button"))
                .setSingleChoiceItems(ch.map { it.second }.toTypedArray(), ch.indexOfFirst { it.first == cur }) { d, i -> SideButton.set(this, ch[i].first); d.dismiss(); render() }
                .setNegativeButton(tr("Cancel"), null).show()
        }, u.chevron()))
        list.addView(buttons)

        list.addView(u.section(tr("This phone")))
        val phone = u.card()
        val langName = L10n.LANGUAGES[L10n.chosen(this)].takeUnless { it.isNullOrEmpty() } ?: tr("Phone's language")
        u.addRow(phone, u.row(u.icon(res = R.drawable.ms_web, bg = 0xFF3949AB.toInt()), tr("Language"), langName, { chooseLanguage() }, u.chevron()))
        val hap = Haptics.on(this)
        u.addRow(phone, u.row(u.icon(emoji = "📳"), tr("Vibration on the phone"),
            tr("A short tick when you press a button for the car"), null,
            u.pill(if (hap) tr("On") else tr("Off"), if (hap) PhoneUi.GREEN else PhoneUi.MUTED, filled = hap) { Haptics.set(this, !hap); if (!hap) Haptics.tap(this); render() }))
        u.addRow(phone, u.row(u.icon(res = R.drawable.ms_apps), tr("Permissions"), tr("Location, phone videos and more, one at a time"),
            { startActivity(Intent(this, WelcomeActivity::class.java).putExtra(WelcomeActivity.EXTRA_PAGE, WelcomeActivity.P_PERMS)) }, u.chevron()))
        u.addRow(phone, u.row(u.icon(res = R.drawable.ms_apps), tr("Notifications"), tr("Which ones Wayside sends"),
            { startActivity(Intent(this, WelcomeActivity::class.java).putExtra(WelcomeActivity.EXTRA_PAGE, WelcomeActivity.P_NOTIFY)) }, u.chevron()))
        if (Tiles.on(this, "x:continue") && Tiles.on(this, "x:streaming")) u.addRow(phone, u.row(u.icon(res = R.drawable.ms_clear), tr("Clear “Continue watching”"), null, {
            WatchStore.clear(this); toast(tr("Cleared"))
        }))
        list.addView(phone)

        list.addView(u.section(tr("Updates and backup")))
        val keep = u.card()
        val beta = Updates.beta(this)
        if (Updates.fromStore(this)) u.addRow(keep, u.row(u.icon(res = R.drawable.ms_update, bg = 0xFF8E44AD.toInt()), tr("Updates"),
            tr("Updates come from the app you installed Wayside with")))
        else u.addRow(keep, u.row(u.icon(res = R.drawable.ms_update, bg = 0xFF8E44AD.toInt()), tr("Beta versions"),
            if (beta) tr("On · you get test versions first. They can have bugs: report them with “Report a problem”.") else tr("Off · you only get finished versions"), null,
            u.pill(if (beta) tr("On") else tr("Off"), if (beta) PhoneUi.GREEN else PhoneUi.MUTED, filled = beta) {
                Updates.setBeta(this, !beta)
                Updates.check(this, force = true) { toast(tr("Wayside %1\$s is available", it.version)) }
                render()
            }))
        u.addRow(keep, u.row(u.icon(res = R.drawable.ms_folder, bg = PhoneUi.GREEN), tr("Export everything"),
            tr("Settings, services, tiles, TV sources, in one file. Sign-ins aren't included; on another phone, add your Google Drive videos again."), null,
            u.pill(tr("Export"), PhoneUi.GREEN, filled = true) { saveBackup.launch("Wayside-backup.zip") }))
        u.addRow(keep, u.row(u.icon(res = R.drawable.ms_folder), tr("Restore a backup"), tr("From a backup file. Wayside restarts afterwards."),
            { openBackup.launch(arrayOf("application/zip", "application/octet-stream")) }, u.chevron()))
        list.addView(keep)

        list.addView(u.section(tr("Fix a problem")))
        val trouble = u.card()
        val red = SetupCheck.items(this, null).count { it.ok == false }
        u.addRow(trouble, u.row(u.icon(res = R.drawable.ms_list, bg = if (red > 0) PhoneUi.RED else 0xFF455A64.toInt()), tr("Setup check and advanced"),
            if (red > 0) tr("%1\$s things to fix in the setup check · fix for Android Auto, sound sync, ad blocking, diagnostics", red.toString())
            else tr("Setup check, fix for Android Auto, sound sync, ad blocking, simple controls, diagnostics"),
            { startActivity(Intent(this, HelpActivity::class.java).putExtra("advanced", true)) }, u.chevron()))
        u.addRow(trouble, u.row(u.icon(res = R.drawable.ms_list, bg = PhoneUi.ACCENT), tr("Questions and answers"), tr("Installing, the car screen, sound"),
            { startActivity(Intent(this, HelpActivity::class.java).putExtra("faq", true)) }, u.chevron()))
        u.addRow(trouble, u.row(u.icon(res = R.drawable.ms_web, bg = PhoneUi.PLAIN), tr("Report a problem"),
            tr("Opens a GitHub issue with your Wayside version, phone, Android and browser details filled in. Add what happened and a screenshot."),
            { openLink(Diagnostics.reportUrl(this)) }, u.chevron()))
        list.addView(trouble)

        // ---- About ----
        list.addView(u.section(tr("About")))
        val about = u.card()
        u.addRow(about, u.row(u.icon(res = R.drawable.ms_web), tr("Privacy details"), tr("Exactly what is and isn't collected"),
            { openLink("https://github.com/dallasjanssen/wayside/blob/wayside/docs/PRIVACY.md") }, u.chevron()))
        u.addRow(about, u.row(u.icon(res = R.drawable.ms_order), tr("All versions"), tr("Release notes and downloads on GitHub"),
            { openLink(Updates.ALL_PAGE) }, u.chevron()))
        u.addRow(about, u.row(u.icon(res = R.drawable.ms_list), "Licenses", "Open source, MIT license",
            { openLink("https://github.com/dallasjanssen/wayside/blob/wayside/NOTICE.md") }, u.chevron()))
        list.addView(about)
        list.addView(u.note(tr("Wayside %1\$s · Android %2\$s · %3\$s %4\$s", Updates.current(this), Build.VERSION.RELEASE, Build.MANUFACTURER, Build.MODEL)))
        list.addView(u.space(24))
    }

    private val saveBackup = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) { toast(tr("Saving the backup…")); Backup.exportAll(this, uri) { ok -> toast(if (ok) tr("Backup saved") else tr("Couldn't save the backup")) } }
    }
    private val openBackup = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) AlertDialog.Builder(this).setTitle(tr("Restore these settings?"))
            .setMessage(tr("Your current settings are replaced by the ones in the file. Sign-ins stay as they are."))
            .setPositiveButton(tr("Restore")) { _, _ ->
                toast(tr("Restoring…"))
                Backup.importAll(this, uri) { ok ->
                    if (ok) { toast(tr("Restored. Wayside is restarting…")); window.decorView.postDelayed({ Backup.restart(this) }, 600) }
                    else toast(tr("That file isn't a Wayside backup"))
                }
            }.setNegativeButton(tr("Cancel"), null).show()
    }

    private fun chooseLanguage() {
        val codes = L10n.LANGUAGES.keys.toList()
        val names = codes.map { L10n.LANGUAGES[it].takeUnless { n -> n.isNullOrEmpty() } ?: tr("Phone's language") }.toTypedArray()
        AlertDialog.Builder(this).setTitle(tr("Language"))
            .setSingleChoiceItems(names, codes.indexOf(L10n.chosen(this))) { d, i ->
                d.dismiss()
                if (codes[i] == L10n.chosen(this)) return@setSingleChoiceItems
                L10n.set(this, codes[i])
                toast(tr("Restarting Wayside…"))
                Backup.restart(this)
            }.setNegativeButton(tr("Cancel"), null).show()
    }

    private fun openLink(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) } catch (e: Exception) { toast(tr("Open %1\$s in your browser", url)) }
    }

    /** Four sliders, applied live on the car while you move them. */
    private fun pickMargins() {
        val d = resources.displayMetrics.density
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0) }
        val names = listOf(tr("Left"), tr("Top"), tr("Right"), tr("Bottom"))
        val now = Prefs.carMargins(this)
        names.forEachIndexed { i, n ->
            val label = android.widget.TextView(this).apply { textSize = 15f; text = "$n: ${now[i]}" }
            box.addView(label)
            box.addView(android.widget.SeekBar(this).apply {
                max = 160; progress = now[i]
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: android.widget.SeekBar, p: Int, user: Boolean) {
                        if (!user) return
                        label.text = "$n: $p"; Prefs.setCarMargin(this@SettingsActivity, i, p); CarController.refreshMargins()
                    }
                    override fun onStartTrackingTouch(sb: android.widget.SeekBar) {}
                    override fun onStopTrackingTouch(sb: android.widget.SeekBar) {}
                })
            })
        }
        android.app.AlertDialog.Builder(this).setTitle(tr("Car screen margins"))
            .setMessage(tr("Use this only if Android Auto's own buttons cover part of Wayside. You can watch the car screen while you move the sliders."))
            .setView(box)
            .setPositiveButton(tr("Done")) { _, _ -> render() }
            .setNeutralButton(tr("Reset")) { _, _ -> (0..3).forEach { Prefs.setCarMargin(this, it, 0) }; CarController.refreshMargins(); render() }
            .show()
    }

    private fun changeScale(delta: Float) {
        Prefs.setCarScale(this, Prefs.carScale(this) + delta)
        render()
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}
