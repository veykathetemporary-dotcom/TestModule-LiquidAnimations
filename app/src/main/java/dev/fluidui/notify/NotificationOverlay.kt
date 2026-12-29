package dev.fluidui.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Toast
import dev.fluidui.engine.LiquidView
import java.util.ArrayDeque
import kotlin.math.abs

/**
 * Owns FLUID UI's heads-up surface. The source notification is cancelled only
 * after WindowManager successfully attaches this replacement surface.
 */
object NotificationOverlay {
    private data class Entry(
        val context: Context,
        val key: String,
        val packageName: String,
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
        packageName: String,
        content: dev.fluidui.engine.NotificationContent,
        intent: PendingIntent?,
        onAttached: () -> Unit,
    ) {
        main.post {
            if (!Settings.canDrawOverlays(context)) return@post
            if (current?.second?.tag == key || !queuedKeys.add(key)) return@post
            queue.addLast(Entry(context.applicationContext, key, packageName, content, intent, onAttached))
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
                isClickable = true
            }
            var downX = 0f
            var downY = 0f
            var touchSlop = ViewConfiguration.get(item.context).scaledTouchSlop.toFloat()
            view.setOnTouchListener { touched, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val dx = event.rawX - downX
                        val dy = event.rawY - downY
                        val moved = abs(dx) > maxOf(touchSlop, 56f * item.context.resources.displayMetrics.density) ||
                            abs(dy) > maxOf(touchSlop, 56f * item.context.resources.displayMetrics.density)
                        if (moved) {
                            dismissWithSwipe(view)
                        } else {
                            touched.performClick()
                            openNotification(item)
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> true
                    else -> true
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

    private fun openNotification(item: Entry) {
        var opened = false
        try {
            val pending = item.intent
            if (pending != null) {
                pending.send()
                opened = true
            }
        } catch (_: Exception) {
            // A stale or blocked PendingIntent should not prevent the app-launch fallback.
        }

        if (!opened) {
            try {
                val launch = item.context.packageManager.getLaunchIntentForPackage(item.packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    item.context.startActivity(launch)
                    opened = true
                }
            } catch (_: Exception) {
                // Keep the overlay alive long enough to show a useful failure message.
            }
        }

        if (!opened) {
            Toast.makeText(item.context, "FLUID UI couldn't open this notification.", Toast.LENGTH_SHORT).show()
        }
        dismissCurrent()
    }

    private fun dismissWithSwipe(view: LiquidView) {
        timeout?.let(main::removeCallbacks)
        timeout = null
        view.dismissWithDroplets { dismissCurrent() }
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
