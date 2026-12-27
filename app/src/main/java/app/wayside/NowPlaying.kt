package app.wayside

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

/**
 * Reads a navigation app's next turn for the screen behind the steering wheel.
 * Android only shares other apps' notifications with an app that has "notification access".
 */
class NowPlayingService : NotificationListenerService() {
    // The next turn from a navigation app's notification (stays on the phone).
    override fun onNotificationPosted(sbn: android.service.notification.StatusBarNotification) { try { NavInfo.posted(this, sbn) } catch (_: Exception) {} }
    override fun onNotificationRemoved(sbn: android.service.notification.StatusBarNotification) { try { NavInfo.removed(sbn) } catch (_: Exception) {} }
    override fun onListenerConnected() {
        try { activeNotifications?.forEach { NavInfo.posted(this, it) } } catch (_: Exception) {}
    }
}

/** The "notification access" switch. The class names are kept so access already given stays. */
object NowPlaying {
    fun hasAccess(c: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)

    /** Opens Android's "notification access" screen, where Wayside can be switched on. */
    fun openAccessSettings(c: Context) = try {
        c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (e: Exception) { false }
}
