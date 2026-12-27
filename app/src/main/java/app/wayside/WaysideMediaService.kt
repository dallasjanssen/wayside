package app.wayside

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.browse.MediaBrowser
import android.media.MediaDescription
import android.os.Bundle
import android.service.media.MediaBrowserService

/**
 * Makes Wayside a media app for Android Auto (on by default from 5.0), so what plays in Wayside can show in
 * Android Auto's media card next to another navigation app (e.g. Waze full screen + Wayside's card).
 * The session is [CarMedia]'s: same title, picture and play/pause as the car's media buttons.
 * Nothing new is collected; the list only points back to Wayside's own car screen.
 */

class WaysideMediaService : MediaBrowserService() {
    companion object {
        @Volatile var running = false
        const val PREF = "media_card"
        private const val ROOT = "root"
        private const val EMPTY = "__empty"
        private val TRUSTED = setOf("com.google.android.projection.gearhead", "com.google.android.gms", "com.google.android.googlequicksearchbox",
            "com.google.android.carassistant", "com.android.systemui", "com.android.bluetooth", "com.google.android.bluetooth", "com.google.android.wearable.app")

        /** On by default from 5.0 (Matteo, 21 Dec 2026); off only for someone who switched it off. */
        fun enabled(c: Context) = Prefs.sp(c).getBoolean(PREF, true)

        /** At start-up: the component follows the setting (the manifest has it on). */
        fun sync(c: Context) {
            if (!enabled(c)) try {
                c.packageManager.setComponentEnabledSetting(ComponentName(c, WaysideMediaService::class.java),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            } catch (_: Exception) {}
        }

        /** The service is a manifest component: switched on and off so Android Auto only sees it when wanted. */
        fun setEnabled(c: Context, on: Boolean) {
            Prefs.sp(c).edit().putBoolean(PREF, on).apply()
            c.packageManager.setComponentEnabledSetting(ComponentName(c, WaysideMediaService::class.java),
                if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
        sessionToken = CarMedia.token(this)
        CarMedia.start(this)
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    /**
     * Android Auto, the phone's own media controls and Bluetooth get the list; any other app that binds sees an
     * empty one.
     */
    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot =
        if (clientPackageName in TRUSTED || clientPackageName == packageName || clientUid == android.os.Process.SYSTEM_UID) BrowserRoot(ROOT, null)
        else BrowserRoot(EMPTY, null)

    /** Android Auto's media list only points back to Wayside's car screen. */
    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowser.MediaItem>>) {
        result.sendResult(
            if (parentId == ROOT) mutableListOf(playable("now", tr("What's playing in Wayside"), tr("Choose what to play on Wayside's car screen")))
            else mutableListOf()
        )
    }

    private fun playable(id: String, title: String, sub: String?) = MediaBrowser.MediaItem(
        MediaDescription.Builder().setMediaId(id).setTitle(title).apply { if (sub != null) setSubtitle(sub) }.build(), MediaBrowser.MediaItem.FLAG_PLAYABLE)
}
