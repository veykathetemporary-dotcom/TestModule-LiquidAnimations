package dev.fluidui.hook

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.View
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method
import java.util.WeakHashMap

/**
 * Decorates the existing view-based notification row background. It does not
 * replace content, RemoteViews, click listeners, notification actions or intents.
 * Compose heads-up surfaces are intentionally not hooked by this adapter.
 */
object SystemUiLiquidNotifications {
    private const val AUTHORITY = "content://dev.fluidui.probe"
    private const val ROW = "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow"
    private val originals = WeakHashMap<View, Drawable>()
    private val applied = WeakHashMap<View, Drawable>()
    @Volatile private var enabled = false
    @Volatile private var accent = 0xFF8FB8FF.toInt()
    @Volatile private var radiusDp = 28f
    @Volatile private var opacity = 0.92f

    fun install(app: Application, loader: ClassLoader) {
        try {
            XposedBridge.log("FLUID UI: probing notification adapter for ${Build.MANUFACTURER} Android SDK ${Build.VERSION.SDK_INT}")
            if (Build.VERSION.SDK_INT < 33) return
            val start = app.contentResolver.call(android.net.Uri.parse(AUTHORITY), "module_start", null, null)
            val config = app.contentResolver.call(android.net.Uri.parse(AUTHORITY), "config", null, null)
            enabled = start?.getBoolean("enabled", false) == true &&
                config?.getBoolean("enabled", false) == true
            if (!enabled) {
                XposedBridge.log("FLUID UI: notification styling disabled or restart-loop guard active")
                return
            }
            accent = config?.getInt("accent", accent) ?: accent
            radiusDp = config?.getFloat("cornerDp", radiusDp)?.coerceIn(0f, 48f) ?: radiusDp
            opacity = config?.getFloat("opacity", opacity)?.coerceIn(0.55f, 1f) ?: opacity

            val rowClass = Class.forName(ROW, false, loader)
            val hooked = hookNotificationHierarchy(rowClass)
            XposedBridge.log(
                "FLUID UI: installed $hooked notification-row hooks across the SystemUI class hierarchy"
            )
            if (hooked == 0) {
                XposedBridge.log("FLUID UI: target row was found, but no supported lifecycle methods were found")
            }
        } catch (t: Throwable) {
            XposedBridge.log("FLUID UI: notification adapter unavailable: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /**
     * Samsung/AOSP builds move lifecycle overrides between notification-row
     * superclasses. Inspect the complete SystemUI-owned hierarchy, but stop
     * before android.view classes so we never hook every View in SystemUI.
     */
    private fun hookNotificationHierarchy(rowClass: Class<*>): Int {
        val seen = HashSet<String>()
        var hooked = 0
        var type: Class<*>? = rowClass

        while (type != null && type.name.startsWith("com.android.systemui.")) {
            for (method in type.declaredMethods) {
                if (method.isSynthetic || method.name !in HOOK_METHODS) continue
                val signature = method.toGenericString()
                if (!seen.add(signature)) continue
                if (hook(method)) hooked++
            }
            type = type.superclass
        }
        return hooked
    }

    private fun hook(method: Method): Boolean = try {
        XposedBridge.hookMethod(method, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (!enabled) return
                val row = param.thisObject as? View ?: return
                try {
                    decorate(row)
                } catch (t: Throwable) {
                    XposedBridge.log("FLUID UI: row decoration skipped: ${t.javaClass.simpleName}")
                }
            }
        })
        XposedBridge.log("FLUID UI: hooked ${method.declaringClass.simpleName}.${method.name}")
        true
    } catch (t: Throwable) {
        XposedBridge.log("FLUID UI: could not hook ${method.declaringClass.simpleName}.${method.name}: ${t.javaClass.simpleName}")
        false
    }

    private fun decorate(row: View) {
        val density = row.resources.displayMetrics.density
        val base = synchronized(originals) {
            val current = row.background
            // Avoid rebuilding the same layer on repeated lifecycle callbacks.
            if (current != null && current === applied[row]) return
            // If System UI replaced its own background since our last pass, retain
            // that new drawable as the base instead of restoring a stale one.
            if (current != null) originals[row] = current
            originals[row] ?: ColorDrawable(Color.TRANSPARENT).also { originals[row] = it }
        }
        val fillAlpha = (opacity * 58f).toInt().coerceIn(24, 72)
        val glass = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * density
            setColor(Color.argb(fillAlpha, Color.red(accent), Color.green(accent), Color.blue(accent)))
            setStroke(
                (0.8f * density).coerceAtLeast(1f).toInt(),
                Color.argb(105, Color.red(accent), Color.green(accent), Color.blue(accent)),
            )
        }
        val layer = LayerDrawable(arrayOf(base, glass))
        synchronized(originals) { applied[row] = layer }
        row.background = layer
    }

    private val HOOK_METHODS = setOf(
        "onFinishInflate",
        "onAttachedToWindow",
        "updateBackgroundColors",
    )
}
