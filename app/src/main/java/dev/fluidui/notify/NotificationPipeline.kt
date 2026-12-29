package dev.fluidui.notify

import android.app.PendingIntent
import android.service.notification.StatusBarNotification
import android.os.Handler
import android.os.Looper

/**
 * In-process notification state owned by FLUID UI's listener pipeline.
 *
 * Android remains the system delivery authority; this store is FLUID UI's
 * independent live model for rendering and handling notification interactions.
 * It never posts replacement notifications or cancels originals by itself.
 */
data class FluidNotification(
    val key: String,
    val packageName: String,
    val postTime: Long,
    val ongoing: Boolean,
    val appName: String,
    val icon: android.graphics.drawable.Drawable?,
    val title: String,
    val text: String,
    val contentIntent: PendingIntent?,
    val actions: List<FluidNotificationAction>,
    val source: StatusBarNotification,
)

data class FluidNotificationAction(
    val title: String,
    val intent: PendingIntent,
)

object NotificationPipeline {
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val items = LinkedHashMap<String, FluidNotification>()
    @Volatile var observer: (() -> Unit)? = null

    fun upsert(item: FluidNotification) {
        synchronized(lock) {
            items[item.key] = item
        }
        notifyChanged()
    }

    fun remove(key: String) {
        val changed = synchronized(lock) { items.remove(key) != null }
        if (changed) notifyChanged()
    }

    fun snapshot(): List<FluidNotification> = synchronized(lock) {
        items.values.sortedByDescending { it.postTime }
    }

    fun find(key: String): FluidNotification? = synchronized(lock) { items[key] }

    /** Dispatch the original app's content PendingIntent; no notification is re-posted. */
    fun open(key: String): Boolean = send(find(key)?.contentIntent)

    /** Dispatch an action PendingIntent supplied by the originating application. */
    fun invokeAction(key: String, actionIndex: Int): Boolean {
        val action = find(key)?.actions?.getOrNull(actionIndex) ?: return false
        return send(action.intent)
    }

    private fun send(intent: PendingIntent?): Boolean {
        if (intent == null) return false
        return try {
            intent.send()
            true
        } catch (_: PendingIntent.CanceledException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun notifyChanged() {
        main.post { observer?.invoke() }
    }
}
