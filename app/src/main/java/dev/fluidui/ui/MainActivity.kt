package dev.fluidui.ui

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.View
import android.view.MotionEvent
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
    private var pendingReplyTest = false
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
            Tab.NOW_BAR -> comingSoon(list, "Now Bar", "Needs your System UI report first (see the Phone tab).")
            Tab.WIDGETS -> comingSoon(list, "Widgets", "Planned after Edge Glow and the Now Bar.")
            Tab.EDGE_GLOW -> comingSoon(list, "Edge Glow", "Planned after the live notification animation.")
            Tab.ICONS -> comingSoon(list, "Icon Presets", "The 8 glass presets need a One UI Home hook.")
        }

        page.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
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
            showHitbox = true
            background = GradientDrawable().apply { setColor(0x40000000) }
        }
        preview = view
        var dragX = 0f
        var dragY = 0f
        var startOffset = 0f
        var startTop = 0f
        view.setOnTouchListener { _, event ->
            val density = resources.displayMetrics.density
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragX = event.rawX
                    dragY = event.rawY
                    startOffset = prefs.liquid.offsetXDp
                    startTop = prefs.liquid.topDp
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val updated = prefs.liquid.copy(
                        offsetXDp = (startOffset + (event.rawX - dragX) / density).coerceIn(-80f, 80f),
                        topDp = (startTop + (event.rawY - dragY) / density).coerceIn(0f, 110f),
                    )
                    prefs.liquid = updated
                    view.settings = updated
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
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

        list.add(card("Notification takeover") {
            add(hint("FLUID UI shows its own heads-up card and removes the matching Android notification only after the replacement is attached. If the overlay fails, Android keeps the original."), 6)
            add(pill(if (Settings.canDrawOverlays(this@MainActivity)) "Overlay access ready" else "Enable takeover with root") {
                Thread {
                    val result = RootShell.allowNotificationOverlay()
                    runOnUiThread {
                        val ready = Settings.canDrawOverlays(this@MainActivity)
                        val message = when {
                            ready -> "Overlay access granted. FLUID UI can present incoming notifications."
                            !result.ok -> "Root permission failed: " + result.output
                            else -> "Android did not enable overlay access. Open Settings and allow FLUID UI under Display over other apps."
                        }
                        Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                        show()
                    }
                }.start()
            }, 10)
            add(hint("This takes over heads-up pop-ups. Ongoing notifications and grouped summaries stay in the Android notification shade; the shade itself is not replaced."), 4)
        }, 12)

        list.add(card("Reply test") {
            add(hint("Send a sample notification now, with an inline Reply action. You do not need to wait for another app to notify you."), 6)
            add(pill("Send test notification with Reply") { createReplyTestNotification() }, 10)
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

    private fun createReplyTestNotification() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingReplyTest = true
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 4102)
            return
        }
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel("fluid_reply_test", "FLUID UI reply test", NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val openIntent = PendingIntent.getActivity(
            this, 4102, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val replyIntent = PendingIntent.getBroadcast(
            this, 4103, Intent(this, dev.fluidui.notify.TestReplyReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val reply = RemoteInput.Builder(dev.fluidui.notify.TestReplyReceiver.KEY)
            .setLabel("Write a test reply")
            .build()
        val action = Notification.Action.Builder(null, "Reply", replyIntent)
            .addRemoteInput(reply)
            .build()
        val notification = Notification.Builder(this, "fluid_reply_test")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("FLUID UI reply test")
            .setContentText("Tap Reply to test the inline reply action.")
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .addAction(action)
            .build()
        manager.notify(4102, notification)
        Toast.makeText(this, "Test notification sent.", Toast.LENGTH_SHORT).show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 4102 && pendingReplyTest) {
            pendingReplyTest = false
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                createReplyTestNotification()
            } else {
                Toast.makeText(this, "Notification permission is needed for the reply test.", Toast.LENGTH_LONG).show()
            }
        }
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
