package io.github.iampopovich.myoframe.pose.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldSegmenterTest {
    /** Walk-in 0-2 s, left quad hold 2-6 s, switch 6-7.5 s, right quad hold 7.5-11 s, walk-out. */
    private fun quadStretchTrack(): PoseTrack {
        var seed = 0
        val frames = SyntheticPose.frames(0, 12_500) { t ->
            val s = t / 1000f
            val (l, r) = when {
                s < 2f -> 180f - 40f * kotlin.math.abs(kotlin.math.sin(s * 3f)) to 180f
                s < 6f -> 40f to 178f
                s < 7.5f -> (40f + (s - 6f) / 1.5f * 140f) to (178f - (s - 6f) / 1.5f * 138f)
                s < 11f -> 178f to 40f
                else -> 178f to 40f + (s - 11f) * 90f
            }
            SyntheticPose.standing(l, r, jitter = 1.5f, seed = seed++)
        }
        return SyntheticPose.track(frames)
    }

    @Test
    fun `finds two holds with sides and boundaries`() {
        val analysis = PoseAnalyzer().analyze(quadStretchTrack())
        val holds = analysis.holds
        assertEquals("holds: $holds", 2, holds.size)
        val (first, second) = holds
        assertEquals(Side.LEFT, first.side)
        assertEquals(Side.RIGHT, second.side)
        assertTrue("first starts ${first.startMs}", first.startMs in 1800L..2600L)
        assertTrue("first ends ${first.endMs}", first.endMs in 5500L..6300L)
        assertTrue("second starts ${second.startMs}", second.startMs in 7300L..8100L)
        assertTrue("second ends ${second.endMs}", second.endMs in 10_500L..11_300L)
        assertEquals(40f, first.mean(Angle.LEFT_KNEE), 3f)
    }

    @Test
    fun `slow drift into a different posture splits the hold`() {
        // Knee goes 180 -> 60 over 10 s: slow enough to look still, but it is not one position.
        val frames = SyntheticPose.frames(0, 10_000) { t -> SyntheticPose.standing(kneeLeft = 180f - t / 10_000f * 120f) }
        val holds = HoldSegmenter().segment(Features.compute(SyntheticPose.track(frames)))
        assertTrue("expected the drift to be split, got $holds", holds.size >= 2)
    }

    @Test
    fun `rep counter counts squat-like cycles`() {
        val frames = SyntheticPose.frames(0, 10_000) { t ->
            val k = 135f + 45f * kotlin.math.cos(t / 1000.0 * 2 * Math.PI / 2).toFloat()
            SyntheticPose.standing(kneeLeft = k)
        }
        val reps = RepCounter(downBelow = 100f, upAbove = 160f).count(Features.compute(SyntheticPose.track(frames)), Angle.LEFT_KNEE)
        assertEquals(5, reps.size)
    }
}
