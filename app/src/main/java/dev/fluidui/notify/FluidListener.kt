package dev.fluidui.notify

import android.app.Notification
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.fluidui.engine.NotificationContent

/** The newest real notification, kept in memory only. Touch from the main thread. */
object LatestNotification {
    private val main = Handler(Looper.getMainLooper())
    private var key: String? = null
    var content: NotificationContent? = null
        private set
    var observer: (() -> Unit)? = null

    fun publish(newKey: String, value: NotificationContent) {
        main.post {
            key = newKey
            content = value
            observer?.invoke()
        }
    }

    fun remove(oldKey: String) {
        main.post {
            if (key == oldKey) {
                key = null
                content = null
                observer?.invoke()
            }
        }
    }
}

class FluidListener : NotificationListenerService() {

    override fun onListenerConnected() {
        activeNotifications
            ?.sortedByDescending { it.postTime }
            ?.firstNotNullOfOrNull { sbn -> read(sbn)?.let { sbn.key to it } }
            ?.let { (key, content) -> LatestNotification.publish(key, content) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        read(sbn)?.let { content ->
            LatestNotification.publish(sbn.key, content)
            // Keep FLUID UI's own inline-reply test notification in Android's shade,
            // where the native RemoteInput action can be exercised.
            if (sbn.packageName == packageName) return
            NotificationOverlay.enqueue(
                this,
                sbn.key,
                sbn.packageName,
                content,
                sbn.notification.contentIntent,
            ) {
                // Remove the stock shade entry only after the replacement is attached.
                cancelNotification(sbn.key)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        LatestNotification.remove(sbn.key)
    }

    private fun read(sbn: StatusBarNotification): NotificationContent? {
        val n = sbn.notification
        // Skip music players, downloads and group headers: they are not pop-up messages.
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return null

        var name = sbn.packageName
        var icon: Drawable? = null
        try {
            val info = packageManager.getApplicationInfo(sbn.packageName, 0)
            name = packageManager.getApplicationLabel(info).toString()
            icon = packageManager.getApplicationIcon(info)
        } catch (_: PackageManager.NameNotFoundException) {
            // The app is hidden from us; the package name and no icon still work.
        }
        return NotificationContent(name, title, text, icon)
    }
}
