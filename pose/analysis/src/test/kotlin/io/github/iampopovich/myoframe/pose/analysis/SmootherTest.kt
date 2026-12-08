package io.github.iampopovich.myoframe.pose.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SmootherTest {
    @Test
    fun `one euro keeps a constant signal and reduces jitter`() {
        val f = OneEuroFilter(minCutoff = 1.0, beta = 0.0)
        val rnd = java.util.Random(1)
        var rawErr = 0.0
        var outErr = 0.0
        for (i in 0 until 300) {
            val x = 10.0 + rnd.nextGaussian()
            val y = f.filter(x, i / 30.0)
            if (i > 30) { rawErr += abs(x - 10.0); outErr += abs(y - 10.0) }
        }
        assertTrue("filtered error $outErr should be much lower than raw $rawErr", outErr < rawErr * 0.5)
    }

    @Test
    fun `short gap is interpolated, long gap stays missing`() {
        val pose = SyntheticPose.standing()
        val frames = SyntheticPose.frames(0, 3000) { t ->
            when (t) {
                in 1000L..1150L -> null          // ~0.2 s: filled
                in 2000L..2600L -> null          // ~0.6 s: kept as a gap
                else -> pose
            }
        }
        val out = Smoother().smooth(SyntheticPose.track(frames)).frames
        val shortGap = out.first { it.timeMs in 1000L..1150L }
        val longGap = out.first { it.timeMs in 2100L..2500L }
        assertEquals(pose[BlazePose.LEFT_KNEE].y, shortGap.landmarks!![BlazePose.LEFT_KNEE].y, 1e-3f)
        assertNull(longGap.landmarks)
    }
}
