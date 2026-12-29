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

/** Private control bridge: only the System UI UID may call these methods. */
class ProbeProvider : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        val callers = ctx.packageManager.getPackagesForUid(Binder.getCallingUid()).orEmpty()
        if ("com.android.systemui" !in callers) throw SecurityException("Only System UI may call this provider")

        val store = ctx.getSharedPreferences("fluid", Context.MODE_PRIVATE)
        return when (method) {
            "report" -> {
                val report = extras?.getString("report") ?: return null
                file(ctx).writeText(report.take(120_000))
                Bundle.EMPTY
            }
            "config" -> Bundle().apply {
                putBoolean("enabled", store.getBoolean("systemUiEnabled", false) &&
                    !store.getBoolean("restartGuardDisabled", false))
                putInt("accent", dev.fluidui.settings.Prefs(ctx).tint())
                putFloat("cornerDp", store.getFloat("corner", 28f).coerceIn(0f, 48f))
                putFloat("opacity", store.getFloat("opacity", 0.92f).coerceIn(0.55f, 1f))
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
