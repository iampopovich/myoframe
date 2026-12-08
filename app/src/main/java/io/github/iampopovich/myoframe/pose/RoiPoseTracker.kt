package io.github.iampopovich.myoframe.pose

import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import io.github.iampopovich.myoframe.pose.analysis.Box
import io.github.iampopovich.myoframe.pose.analysis.Landmark
import io.github.iampopovich.myoframe.pose.analysis.Roi
import kotlin.math.roundToInt

/**
 * Detects one athlete per frame by cropping around them (geometry in [Roi]).
 * - Tracking: crop around the last pose; if the body is still there, keep following it.
 * - Lost: search the full frame and overlapping tiles (every [SEARCH_EVERY]-th frame, it is
 *   ~20 inferences) and take the best candidate near the last known position.
 * Not thread-safe: one instance per video.
 */
class RoiPoseTracker(private val landmarker: PoseLandmarker) {
    private var roi: Box? = null
    private var lastSeen: Box? = null
    private var lostFrames = 0

    /** Landmarks normalized to the whole [frame] (ARGB_8888), or null when nobody is found. */
    fun detect(frame: Bitmap): List<Landmark>? {
        val w = frame.width
        val h = frame.height
        roi?.let { box ->
            val pose = detectIn(frame, box)
            if (pose != null && Roi.score(pose) >= TRACK_SCORE) {
                follow(pose, w, h)
                return pose
            }
            roi = null
            lostFrames = 0
        }
        val search = lostFrames % SEARCH_EVERY == 0
        lostFrames++
        if (!search) return null
        val candidates = Roi.searchTiles(w, h).mapNotNull { detectIn(frame, it) }
        val best = Roi.pick(candidates, w, h, lastSeen)?.takeIf { Roi.score(it) >= FIND_SCORE } ?: return null
        follow(best, w, h)
        return best
    }

    private fun follow(pose: List<Landmark>, w: Int, h: Int) {
        roi = Roi.around(pose, w, h)
        lastSeen = roi ?: lastSeen
        lostFrames = 0
    }

    private fun detectIn(frame: Bitmap, box: Box): List<Landmark>? {
        val left = box.left.roundToInt().coerceIn(0, frame.width - 1)
        val top = box.top.roundToInt().coerceIn(0, frame.height - 1)
        val cw = box.width.roundToInt().coerceAtMost(frame.width - left)
        val ch = box.height.roundToInt().coerceAtMost(frame.height - top)
        if (cw < 16 || ch < 16) return null
        val crop = Bitmap.createBitmap(frame, left, top, cw, ch)
        // The model input is 256 px: anything far above that only costs conversion time.
        val scale = minOf(1f, MAX_INPUT_SIDE.toFloat() / maxOf(cw, ch))
        val input = if (scale < 1f) {
            Bitmap.createScaledBitmap(crop, (cw * scale).roundToInt(), (ch * scale).roundToInt(), true)
        } else crop
        val result = landmarker.detect(BitmapImageBuilder(input).build())
        if (input !== crop) input.recycle()
        if (crop !== frame) crop.recycle()
        val pose = result.landmarks().firstOrNull() ?: return null
        val local = pose.map { Landmark(it.x(), it.y(), it.z(), it.visibility().orElse(0f)) }
        val exact = Box(left.toFloat(), top.toFloat(), (left + cw).toFloat(), (top + ch).toFloat())
        return Roi.toFrame(local, exact, frame.width, frame.height)
    }

    private companion object {
        const val TRACK_SCORE = 0.5f
        const val FIND_SCORE = 0.6f
        const val SEARCH_EVERY = 3
        const val MAX_INPUT_SIDE = 512
    }
}
