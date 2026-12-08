package io.github.iampopovich.myoframe.overlay

import io.github.iampopovich.myoframe.pose.analysis.Landmark
import io.github.iampopovich.myoframe.pose.analysis.PoseFrame
import io.github.iampopovich.myoframe.pose.analysis.PoseTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ReframeTest {
    /** Landscape 1920x1080, a small person (30 % of the height) walking from x=0.2 to x=0.8. */
    private fun walker(): PoseTrack {
        val frames = (0 until 300).map { i ->
            val x = 0.2f + 0.6f * i / 299
            val lms = (0 until 33).map { k -> Landmark(x + (k % 3 - 1) * 0.02f, 0.5f + (k / 33f - 0.5f) * 0.3f, 0f, 0.9f) }
            PoseFrame(i * 33L, if (i in 100..110) null else lms)
        }
        return PoseTrack("test", 30f, 1920, 1080, frames)
    }

    @Test
    fun `vertical crop follows the athlete and stays inside the frame`() {
        val plan = Reframe.plan(walker(), 9f / 16f)
        assertTrue("zoom in on a small athlete", plan.zoom > 1.3f)
        assertTrue(plan.zoom <= Reframe.MAX_ZOOM)
        val (x0, _) = plan.center(1000)
        val (x1, _) = plan.center(9000)
        assertTrue("moves right with the athlete", x1 > x0 + 0.5f)
        for (t in 0L..9900L step 100) {
            val (cx, cy) = plan.center(t)
            assertTrue(abs(cx) + plan.halfW <= 1.0001f)
            assertTrue(abs(cy) + plan.halfH <= 1.0001f)
        }
    }

    @Test
    fun `smooth path without jumps over a detection gap`() {
        val plan = Reframe.plan(walker(), 16f / 9f)
        var prev = plan.center(0).first
        for (t in 33L..9900L step 33) {
            val x = plan.center(t).first
            assertTrue("jump at $t", abs(x - prev) < 0.02f)
            prev = x
        }
        assertEquals(1f, (plan.halfW * plan.zoom), 1e-4f) // 16:9 on 16:9: full width before zoom
    }
}
