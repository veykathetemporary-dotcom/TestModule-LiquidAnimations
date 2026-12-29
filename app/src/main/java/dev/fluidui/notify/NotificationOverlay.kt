package dev.fluidui.notify

import android.app.PendingIntent
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import dev.fluidui.engine.LiquidView
import java.util.ArrayDeque

/**
 * Owns FLUID UI's heads-up surface. The source notification is cancelled only
 * after WindowManager successfully attaches this replacement surface.
 */
object NotificationOverlay {
    private data class Entry(
        val context: Context,
        val key: String,
        val content: dev.fluidui.engine.NotificationContent,
        val intent: PendingIntent?,
        val onAttached: () -> Unit,
    )

    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Entry>()
    private val queuedKeys = HashSet<String>()
    private var current: Pair<WindowManager, LiquidView>? = null
    private var timeout: Runnable? = null

    fun enqueue(
        context: Context,
        key: String,
        content: dev.fluidui.engine.NotificationContent,
        intent: PendingIntent?,
        onAttached: () -> Unit,
    ) {
        main.post {
            if (!Settings.canDrawOverlays(context)) return@post
            if (current?.second?.tag == key || !queuedKeys.add(key)) return@post
            queue.addLast(Entry(context.applicationContext, key, content, intent, onAttached))
            showNext()
        }
    }

    private fun showNext() {
        if (current != null) return
        while (queue.isNotEmpty()) {
            val item = queue.removeFirst()
            queuedKeys.remove(item.key)
            if (!Settings.canDrawOverlays(item.context)) continue
            val wm = item.context.getSystemService(WindowManager::class.java)
            val view = LiquidView(item.context).apply {
                tag = item.key
                content = item.content
                setOnClickListener {
                    try {
                        item.intent?.send()
                    } catch (_: PendingIntent.CanceledException) {
                    }
                    dismissCurrent()
                }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = (24 * item.context.resources.displayMetrics.density).toInt()
            }
            try {
                wm.addView(view, params)
                current = wm to view
                item.onAttached()
                val done = Runnable { dismissCurrent() }
                timeout = done
                main.postDelayed(done, 5_500L)
                return
            } catch (_: RuntimeException) {
                // Leave the original notification in Android's shade if the overlay fails.
                Toast.makeText(
                    item.context,
                    "FLUID UI couldn't show this notification; Android kept the original.",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    private fun dismissCurrent() {
        timeout?.let(main::removeCallbacks)
        timeout = null
        val shown = current
        current = null
        if (shown != null) {
            try {
                shown.first.removeView(shown.second)
            } catch (_: RuntimeException) {
            }
        }
        showNext()
    }
}
