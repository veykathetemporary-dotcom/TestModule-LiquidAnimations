package dev.fluidui.probe

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import java.io.File
import dev.fluidui.hook.RestartLoopGuard
import dev.fluidui.hook.RestartLoopState
import dev.fluidui.notify.NotificationPipeline

/** Private control bridge: only the System UI UID may call these methods. */
class ProbeProvider : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        val callers = ctx.packageManager.getPackagesForUid(Binder.getCallingUid()).orEmpty()
        if ("com.android.systemui" !in callers) throw SecurityException("Only System UI may call this provider")

        val store = ctx.getSharedPreferences("fluid", Context.MODE_PRIVATE)
        return when (method) {
            // Binder-backed read-only bridge: System UI can obtain FLUID UI's live
            // notification model from the app process. PendingIntents are forwarded
            // unchanged so actions still execute as the originating application.
            "notification_snapshot" -> {
                val rows = NotificationPipeline.snapshot().map { item ->
                    Bundle().apply {
                        putString("key", item.key)
                        putString("packageName", item.packageName)
                        putString("appName", item.appName)
                        putLong("postTime", item.postTime)
                        putBoolean("ongoing", item.ongoing)
                        putString("category", item.source.notification.category)
                        putBoolean("media", item.source.notification.category == android.app.Notification.CATEGORY_TRANSPORT ||
                            item.source.notification.extras.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION))
                        putString("title", item.title)
                        putString("text", item.text)
                        putParcelable("contentIntent", item.contentIntent)
                        val actionRows = ArrayList<Bundle>()
                        item.actions.forEach { action ->
                            actionRows.add(Bundle().apply {
                                putString("title", action.title)
                                putParcelable("intent", action.intent)
                            })
                        }
                        putParcelableArrayList("actions", actionRows)
                    }
                }
                Bundle().apply {
                    putParcelableArrayList("notifications", ArrayList(rows))
                    putLong("capturedAt", System.currentTimeMillis())
                }
            }
            "report" -> {
                val report = extras?.getString("report") ?: return null
                file(ctx).writeText(report.take(120_000))
                Bundle.EMPTY
            }
            "config" -> Bundle().apply {
                putBoolean("enabled", store.getBoolean("systemUiEnabled", false) &&
                    !store.getBoolean("restartGuardDisabled", false))
                putBoolean("nowBarEnabled", store.getBoolean("nowBarEnabled", false))
                putInt("accent", dev.fluidui.settings.Prefs(ctx).tint())
                putFloat("cornerDp", store.getFloat("corner", 28f).coerceIn(0f, 48f))
                putFloat("opacity", store.getFloat("opacity", 0.92f).coerceIn(0.55f, 1f))
                putFloat("width", store.getFloat("width", 0.92f).coerceIn(0.55f, 1f))
                putFloat("height", store.getFloat("height", 100f).coerceIn(84f, 170f))
                putFloat("top", store.getFloat("top", 44f).coerceIn(0f, 110f))
            }
            "module_start" -> {
                val enabled = store.getBoolean("systemUiEnabled", false)
                if (!enabled || store.getBoolean("restartGuardDisabled", false)) {
                    Bundle().apply { putBoolean("enabled", false) }
                } else {
                    val now = System.currentTimeMillis()
                    val previous = RestartLoopState(
                        starts = store.getInt("restartGuardStarts", 0),
                        lastStartMs = store.getLong("restartGuardLastStart", 0L),
                        disabled = store.getBoolean("restartGuardDisabled", false),
                    )
                    val next = RestartLoopGuard.next(previous, now)
                    store.edit()
                        .putLong("restartGuardLastStart", next.lastStartMs)
                        .putInt("restartGuardStarts", next.starts)
                        .putBoolean("restartGuardDisabled", next.disabled)
                        .commit()
                    Bundle().apply { putBoolean("enabled", !next.disabled) }
                }
            }
            else -> throw IllegalArgumentException("Unknown provider method")
        }
    }

    override fun onCreate() = true
    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        fun file(context: Context) = File(context.filesDir, "systemui-report.txt")
    }
}
