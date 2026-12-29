package dev.fluidui.hook

/** Conservative restart-loop detector; it cannot prove that a restart was a crash. */
data class RestartLoopState(val starts: Int, val lastStartMs: Long, val disabled: Boolean)

object RestartLoopGuard {
    fun next(previous: RestartLoopState, nowMs: Long, windowMs: Long = 120_000L): RestartLoopState {
        val starts = if (nowMs >= previous.lastStartMs &&
            nowMs - previous.lastStartMs <= windowMs) previous.starts + 1 else 1
        return RestartLoopState(starts, nowMs, previous.disabled || starts >= 3)
    }
}
