package dev.fluidui.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidModelTest {
    private val box = Hitbox(40f, 120f, 1000f, 300f)

    @Test
    fun nothingIsRevealedBeforeTheFirstDropLands() {
        val t = LiquidTimeline(LiquidSettings())
        assertEquals(0f, t.reveal(0f), 0f)
        assertEquals(0f, t.reveal(t.landMs(0)), 0f)
    }

    @Test
    fun eachLandedDropRevealsAnEqualShare() {
        for (count in 2..5) {
            val t = LiquidTimeline(LiquidSettings(droplets = count))
            for (i in 0 until count) {
                val expected = (i + 1f) / count
                assertEquals(expected, t.reveal(t.landMs(i) + t.fillMs + 0.01f), 0.001f)
            }
        }
    }

    @Test
    fun revealNeverGoesBackwardsAndEndsComplete() {
        val t = LiquidTimeline(LiquidSettings(gravity = 2.5f, fallSpeed = 1.8f, topDp = 0f))
        var previous = 0f
        var time = 0f
        while (time <= t.totalMs) {
            val now = t.reveal(time)
            assertTrue(now >= previous)
            previous = now
            time += 4f
        }
        val last = t.frame(t.totalMs, box, 3f)
        assertEquals(1f, last.reveal, 0.001f)
        assertTrue(last.done)
        assertTrue(last.drops.isEmpty())
    }

    @Test
    fun theAnimationStaysQuickWithDefaults() {
        val t = LiquidTimeline(LiquidSettings())
        assertTrue("full text within 0.8s", t.reveal(800f) > 0.999f)
    }

    @Test
    fun strongerGravityLandsSooner() {
        val weak = LiquidTimeline(LiquidSettings(gravity = 0.4f))
        val strong = LiquidTimeline(LiquidSettings(gravity = 2.5f))
        assertTrue(strong.landMs(4) < weak.landMs(4))
    }

    @Test
    fun dropletCountIsLimitedToTwoThroughFive() {
        assertEquals(2, LiquidTimeline(LiquidSettings(droplets = 0)).count)
        assertEquals(5, LiquidTimeline(LiquidSettings(droplets = 99)).count)
    }

    @Test
    fun dropsStartAtTheTopBezel() {
        val frame = LiquidTimeline(LiquidSettings()).frame(1f, box, 3f)
        assertFalse(frame.done)
        assertTrue(frame.drops.single().y < 1f)
    }
}
