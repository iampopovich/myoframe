package io.github.iampopovich.myoframe.pose

import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import io.github.iampopovich.myoframe.pose.analysis.Box
import io.github.iampopovich.myoframe.pose.analysis.Landmark
import io.github.iampopovich.myoframe.pose.analysis.Roi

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
    private var failedSearches = 0
    private var inferences = 0
    private var searches = 0

    /** Counters for performance logs. */
    fun stats(): String =
        "inferences=$inferences searches=$searches crop=${cropNs / 1_000_000} ms infer=${inferNs / 1_000_000} ms"
    private var cropNs = 0L
    private var inferNs = 0L

    /** Landmarks normalized to the whole [frame], or null when nobody is found. */
    fun detect(frame: CroppableFrame): List<Landmark>? {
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
        // A tile search costs ~20 inferences: search every few frames right after losing the
        // person, back off when nobody has been seen for a while (empty frame, camera test).
        val every = if (failedSearches < 3) SEARCH_EVERY else SEARCH_EVERY_IDLE
        val search = lostFrames % every == 0
        lostFrames++
        if (!search) return null
        searches++
        val candidates = Roi.searchTiles(w, h).mapNotNull { detectIn(frame, it) }
        val best = Roi.pick(candidates, w, h, lastSeen)?.takeIf { Roi.score(it) >= FIND_SCORE }
        if (best == null) { failedSearches++; return null }
        failedSearches = 0
        follow(best, w, h)
        return best
    }

    private fun follow(pose: List<Landmark>, w: Int, h: Int) {
        roi = Roi.around(pose, w, h)
        lastSeen = roi ?: lastSeen
        lostFrames = 0
    }

    private fun detectIn(frame: CroppableFrame, box: Box): List<Landmark>? {
        val exact = Box(
            box.left.coerceIn(0f, frame.width - 1f),
            box.top.coerceIn(0f, frame.height - 1f),
            box.right.coerceIn(1f, frame.width.toFloat()),
            box.bottom.coerceIn(1f, frame.height.toFloat()),
        )
        if (exact.width < 16 || exact.height < 16) return null
        // The model input is 256 px: anything far above that only costs conversion time.
        val t0 = System.nanoTime()
        val input = frame.crop(exact, MAX_INPUT_SIDE)
        val t1 = System.nanoTime()
        inferences++
        val result = landmarker.detect(BitmapImageBuilder(input).build())
        cropNs += t1 - t0
        inferNs += System.nanoTime() - t1
        input.recycle()
        val pose = result.landmarks().firstOrNull() ?: return null
        val local = pose.map { Landmark(it.x(), it.y(), it.z(), it.visibility().orElse(0f)) }
        return Roi.toFrame(local, exact, frame.width, frame.height)
    }

    private companion object {
        const val TRACK_SCORE = 0.5f
        const val FIND_SCORE = 0.6f
        const val SEARCH_EVERY = 3
        const val SEARCH_EVERY_IDLE = 15
        const val MAX_INPUT_SIDE = 320
    }
}