package app.wayside.core

import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.wayside.tr

/**
 * Every permission Wayside can use, why, and how to ask for it (5.0 welcome steps and Settings › Permissions).
 * Each is asked one at a time with Android's own screen, only after a tap, and all of them are optional:
 * saying no never blocks anything else. Status is read fresh from Android every time, never remembered.
 */
object Permissions {
    enum class Status { GRANTED, NOT_SET, DENIED, NOT_NEEDED }

    /** [runtime]: Android's permission dialog. Otherwise [settings] opens the right Settings page. */
    class Perm(
        val id: String,
        val title: String,
        val why: String,
        val runtime: Array<String> = emptyArray(),
        val minSdk: Int = 0,
        val settings: ((Context) -> Intent)? = null,
        val special: ((Context) -> Boolean)? = null,
    )

    const val REQ = 4800
    private const val ASKED = "perm_asked_"

    fun all(): List<Perm> = listOf(
        Perm("location", tr("Location"),
            tr("Night colours after dark where you drive, and websites you allow to use it. Approximate is enough."),
            arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION)),
        Perm("videos", tr("Phone videos"),
            tr("Plays the videos saved on this phone on the car screen, parked."),
            arrayOf(if (Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_VIDEO else android.Manifest.permission.READ_EXTERNAL_STORAGE)),
        Perm("music", tr("Navigation turns"),
            tr("Shows your navigation app's next turn on the screen behind the steering wheel. Android calls this notification access."),
            settings = { Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
            special = { c -> app.wayside.NowPlaying.hasAccess(c) }),
        Perm("alarms", tr("Recordings on time"),
            tr("Starts Live TV recordings at the exact minute you set."),
            minSdk = 31,
            settings = { c -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + c.packageName)) },
            special = { c -> Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms() }),
    )

    /** The permissions this phone's Android version has. */
    fun relevant(): List<Perm> = all().filter { Build.VERSION.SDK_INT >= it.minSdk }

    fun status(c: Context, p: Perm): Status {
        if (Build.VERSION.SDK_INT < p.minSdk) return Status.NOT_NEEDED
        p.special?.let { return if (it(c)) Status.GRANTED else Status.NOT_SET }
        if (p.runtime.any { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) return Status.GRANTED
        val asked = c.getSharedPreferences("carhub", Context.MODE_PRIVATE).getBoolean(ASKED + p.id, false)
        return if (asked) Status.DENIED else Status.NOT_SET
    }

    /**
     * Asks for one permission. A runtime one Android won't show again (refused twice) opens Wayside's App info instead,
     * where the user can still allow it.
     */
    fun ask(a: Activity, p: Perm): Boolean {
        val sp = a.getSharedPreferences("carhub", Context.MODE_PRIVATE)
        p.settings?.let { i -> return try { a.startActivity(i(a)); true } catch (_: Exception) { appInfo(a) } }
        val asked = sp.getBoolean(ASKED + p.id, false)
        if (asked && p.runtime.none { a.shouldShowRequestPermissionRationale(it) }) return appInfo(a)
        sp.edit().putBoolean(ASKED + p.id, true).apply()
        a.requestPermissions(p.runtime, REQ)
        return true
    }

    private fun appInfo(a: Activity) = try {
        a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.packageName))); true
    } catch (_: Exception) { false }

    // ---------- notifications (their own step: sending them is not reading other apps' notifications) ----------

    fun notificationsAllowed(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun askNotifications(a: Activity) {
        if (Build.VERSION.SDK_INT < 33) return
        val sp = a.getSharedPreferences("carhub", Context.MODE_PRIVATE)
        if (sp.getBoolean(ASKED + "notifications", false) && !a.shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS)) {
            try { a.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName)) } catch (_: Exception) { appInfo(a) }
            return
        }
        sp.edit().putBoolean(ASKED + "notifications", true).apply()
        a.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ + 1)
    }

    /** Notification kinds the user can switch off one by one (only kinds Wayside really sends). */
    class Kind(val id: String, val title: String, val sub: String)
    fun kinds() = listOf(
        Kind("tv_health", tr("IPTV playlists"), tr("When a playlist stops working or is about to expire")),
        Kind("updates", tr("New Wayside versions"), tr("When an update is out")),
    )
    fun kindOn(c: Context, id: String) = c.getSharedPreferences("carhub", Context.MODE_PRIVATE).getBoolean("notify_$id", true)
    fun setKind(c: Context, id: String, on: Boolean) = c.getSharedPreferences("carhub", Context.MODE_PRIVATE).edit().putBoolean("notify_$id", on).apply()
}
