package io.github.iampopovich.myoframe.pose.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RoiTest {
    private val pose = SyntheticPose.standing() // 1000x1000 frame, body ~ x 490..550, y 150..930

    @Test
    fun `crop around the body is square, inside the frame and contains the body`() {
        val box = Roi.around(pose, 3000, 3000)!!
        assertEquals(box.width, box.height, 0.5f)
        assertTrue(box.left >= 0 && box.top >= 0 && box.right <= 3000 && box.bottom <= 3000)
        val body = pose.filter { it.visibility > 0.5f }
        assertTrue(body.all { it.x * 3000 in box.left..box.right && it.y * 3000 in box.top..box.bottom })
    }

    @Test
    fun `crop larger than the frame is clamped to the frame`() {
        val box = Roi.around(pose, 1080, 1920)!!
        assertTrue(box.left >= 0 && box.top >= 0 && box.right <= 1080 && box.bottom <= 1920)
        assertEquals(1080f, box.width, 0.5f)
    }

    @Test
    fun `crop coordinates map back to the frame`() {
        val crop = Box(200f, 600f, 740f, 1140f)
        val local = listOf(Landmark(0.5f, 0.5f, 0.1f, 0.9f))
        val back = Roi.toFrame(local, crop, 1080, 1920).single()
        assertEquals(470f / 1080, back.x, 1e-5f)
        assertEquals(870f / 1920, back.y, 1e-5f)
        assertEquals(0.9f, back.visibility)
    }

    @Test
    fun `tiles cover the frame with overlap`() {
        val tiles = Roi.searchTiles(1080, 1920)
        assertEquals(1 + 3 * 6, tiles.size)
        assertTrue(tiles.all { it.right <= 1080 && it.bottom <= 1920 })
    }

    @Test
    fun `candidate near the last position wins over a slightly more visible one far away`() {
        val near = pose
        val far = pose.map { it.copy(x = it.x - 0.45f, y = it.y - 0.1f, visibility = 1f) }
        val last = Roi.around(near, SyntheticPose.SIZE, SyntheticPose.SIZE)
        assertNotNull(last)
        assertSame(near, Roi.pick(listOf(far, near), SyntheticPose.SIZE, SyntheticPose.SIZE, last))
        // Without history the more visible one is taken.
        assertSame(far, Roi.pick(listOf(far, near), SyntheticPose.SIZE, SyntheticPose.SIZE, null))
    }
}
