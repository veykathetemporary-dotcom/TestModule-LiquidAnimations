package dev.fluidui.hook

import android.app.Application
import android.app.Instrumentation
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import dalvik.system.DexFile
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Read-only survey of this phone's System UI. Samsung changes System UI between
 * One UI versions, so real hooks must be written against what is actually there.
 * The report holds class and method names only: no personal data.
 */
@Suppress("DEPRECATION")
object SystemUiProbe {
    private val started = AtomicBoolean(false)

    private val interesting = Regex(
        "HeadsUp|ExpandableNotificationRow|NotificationContentView|NotificationStackScrollLayout" +
            "|NotifPipeline|NowBar|OngoingActivity|EdgeLight|NotificationShadeWindow",
    )
    private val keyClasses = setOf(
        "ExpandableNotificationRow",
        "NotificationContentView",
        "HeadsUpManagerImpl",
        "HeadsUpManager",
        "HeadsUpAppearanceController",
    )

    fun install(lpparam: XC_LoadPackage.LoadPackageParam) {
        XposedHelpers.findAndHookMethod(
            Instrumentation::class.java,
            "callApplicationOnCreate",
            Application::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val app = param.args[0] as Application
                    if (!started.compareAndSet(false, true)) return
                    // Install the visual adapter promptly; keep the expensive dex survey delayed.
                    Thread {
                        SystemUiLiquidNotifications.install(app, lpparam.classLoader)
                        SystemUiNowBar.install(app)
                    }.start()
                    Handler(Looper.getMainLooper()).postDelayed({
                        Thread { send(app, lpparam.classLoader) }.start()
                    }, 8_000)
                }
            },
        )
    }

    private fun send(app: Application, loader: ClassLoader) {
        try {
            val extras = Bundle().apply { putString("report", report(app, loader)) }
            app.contentResolver.call(Uri.parse("content://dev.fluidui.probe"), "report", null, extras)
        } catch (t: Throwable) {
            XposedBridge.log("FLUID UI report failed: $t")
        }
    }

    private fun report(app: Application, loader: ClassLoader): String {
        val out = StringBuilder()
        out.appendLine("FLUID UI System UI report")
        out.appendLine("Model: ${Build.MODEL}")
        out.appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        out.appendLine("Firmware: ${Build.DISPLAY}")
        out.appendLine("One UI code: ${property("ro.build.version.oneui")}")
        out.appendLine("System UI: ${app.packageManager.getPackageInfo(app.packageName, 0).versionName}")

        val names = try {
            classNames(loader).filter { '$' !in it && interesting.containsMatchIn(it) }.distinct().sorted()
        } catch (t: Throwable) {
            out.appendLine("Class scan failed: $t")
            emptyList()
        }
        out.appendLine("Matching classes: ${names.size}")

        // Methods first: they matter most if the report has to be cut short.
        val methodTargets = names.filter { name ->
            name.substringAfterLast('.') in keyClasses ||
                Regex("NowBar|OngoingActivity|MediaData|MediaHost", RegexOption.IGNORE_CASE)
                    .containsMatchIn(name.substringAfterLast('.'))
        }
        for (name in methodTargets) {
            out.appendLine()
            out.appendLine("Methods of $name")
            try {
                Class.forName(name, false, loader).declaredMethods
                    .map { m -> "${m.name}(${m.parameterTypes.joinToString { it.simpleName }})" }
                    .sorted()
                    .take(250)
                    .forEach { out.appendLine("  $it") }
            } catch (t: Throwable) {
                out.appendLine("  unreadable: ${t.javaClass.simpleName}")
            }
        }

        out.appendLine()
        out.appendLine("Class list")
        names.take(800).forEach { out.appendLine(it) }
        return out.toString().take(120_000)
    }

    /** Every class in the dex files System UI has actually loaded. */
    private fun classNames(loader: ClassLoader): List<String> {
        val pathList = XposedHelpers.getObjectField(loader, "pathList")
        val elements = XposedHelpers.getObjectField(pathList, "dexElements") as Array<*>
        return elements.flatMap { element ->
            val dex = XposedHelpers.getObjectField(element, "dexFile") as DexFile?
            dex?.entries()?.toList().orEmpty()
        }
    }

    private fun property(name: String): String = try {
        val type = Class.forName("android.os.SystemProperties")
        type.getMethod("get", String::class.java).invoke(null, name) as String
    } catch (t: Throwable) {
        "unknown"
    }
}
