package io.github.iampopovich.myoframe.pose.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturesTest {
    @Test
    fun `right angle in pixel space`() {
        val a = Landmark(0.5f, 0.0f, 0f, 1f)
        val b = Landmark(0.5f, 0.5f, 0f, 1f)
        val c = Landmark(1.0f, 0.5f, 0f, 1f)
        assertEquals(90f, Features.jointAngle(a, b, c, 1000f, 1000f), 0.01f)
    }

    @Test
    fun `aspect ratio is applied before measuring`() {
        // In a 1080x1920 frame equal normalized offsets are not equal pixel offsets.
        val a = Landmark(0.5f, 0.4f, 0f, 1f)
        val b = Landmark(0.5f, 0.5f, 0f, 1f)
        val c = Landmark(0.6f, 0.4f, 0f, 1f)
        val angle = Features.jointAngle(a, b, c, 1080f, 1920f)
        // atan(108 / 192) = 29.36 degrees, not the 45 degrees of normalized space.
        assertEquals(29.36f, angle, 0.05f)
    }

    @Test
    fun `invisible point gives NaN`() {
        val a = Landmark(0.5f, 0.0f, 0f, 0.1f)
        val b = Landmark(0.5f, 0.5f, 0f, 1f)
        val c = Landmark(1.0f, 0.5f, 0f, 1f)
        assertTrue(Features.jointAngle(a, b, c, 1f, 1f).isNaN())
    }

    @Test
    fun `synthetic knee angle is measured back`() {
        val track = SyntheticPose.track(listOf(PoseFrame(0, SyntheticPose.standing(kneeLeft = 60f))))
        val f = Features.compute(track).single()
        assertEquals(60f, f[Angle.LEFT_KNEE], 0.5f)
        assertEquals(180f, f[Angle.RIGHT_KNEE], 0.5f)
        assertEquals(0f, f[Angle.TORSO_LEAN], 0.5f)
    }
}
