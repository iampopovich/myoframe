package io.github.iampopovich.myoframe.pose.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PoseTrackJsonTest {
    @Test
    fun `round trip keeps frames, gaps and precision`() {
        val pose = SyntheticPose.standing(kneeLeft = 90f)
        val track = SyntheticPose.track(listOf(PoseFrame(0, pose), PoseFrame(66, null), PoseFrame(133, pose)))
        val back = PoseTrackJson.decode(PoseTrackJson.encode(track))
        assertEquals(track.width, back.width)
        assertEquals(3, back.frames.size)
        assertNull(back.frames[1].landmarks)
        assertEquals(pose[BlazePose.LEFT_ANKLE].x, back.frames[2].landmarks!![BlazePose.LEFT_ANKLE].x, 1e-4f)
    }
}
