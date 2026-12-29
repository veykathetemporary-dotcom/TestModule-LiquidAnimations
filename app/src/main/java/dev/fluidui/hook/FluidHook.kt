package dev.fluidui.hook

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/** Returns true only when LSPosed has loaded the module into this app. */
object ModuleStatus {
    fun isActive(): Boolean = false
}

/** LSPosed entry point. This version only observes; it changes nothing in System UI. */
class FluidHook : IXposedHookLoadPackage {
    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            when {
                lpparam.packageName == "dev.fluidui" -> XposedHelpers.findAndHookMethod(
                    "dev.fluidui.hook.ModuleStatus",
                    lpparam.classLoader,
                    "isActive",
                    XC_MethodReplacement.returnConstant(true),
                )

                lpparam.packageName == "com.android.systemui" &&
                    lpparam.processName == "com.android.systemui" -> SystemUiProbe.install(lpparam)
            }
        } catch (t: Throwable) {
            // Never let a FLUID UI problem take down the process it lives in.
            XposedBridge.log("FLUID UI: $t")
        }
    }
}
