package dev.fluidui.notify

import android.app.Notification
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.fluidui.engine.NotificationContent

/** Compatibility view for the in-app liquid preview; the pipeline stores every notification. */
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
                val newest = NotificationPipeline.snapshot().firstOrNull()
                key = newest?.key
                content = newest?.let {
                    NotificationContent(
                        appName = it.appName,
                        title = it.title,
                        text = it.text,
                        icon = it.icon,
                    )
                }
                observer?.invoke()
            }
        }
    }
}

class FluidListener : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i("FluidListener", "connected")
        // Rehydrate the entire active set, not just one "latest" notification.
        activeNotifications
            ?.sortedByDescending { it.postTime }
            ?.forEach { sbn -> read(sbn)?.let { publish(sbn, it) } }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        Log.i("FluidListener", "posted ${sbn.packageName} key=${sbn.key}")
        read(sbn)?.let { publish(sbn, it) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        NotificationPipeline.remove(sbn.key)
        LatestNotification.remove(sbn.key)
    }

    private fun publish(sbn: StatusBarNotification, content: NotificationContent) {
        val actions = sbn.notification.actions.orEmpty().mapNotNull { action ->
            val intent = action.actionIntent ?: return@mapNotNull null
            FluidNotificationAction(action.title?.toString().orEmpty(), intent)
        }
        NotificationPipeline.upsert(
            FluidNotification(
                sbn.key,
                sbn.packageName,
                sbn.postTime,
                sbn.isOngoing,
                content.appName,
                content.icon,
                content.title,
                content.text,
                sbn.notification.contentIntent,
                actions,
                sbn,
            ),
        )
        LatestNotification.publish(sbn.key, content)
    }

    private fun read(sbn: StatusBarNotification): NotificationContent? {
        val n = sbn.notification
        // Keep ongoing notifications and group summaries in the pipeline too.
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        var name = sbn.packageName
        var icon: Drawable? = null
        try {
            val info = packageManager.getApplicationInfo(sbn.packageName, 0)
            name = packageManager.getApplicationLabel(info).toString()
            icon = packageManager.getApplicationIcon(info)
        } catch (_: PackageManager.NameNotFoundException) {
            // The package name and no icon still work for hidden/uninstalled packages.
        }
        return NotificationContent(name, title, text, icon)
    }
}
