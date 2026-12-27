package app.wayside

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import rikka.shizuku.Shizuku

/**
 * "Fix with Shizuku": Wayside reinstalls itself through Android's own installer screen, opened with the rights
 * Shizuku has (the same as a computer connected by USB). Android then records two things, and Android Auto wants both:
 * installed by Google Play (kept only when an app with those rights asks) and started by Android's installer.
 * Running "pm install" through Shizuku, the obvious way, gets only the first: the install then counts as started by
 * the shell, which current Android Auto versions refuse. The same method as UnknownAuto and KingInstaller.
 *
 * Works on Android 15 and newer. Older versions check the app that waits for the answer, so there the installer is
 * opened the ordinary way.
 *
 * Only this app is ever installed, only after the user taps the button and allows it in Shizuku, and Android still
 * asks before installing. No other command is ever run through Shizuku.
 */
object ShizukuInstall {
    private const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
    const val SHIZUKU_PAGE = "https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api"
    private const val REQ = 4207
    private const val APK_TYPE = "application/vnd.android.package-archive"

    fun installed(c: Context): Boolean = try { c.packageManager.getPackageInfo(SHIZUKU_PKG, 0); true } catch (_: Exception) { false }
    private fun running(): Boolean = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
    private fun allowed(): Boolean = try { !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED } catch (_: Throwable) { false }
    private fun isXiaomi() = setOf(Build.MANUFACTURER.lowercase(), Build.BRAND.lowercase()).any { it in setOf("xiaomi", "redmi", "poco") }

    /** The button: walks the user through what's missing (install Shizuku, start it, allow Wayside), then reinstalls. */
    fun start(a: Activity) {
        when {
            !installed(a) -> explain(a, tr("Install Shizuku first"),
                tr("Shizuku is a free app that lets Wayside reinstall itself the way Android Auto expects, like a computer connected by cable would. Install it, start it with Wireless debugging (Shizuku shows how), then come back and tap this button again.") +
                    (if (isXiaomi()) "\n\n" + xiaomiNote() else ""),
                tr("Get Shizuku")) { open(a, SHIZUKU_PAGE) }
            !running() -> explain(a, tr("Start Shizuku"),
                tr("Shizuku is installed but not running. Open it and tap Start (with Wireless debugging; Shizuku shows the steps), then come back and tap this button again.") +
                    (if (isXiaomi()) "\n\n" + xiaomiNote() else ""),
                tr("Open Shizuku")) { a.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)?.let { a.startActivity(it) } }
            !allowed() -> {
                val l = object : Shizuku.OnRequestPermissionResultListener {
                    override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                        if (requestCode != REQ) return
                        try { Shizuku.removeRequestPermissionResultListener(this) } catch (_: Throwable) {}
                        a.runOnUiThread { if (grantResult == PackageManager.PERMISSION_GRANTED) confirm(a) else Toast.makeText(a, tr("Wayside wasn't allowed in Shizuku: nothing changed."), Toast.LENGTH_LONG).show() }
                    }
                }
                try { Shizuku.addRequestPermissionResultListener(l); Shizuku.requestPermission(REQ) } catch (e: Throwable) { failed(a, e.message ?: "") }
            }
            else -> confirm(a)
        }
    }

    private fun confirm(a: Activity) = explain(a, tr("Fix with Shizuku"),
        "Android asks whether to update Wayside: tap Update, and Install anyway if Play Protect asks. Your settings and logins stay. Wayside closes for a moment: open it again afterwards.",
        tr("Reinstall")) { reinstall(a) }

    private fun reinstall(a: Activity) = AaInstall.start(a)

    /** Shizuku is running, allowed, and this Android version takes the installer opened this way. */
    fun ready(): Boolean = Build.VERSION.SDK_INT >= 35 && running() && allowed()

    private const val GOOGLE_INSTALLER = "com.google.android.packageinstaller"
    private const val AOSP_INSTALLER = "com.android.packageinstaller"

    /** The phone's own installer screen: Google's when there is one, as Android Auto looks for that name. */
    private fun installerScreen(c: Context, apk: Uri): android.content.ComponentName? {
        @Suppress("DEPRECATION")
        val i = Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(apk, APK_TYPE)
        return c.packageManager.queryIntentActivities(i, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo }
            .filter { it.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 }
            .minByOrNull { when (it.packageName) { GOOGLE_INSTALLER -> 0; AOSP_INSTALLER -> 1; else -> 2 } }
            ?.let { android.content.ComponentName(it.packageName, it.name) }
    }

    /** The command that opens the installer on [apk], naming Google Play. Lets the installer and the shell read the file first. */
    internal fun command(c: Context, apk: Uri): List<String>? {
        val screen = installerScreen(c, apk) ?: return null
        for (p in setOf(screen.packageName, GOOGLE_INSTALLER, AOSP_INSTALLER, "com.android.shell"))
            try { c.grantUriPermission(p, apk, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {} // not on this phone
        return listOf("am", "start", "-n", screen.flattenToString(), "-a", "android.intent.action.INSTALL_PACKAGE",
            "-d", apk.toString(), "-t", APK_TYPE,
            "--es", "android.intent.extra.INSTALLER_PACKAGE_NAME", "com.android.vending",
            "--ez", "android.intent.extra.NOT_UNKNOWN_SOURCE", "true",
            "--es", "android.intent.extra.REFERRER_NAME", "android-app://com.android.vending")
    }

    /** Opens Android's installer on [apk]; [done] says whether it opened (on the main thread). */
    fun openInstaller(a: Activity, apk: Uri, done: (Boolean) -> Unit) {
        val cmd = command(a, apk) ?: return done(false)
        Net.io.execute {
            val out = try {
                // Shizuku started with root: the installer doesn't take a file from root, so become the shell first.
                run(if (Shizuku.getUid() == 0) listOf("su", "2000", "-c", cmd.joinToString(" ") { "'$it'" }) else cmd)
            } catch (e: Throwable) { "Error: " + (e.message ?: e.javaClass.simpleName) }
            val ok = out.contains("Starting") && !out.contains("Error")
            if (!ok) android.util.Log.w("Wayside", "Installer didn't open through Shizuku: $out")
            a.runOnUiThread { if (!a.isFinishing && !a.isDestroyed) done(ok) }
        }
    }

    /** Runs one command through Shizuku; returns what it printed. */
    private fun run(cmd: List<String>): String {
        // Shizuku's process call isn't public in its library since version 12; it's the documented way all
        // installer apps use, reached here directly.
        val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        val p = m.invoke(null, cmd.toTypedArray(), null, null) as Process
        p.outputStream.close()
        val text = (p.inputStream.bufferedReader().readText() + "\n" + p.errorStream.bufferedReader().readText()).trim()
        p.waitFor()
        return text
    }

    private fun failed(a: Activity, out: String) {
        val restricted = out.contains("USER_RESTRICTED") || out.contains("INSTALL_FAILED_ABORTED")
        explain(a, tr("The reinstall didn't go through"),
            (if (restricted && isXiaomi()) xiaomiNote() else if (restricted) tr("Android blocked the install. In Developer options, turn on Install via USB (and on some phones USB debugging (Security settings)), then try again.")
            else tr("Android answered: %1\$s", out.take(200))), null, null)
    }

    private fun xiaomiNote() = tr("On Xiaomi, Redmi and POCO: in Settings › Additional settings › Developer options, also turn on Install via USB and USB debugging (Security settings). Xiaomi asks you to sign in with a Xiaomi account for it, sometimes with a SIM card in the phone.")

    private fun explain(a: Activity, title: String, msg: String, yes: String?, onYes: (() -> Unit)?) {
        if (a.isFinishing || a.isDestroyed) return
        AlertDialog.Builder(a).setTitle(title).setMessage(msg)
            .apply { if (yes != null && onYes != null) { setPositiveButton(yes) { _, _ -> onYes() }; setNegativeButton(tr("Cancel"), null) } else setPositiveButton(tr("OK"), null) }
            .show()
    }

    private fun open(a: Activity, url: String) { try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {} }
}
