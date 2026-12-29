package dev.fluidui.engine

import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

// Pure Kotlin on purpose: no Android imports, so it is unit-testable and can run
// both inside the app preview and, later, inside System UI.

data class LiquidSettings(
    val droplets: Int = 5,
    val gravity: Float = 1f,
    val fallSpeed: Float = 1f,
    val movement: Float = 0.5f,
    val settling: Float = 0.5f,
    val widthFraction: Float = 0.92f,
    val heightDp: Float = 100f,
    val offsetXDp: Float = 0f,
    val topDp: Float = 44f,
    val cornerDp: Float = 28f,
    val opacity: Float = 0.92f,
) {
    fun sanitized() = copy(
        droplets = droplets.coerceIn(2, 5),
        gravity = gravity.coerceIn(0.4f, 2.5f),
        fallSpeed = fallSpeed.coerceIn(0.6f, 1.8f),
        movement = movement.coerceIn(0f, 1f),
        settling = settling.coerceIn(0f, 1f),
        widthFraction = widthFraction.coerceIn(0.55f, 1f),
        heightDp = heightDp.coerceIn(84f, 170f),
        offsetXDp = offsetXDp.coerceIn(-80f, 80f),
        topDp = topDp.coerceIn(0f, 110f),
        cornerDp = cornerDp.coerceIn(0f, 48f),
        opacity = opacity.coerceIn(0.55f, 1f),
    )
}

/** Where the notification hitbox sits, in pixels. */
data class Hitbox(val left: Float, val top: Float, val width: Float, val height: Float)

data class Drop(val x: Float, val y: Float, val radiusX: Float, val radiusY: Float)

data class LiquidFrame(
    /** 0..1: how much of the real notification is visible. */
    val reveal: Float,
    val drops: List<Drop>,
    /** The liquid "lip" hanging from the top bezel; null once every drop has left it. */
    val lip: Drop?,
    val ripple: Float,
    val phase: Float,
    val done: Boolean,
)

class LiquidTimeline(settings: LiquidSettings) {
    private val s = settings.sanitized()
    val count = s.droplets
    private val stagger = 100f / s.fallSpeed
    val fillMs = stagger * 0.8f

    fun startMs(index: Int) = index * stagger

    fun fallMs(index: Int): Float {
        val distance = (s.topDp + s.heightDp * index / count).coerceAtLeast(24f)
        return 220f * sqrt(distance / 100f) / (sqrt(s.gravity) * s.fallSpeed)
    }

    fun landMs(index: Int) = startMs(index) + fallMs(index)

    val totalMs = landMs(count - 1) + fillMs + 120f + 380f * s.settling

    /** Each landed droplet uncovers exactly 1/count of the notification. */
    fun reveal(timeMs: Float): Float {
        var sum = 0f
        for (i in 0 until count) {
            val p = ((timeMs - landMs(i)) / fillMs).coerceIn(0f, 1f)
            sum += 1f - (1f - p) * (1f - p)
        }
        return (sum / count).coerceIn(0f, 1f)
    }

    fun frame(timeMs: Float, box: Hitbox, density: Float): LiquidFrame {
        val done = timeMs >= totalMs
        val centerX = box.left + box.width / 2f
        val originY = 0f
        val radius = (box.height / count * 0.7f).coerceIn(9f * density, 18f * density)
        val drops = mutableListOf<Drop>()

        for (i in 0 until count) {
            val start = startMs(i)
            val land = landMs(i)
            if (timeMs < start || timeMs >= land + fillMs) continue
            val targetX = centerX + LANES[i] * box.width * s.movement
            val targetY = box.top + box.height * i / count + radius * 0.6f
            if (timeMs < land) {
                val p = (timeMs - start) / (land - start)
                val stretch = 1f + 0.55f * p * sqrt(s.gravity)
                drops += Drop(
                    x = centerX + (targetX - centerX) * p,
                    y = originY + (targetY - originY) * p * p,
                    radiusX = radius / sqrt(stretch),
                    radiusY = radius * stretch,
                )
            } else {
                // Splash: the droplet spreads sideways and sinks into the surface.
                val p = (timeMs - land) / fillMs
                drops += Drop(targetX, targetY, radius * (1f + 1.8f * p) * (1f - p * p), radius * (1f - p))
            }
        }

        val lastStart = startMs(count - 1)
        val lipLeft = 1f - ((timeMs - lastStart) / 160f).coerceIn(0f, 1f)
        val lip = if (lipLeft > 0f) {
            Drop(centerX, originY - 3f * density, 46f * density * lipLeft, 16f * density * lipLeft)
        } else {
            null
        }

        var ripple = 0f
        if (!done) {
            val last = (count - 1 downTo 0).firstOrNull { timeMs >= landMs(it) }
            if (last != null) {
                val since = timeMs - landMs(last)
                val decay = exp(-since / (60f + 220f * s.settling))
                ripple = 7f * density * (0.3f + 0.7f * s.movement) * decay * sin(since * 0.03f)
            }
        }

        return LiquidFrame(reveal(timeMs), drops, lip, ripple, timeMs * 0.012f, done)
    }

    private companion object {
        /** Sideways position of each droplet, as a share of the hitbox width. */
        val LANES = floatArrayOf(0f, -0.26f, 0.24f, -0.13f, 0.15f)
    }
}
