package dev.fluidui.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.View
import android.view.WindowInsets
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import dev.fluidui.engine.LiquidSettings
import dev.fluidui.engine.LiquidView
import dev.fluidui.hook.ModuleStatus
import dev.fluidui.notify.FluidListener
import dev.fluidui.notify.LatestNotification
import dev.fluidui.probe.ProbeProvider
import dev.fluidui.root.RootShell
import dev.fluidui.settings.Prefs
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private enum class Tab(val title: String) {
        NOTIFICATIONS("Notifications"),
        NOW_BAR("Now Bar"),
        WIDGETS("Widgets"),
        EDGE_GLOW("Edge Glow"),
        ICONS("Icon Presets"),
        COLORS("Colors"),
        PHONE("Phone"),
    }

    private lateinit var prefs: Prefs
    private lateinit var root: LinearLayout
    private lateinit var tabStrip: LinearLayout
    private lateinit var page: LinearLayout
    private var tab = Tab.NOTIFICATIONS
    private var preview: LiquidView? = null
    private var previewNote: android.widget.TextView? = null
    private var rootText = "Not checked yet. Checking may make your root manager ask for permission."

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        savedInstanceState?.getString("tab")?.let { tab = Tab.valueOf(it) }

        root = column()
        root.add(label("FLUID UI", 26f, bold = true).apply { setPadding(px(20), px(12), px(20), 0) })
        tabStrip = LinearLayout(this).apply { setPadding(px(12), px(10), px(12), px(10)) }
        root.add(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabStrip)
        })
        page = column()
        root.addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
        root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(root)
        readExtras(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readExtras(intent)
        show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("tab", tab.name)
    }

    override fun onResume() {
        super.onResume()
        LatestNotification.observer = { showLatest() }
        if (hasNotificationAccess()) {
            NotificationListenerService.requestRebind(ComponentName(this, FluidListener::class.java))
        }
        show()
    }

    override fun onPause() {
        LatestNotification.observer = null
        super.onPause()
    }

    /** Used by the automated screenshot test to open a tab or freeze the preview. */
    private fun readExtras(intent: Intent) {
        intent.getStringExtra("tab")?.let { name -> Tab.entries.find { it.name == name }?.let { tab = it } }
    }

    private fun show() {
        val tint = prefs.tint()
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(blend(tint, 0.22f), 0xFF0B0F17.toInt(), blend(tint, 0.10f)),
        )

        tabStrip.removeAllViews()
        for (item in Tab.entries) {
            val view = pill(item.title, item == tab) {
                tab = item
                show()
            }
            tabStrip.addView(view, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = px(8) })
            // Keep the selected tab on screen.
            if (item == tab) view.post { view.requestRectangleOnScreen(Rect(0, 0, view.width, view.height), true) }
        }

        preview = null
        previewNote = null
        page.removeAllViews()
        val list = column().apply { setPadding(px(16), px(4), px(16), px(24)) }

        when (tab) {
            Tab.NOTIFICATIONS -> notifications(list)
            Tab.COLORS -> colors(list)
            Tab.PHONE -> phone(list)
            Tab.NOW_BAR -> nowBar(list)
            Tab.WIDGETS -> comingSoon(list, "Widgets", "Planned after Edge Glow and the Now Bar.")
            Tab.EDGE_GLOW -> comingSoon(list, "Edge Glow", "Planned after the live notification animation.")
            Tab.ICONS -> comingSoon(list, "Icon Presets", "The 8 glass presets need a One UI Home hook.")
        }

        page.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
    }


    private fun nowBar(list: LinearLayout) {
        list.add(card("Liquid System Now Bar") {
            add(hint("A real System UI overlay for ongoing activities. It uses the liquid surface and keeps the originating notification intents intact."), 6)
            add(hint("First implementation: it currently coexists with Samsung's native Now Bar. The device probe is being expanded so the exact native view can be replaced without hiding unrelated System UI components."), 8)
            if (!ModuleStatus.isActive()) {
                add(hint("LSPosed is not active for FLUID UI yet. Enable the module for both FLUID UI and System UI before expecting the overlay."), 8)
            }
            if (!hasNotificationAccess()) {
                add(pill("Grant notification access") {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }, 8)
            }
            add(label(if (prefs.nowBarEnabled) "Enabled · restart System UI to apply" else "Disabled", 14f,
                if (prefs.nowBarEnabled) 0xFF8CE6A8.toInt() else 0xFFFFC978.toInt()), 8)
            add(pill(if (prefs.nowBarEnabled) "Disable Now Bar" else "Enable Now Bar") {
                prefs.nowBarEnabled = !prefs.nowBarEnabled
                show()
            }, 10)
            add(hint("Supported activity sources are active notifications, including media and timer notifications. Charging state is shown while the phone is plugged in."), 8)
            add(pill("Restart System UI") { confirmRestart() }, 10)
        })
        list.add(card("Liquid surface") {
            add(setting("Width", 0.55f, 1f, 0.01f, { it.widthFraction }, ::percent) { s, v ->
                s.copy(widthFraction = v)
            }, 10)
            add(setting("Height", 84f, 170f, 2f, { it.heightDp }, ::dps) { s, v ->
                s.copy(heightDp = v)
            }, 10)
            add(setting("Distance from top", 0f, 110f, 2f, { it.topDp }, ::dps) { s, v ->
                s.copy(topDp = v)
            }, 10)
            add(setting("Corner radius", 0f, 48f, 2f, { it.cornerDp }, ::dps) { s, v ->
                s.copy(cornerDp = v)
            }, 10)
            add(setting("Opacity", 0.55f, 1f, 0.01f, { it.opacity }, ::percent) { s, v ->
                s.copy(opacity = v)
            }, 10)
            add(pill("Reset surface") {
                prefs.liquid = LiquidSettings()
                show()
            }, 12)
        }, 12)
    }

    private fun comingSoon(list: LinearLayout, title: String, why: String) {
        list.add(card(title) {
            add(hint("Not built yet. There are no controls here because they would do nothing."), 6)
            add(hint(why), 6)
        })
    }

    private fun notifications(list: LinearLayout) {
        // Pinned above the controls, full width: same pixels as the top of the real screen.
        val view = LiquidView(this).apply {
            settings = prefs.liquid
            tint = prefs.tint()
            background = GradientDrawable().apply { setColor(0x40000000) }
        }
        preview = view
        page.add(view)
        previewNote = hint("").apply { setPadding(px(20), px(6), px(20), px(6)) }.also { page.add(it) }
        showLatest()

        val frozen = intent.getIntExtra("previewMs", -1)
        if (frozen >= 0) view.scrubMs = frozen.toFloat()

        if (!hasNotificationAccess()) {
            list.add(card("Allow notification access") {
                add(hint("The preview only ever shows your real notifications. Nothing is saved or sent."), 6)
                add(pill("Open notification access") {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }, 12)
                add(hint("Greyed out? Open app info, tap the ⋮ menu, then Allow restricted settings."), 12)
                add(pill("Open app info") {
                    startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
                    )
                }, 8)
            }, 0)
        }

        list.add(card("System-wide notification styling") {
            add(hint(when {
                prefs.systemUiGuardDisabled -> "Paused by the safety guard after repeated rapid System UI starts. Tap below to reset and re-enable."
                prefs.systemUiEnabled -> "Enabled. The LSPosed hook will style supported System UI notification rows after System UI restarts."
                else -> "Disabled by default. Turn this on to style real Android notification cards outside FLUID UI."
            }), 6)
            add(pill(if (prefs.systemUiEnabled && !prefs.systemUiGuardDisabled) {
                "Disable system styling"
            } else {
                "Enable / reset system styling"
            }) {
                prefs.systemUiEnabled = !(prefs.systemUiEnabled && !prefs.systemUiGuardDisabled)
                show()
            }, 10)
            add(hint("After changing this switch, open Phone and restart System UI. Existing notification actions and content remain Android-owned."), 8)
            add(hint("This first adapter targets view-based notification rows. Samsung Compose-based heads-up layouts may remain unchanged."), 8)
        }, 12)

        list.add(card("Liquid") {
            add(pill("Replay") { view.replay() }, 10)
            add(slider("Step through", 0f, 100f, 1f, 100f, { "${it.roundToInt()}%" }) {
                view.scrubMs = view.durationMs * it / 100f
            }, 12)
            add(setting("Droplets", 2f, 5f, 1f, { it.droplets.toFloat() }, { "${it.roundToInt()}" }) { s, v ->
                s.copy(droplets = v.roundToInt())
            }, 12)
            add(setting("Gravity", 0.4f, 2.5f, 0.1f, { it.gravity }, ::times) { s, v -> s.copy(gravity = v) }, 12)
            add(setting("Falling speed", 0.6f, 1.8f, 0.1f, { it.fallSpeed }, ::times) { s, v ->
                s.copy(fallSpeed = v)
            }, 12)
            add(setting("Droplet movement", 0f, 1f, 0.05f, { it.movement }, ::percent) { s, v ->
                s.copy(movement = v)
            }, 12)
            add(setting("Settling", 0f, 1f, 0.05f, { it.settling }, ::percent) { s, v -> s.copy(settling = v) }, 12)
        }, 12)

        list.add(card("Hitbox") {
            add(setting("Width", 0.55f, 1f, 0.01f, { it.widthFraction }, ::percent) { s, v ->
                s.copy(widthFraction = v)
            }, 10)
            add(setting("Height", 84f, 170f, 2f, { it.heightDp }, ::dps) { s, v -> s.copy(heightDp = v) }, 12)
            add(setting("Left / right", -80f, 80f, 2f, { it.offsetXDp }, ::dps) { s, v ->
                s.copy(offsetXDp = v)
            }, 12)
            add(setting("Distance from top edge", 0f, 110f, 2f, { it.topDp }, ::dps) { s, v ->
                s.copy(topDp = v)
            }, 12)
            add(setting("Corner radius", 0f, 48f, 2f, { it.cornerDp }, ::dps) { s, v -> s.copy(cornerDp = v) }, 12)
            add(setting("Opacity", 0.55f, 1f, 0.01f, { it.opacity }, ::percent) { s, v -> s.copy(opacity = v) }, 12)
            add(hint("Left / right only moves the box when it is narrower than the screen."), 8)
            add(pill("Reset to defaults") {
                prefs.liquid = LiquidSettings()
                show()
            }, 12)
        }, 12)

    }

    private fun setting(
        title: String,
        min: Float,
        max: Float,
        step: Float,
        read: (LiquidSettings) -> Float,
        format: (Float) -> String,
        write: (LiquidSettings, Float) -> LiquidSettings,
    ): View = slider(title, min, max, step, read(prefs.liquid), format) { value ->
        prefs.liquid = write(prefs.liquid, value)
        preview?.settings = prefs.liquid
        preview?.replay()
    }

    private fun times(v: Float) = "%.1f×".format(v)
    private fun percent(v: Float) = "${(v * 100).roundToInt()}%"
    private fun dps(v: Float) = "${v.roundToInt()} dp"

    private fun showLatest() {
        val view = preview ?: return
        view.content = LatestNotification.content
        previewNote?.text = when {
            LatestNotification.content != null -> "Top of your screen · showing your newest notification"
            hasNotificationAccess() -> "Waiting for a real notification"
            else -> "Notification access is off"
        }
    }

    private fun colors(list: LinearLayout) {
        lateinit var swatch: View
        fun refresh() {
            swatch.background = GradientDrawable().apply {
                cornerRadius = px(16).toFloat()
                setColor(prefs.tint())
            }
        }

        list.add(card("Colour mode") {
            add(pill("Match my wallpaper", prefs.matchWallpaper) {
                prefs.matchWallpaper = true
                show()
            }, 10)
            add(pill("Custom colour", !prefs.matchWallpaper) {
                prefs.matchWallpaper = false
                show()
            }, 8)
            swatch = View(context)
            addView(swatch, LinearLayout.LayoutParams(-1, px(56)).apply { topMargin = px(12) })
        })
        refresh()

        if (!prefs.matchWallpaper) {
            list.add(card("Custom colour") {
                add(slider("Hue", 0f, 360f, 1f, prefs.hue, { "${it.roundToInt()}°" }) {
                    prefs.hue = it
                    refresh()
                }, 10)
                add(slider("Intensity", 0f, 1f, 0.01f, prefs.intensity, ::percent) {
                    prefs.intensity = it
                    refresh()
                }, 12)
            }, 12)
        }
    }

    private fun phone(list: LinearLayout) {
        list.add(card("This phone") {
            add(hint("${Build.MANUFACTURER} ${Build.MODEL}"), 6)
            add(hint("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"), 2)
            add(hint("Firmware ${Build.DISPLAY}"), 2)
        })

        list.add(card("LSPosed module") {
            if (ModuleStatus.isActive()) {
                add(label("Active", 14f, 0xFF8CE6A8.toInt()), 6)
            } else {
                add(label("Not active", 14f, 0xFFFFC978.toInt()), 6)
                add(hint("In LSPosed, turn on FLUID UI and tick System UI and FLUID UI. Then reopen this app."), 6)
            }
        }, 12)

        list.add(card("Root") {
            val result = hint(rootText)
            add(result, 6)
            add(pill("Check root") {
                result.text = "Checking…"
                Thread {
                    val s = RootShell.status()
                    runOnUiThread {
                        rootText = if (s.granted) {
                            "Root granted\nType: ${s.manager}\n${s.detail}"
                        } else {
                            "No root for this app. Allow FLUID UI in your root manager.\n${s.detail}"
                        }
                        result.text = rootText
                    }
                }.start()
            }, 12)
            add(pill("Restart System UI") { confirmRestart() }, 8)
            add(hint("With temporary root, use this instead of rebooting. A reboot removes root."), 8)
        }, 12)

        val file = ProbeProvider.file(this)
        list.add(card("System UI report") {
            if (file.exists()) {
                val report = file.readText()
                add(hint(report.lineSequence().take(8).joinToString("\n")), 6)
                add(pill("Copy full report") {
                    getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("FLUID UI report", report))
                    Toast.makeText(context, "Copied. Paste it into the chat.", Toast.LENGTH_SHORT).show()
                }, 12)
            } else {
                add(hint("No report yet. Turn on the module, restart System UI, wait 15 seconds, reopen this tab."), 6)
            }
        }, 12)
    }

    private fun confirmRestart() {
        AlertDialog.Builder(this)
            .setTitle("Restart System UI?")
            .setMessage("The status bar disappears for a few seconds. The phone does not reboot.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Restart") { _, _ ->
                Thread {
                    val r = RootShell.restartSystemUi()
                    if (!r.ok) runOnUiThread { Toast.makeText(this, r.output, Toast.LENGTH_LONG).show() }
                }.start()
            }
            .show()
    }

    private fun hasNotificationAccess() = getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(ComponentName(this, FluidListener::class.java))

    /** Mixes a colour into the dark background. */
    private fun blend(color: Int, amount: Float): Int {
        fun mix(shift: Int, base: Int) = (base + (((color shr shift) and 0xFF) - base) * amount).roundToInt()
        return (0xFF shl 24) or (mix(16, 0x0B) shl 16) or (mix(8, 0x0F) shl 8) or mix(0, 0x17)
    }
}
