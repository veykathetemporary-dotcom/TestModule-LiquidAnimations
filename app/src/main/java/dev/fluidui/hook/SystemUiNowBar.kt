package dev.fluidui.hook

import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.animation.ValueAnimator
import dev.fluidui.engine.LiquidSettings
import dev.fluidui.engine.LiquidView
import dev.fluidui.engine.NotificationContent
import de.robv.android.xposed.XposedBridge
import java.util.concurrent.atomic.AtomicBoolean

/**
 * SystemUI-hosted Now Bar surface. Activity data comes from FLUID UI's
 * notification listener; the original app PendingIntent remains the action owner.
 */
object SystemUiNowBar {
    private const val AUTHORITY = "content://dev.fluidui.probe"
    private const val WINDOW_TYPE_STATUS_BAR_SUB_PANEL = 2017
    private val main = Handler(Looper.getMainLooper())
    private val polling = AtomicBoolean(false)
    @Volatile private var enabled = false
    private var app: Application? = null
    private var surface: LiquidView? = null
    private var windowManager: WindowManager? = null
    private var expanded = false
    private var currentKey: String? = null
    @Volatile private var charging = false
    @Volatile private var batteryLevel = -1
    private var heightDp = 100f
    private var collapsedHeightDp = 100f
    private var expandedHeightDp = 218f
    @Volatile private var lastIntent: PendingIntent? = null
    private var animator: ValueAnimator? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val status = intent.getIntExtra("status", -1)
            val plugged = intent.getIntExtra("plugged", 0)
            val level = intent.getIntExtra("level", -1)
            val scale = intent.getIntExtra("scale", 100).coerceAtLeast(1)
            charging = plugged != 0 && status != 5
            batteryLevel = if (level >= 0) (level * 100 / scale) else -1
        }
    }

    fun install(application: Application) {
        try {
            val config = application.contentResolver.call(android.net.Uri.parse(AUTHORITY), "config", null, null)
            enabled = config?.getBoolean("nowBarEnabled", false) == true
            if (!enabled) {
                XposedBridge.log("FLUID UI: Now Bar disabled")
                return
            }
            app = application
            collapsedHeightDp = config?.getFloat("height", 100f)?.coerceIn(84f, 170f) ?: 100f
            heightDp = collapsedHeightDp
            expandedHeightDp = (collapsedHeightDp + 118f).coerceAtMost(290f)
            windowManager = application.getSystemService(WindowManager::class.java)
            application.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), Context.RECEIVER_EXPORTED)
            main.post { attach(application, config) }
            XposedBridge.log("FLUID UI: Now Bar overlay enabled")
        } catch (t: Throwable) {
            XposedBridge.log("FLUID UI: Now Bar install failed: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun attach(application: Application, config: Bundle?) {
        if (!enabled || surface != null) return
        try {
            val topOffsetDp = config?.getFloat("top", 44f)?.coerceIn(0f, 110f) ?: 44f
            val settings = LiquidSettings(
                widthFraction = config?.getFloat("width", 0.92f) ?: 0.92f,
                heightDp = collapsedHeightDp,
                topDp = 0f,
                cornerDp = config?.getFloat("cornerDp", 28f) ?: 28f,
                opacity = config?.getFloat("opacity", 0.92f) ?: 0.92f,
            ).sanitized()
            val view = LiquidView(application).apply {
                this.settings = settings
                tint = config?.getInt("accent", 0xFF8FB8FF.toInt()) ?: 0xFF8FB8FF.toInt()
                isClickable = true
                setOnClickListener { toggleExpanded() }
                setOnLongClickListener {
                    try { lastIntent?.send() } catch (_: Throwable) { }
                    true
                }
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WINDOW_TYPE_STATUS_BAR_SUB_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = (topOffsetDp * application.resources.displayMetrics.density).toInt()
                title = "FLUID UI Now Bar"
            }
            windowManager?.addView(view, params)
            surface = view
            schedulePoll()
        } catch (t: Throwable) {
            XposedBridge.log("FLUID UI: Now Bar attach failed: ${t.javaClass.simpleName}: ${t.message}")
            enabled = false
        }
    }

    private fun toggleExpanded() {
        val view = surface ?: return
        expanded = !expanded
        val from = heightDp
        val target = if (expanded) expandedHeightDp else collapsedHeightDp
        animator?.cancel()
        animator = ValueAnimator.ofFloat(from, target).apply {
            duration = 360L
            interpolator = OvershootInterpolator(0.65f)
            addUpdateListener {
                heightDp = it.animatedValue as Float
                view.settings = view.settings.copy(heightDp = heightDp)
            }
            start()
        }
    }

    private fun schedulePoll() {
        if (!enabled || !polling.compareAndSet(false, true)) return
        Thread({
            try {
                while (enabled) {
                    refresh()
                    Thread.sleep(1_200L)
                }
            } catch (t: Throwable) {
                XposedBridge.log("FLUID UI: Now Bar poll stopped: ${t.javaClass.simpleName}")
            } finally {
                polling.set(false)
            }
        }, "FluidNowBarPoll").apply { isDaemon = true }.start()
    }

    private fun refresh() {
        val application = app ?: return
        if (!enabled) return
        try {
            val result = application.contentResolver.call(
                android.net.Uri.parse(AUTHORITY), "notification_snapshot", null, null,
            )
            val rows = result?.getParcelableArrayList<Bundle>("notifications").orEmpty()
            val selected = rows.maxWithOrNull(
                compareBy<Bundle> { if (it.getBoolean("media")) 3 else 0 }
                    .thenBy { if (it.getString("category") == "alarm" ||
                        it.getString("packageName").orEmpty().contains("clock", true)) 2 else 0 }
                    .thenBy { if (it.getBoolean("ongoing")) 1 else 0 }
                    .thenBy { it.getLong("postTime") },
            )
            val selectedKey = selected?.getString("key")
            val selectedIsPriority = selected?.getBoolean("media") == true ||
                selected?.getString("category") == "alarm" ||
                selected?.getString("packageName").orEmpty().contains("clock", true)
            val showCharging = charging && !selectedIsPriority
            val content = when {
                showCharging -> {
                    lastIntent = null
                    NotificationContent(
                        "System",
                        "Charging",
                        if (batteryLevel >= 0) "Battery at $batteryLevel%" else "Power connected",
                        application.getDrawable(android.R.drawable.ic_lock_idle_charging),
                    )
                }
                selected != null -> {
                    val packageName = selected.getString("packageName").orEmpty()
                    val icon = try { application.packageManager.getApplicationIcon(packageName) } catch (_: Throwable) { null }
                    lastIntent = selected.getParcelable("contentIntent", PendingIntent::class.java)
                    NotificationContent(
                        selected.getString("appName").orEmpty(),
                        selected.getString("title").orEmpty().ifBlank { selected.getString("category").orEmpty() },
                        selected.getString("text").orEmpty(),
                        icon,
                    )
                }
                else -> null
            }
            main.post {
                val view = surface ?: return@post
                if (selectedKey != currentKey || view.content?.title != content?.title ||
                    view.content?.text != content?.text) {
                    currentKey = selectedKey
                    view.content = content
                }
            }
        } catch (t: Throwable) {
            XposedBridge.log("FLUID UI: Now Bar refresh failed: ${t.javaClass.simpleName}")
        }
    }
}
