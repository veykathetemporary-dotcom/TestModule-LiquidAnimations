package dev.fluidui.root

import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The only place the app runs anything as root. Every command is a fixed constant:
 * no text from notifications, settings or other apps can ever reach the shell.
 */
object RootShell {

    data class Result(val ok: Boolean, val output: String)

    data class Status(val granted: Boolean, val manager: String, val detail: String)

    fun status(): Status {
        val id = exec("su", "-c", "id -u")
        val granted = id.ok && id.output.lines().last().trim() == "0"
        val version = exec("su", "-v").output
        val manager = when {
            version.contains("KernelSU", ignoreCase = true) -> "KernelSU or a fork of it"
            version.contains("MAGISK", ignoreCase = true) -> "Magisk"
            version.contains("APatch", ignoreCase = true) -> "APatch"
            else -> "Not recognised"
        }
        val detail = if (granted) "su reports: $version" else id.output
        return Status(granted, manager, detail)
    }

    /** Grant overlay access through the root manager; no notification data reaches the shell. */
    fun allowNotificationOverlay(): Result =
        exec("su", "-c", "appops set dev.fluidui SYSTEM_ALERT_WINDOW allow")

    /** System UI is restarted by Android on its own; this does not reboot the phone. */
    fun restartSystemUi(): Result = exec("su", "-c", "killall com.android.systemui")

    private fun exec(vararg command: String): Result = try {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        // Generous timeout: the root manager may be waiting for you to tap Allow.
        if (process.waitFor(30, TimeUnit.SECONDS)) {
            Result(process.exitValue() == 0, process.inputStream.bufferedReader().readText().trim())
        } else {
            process.destroyForcibly()
            Result(false, "Timed out waiting for root")
        }
    } catch (e: IOException) {
        Result(false, "No su command found: this app does not see root")
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        Result(false, "Interrupted")
    }
}
