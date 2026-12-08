package io.github.iampopovich.myoframe.overlay

import io.github.iampopovich.myoframe.pose.analysis.PoseTrack

/** Output framing of an export. */
enum class ExportFormat(val aspect: Float?) {
    ORIGINAL(null),
    VERTICAL(9f / 16f),
    HORIZONTAL(16f / 9f),
    /** Overlay only, on pure green, for chroma key in an editor (layers for editing). */
    GREEN_SCREEN(null),
}

/**
 * Virtual camera that follows the athlete (spec 4.6): crop window of the output aspect, centre
 * smoothed over ~2 s so it glides instead of jittering, one zoom for the whole video (no
 * "pumping"), never showing anything outside the source frame.
 *
 * Coordinates are GL NDC of the source frame (x right, y up, -1..1): what Media3 matrix effects use.
 */
class Reframe private constructor(
    private val timesMs: LongArray,
    private val cx: FloatArray,
    private val cy: FloatArray,
    /** Zoom over the plain aspect crop. */
    val zoom: Float,
    /** Half sizes of the visible window in source NDC at [zoom]. */
    val halfW: Float,
    val halfH: Float,
) {
    /** Window centre at [timeMs], clamped to the frame. */
    fun center(timeMs: Long): Pair<Float, Float> {
        if (timesMs.isEmpty()) return 0f to 0f
        var lo = 0
        var hi = timesMs.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (timesMs[mid] <= timeMs) lo = mid else hi = mid - 1
        }
        return cx[lo].coerceIn(-1 + halfW, 1 - halfW) to cy[lo].coerceIn(-1 + halfH, 1 - halfH)
    }

    companion object {
        /** Athlete height as a share of the visible window we aim for. */
        const val TARGET_FILL = 0.8f
        /** Upscaling beyond this gets visibly soft on 1080p sources. */
        const val MAX_ZOOM = 1.6f
        const val SMOOTH_MS = 2000L

        fun plan(track: PoseTrack, aspect: Float): Reframe {
            val srcAspect = track.width.toFloat() / track.height.coerceAtLeast(1)
            // Plain crop of the output aspect, as Presentation's SCALE_TO_FIT_WITH_CROP does it.
            val baseW = minOf(1f, aspect / srcAspect)
            val baseH = minOf(1f, srcAspect / aspect)
            val n = track.frames.size
            val times = LongArray(n) { track.frames[it].timeMs }
            val rawX = FloatArray(n) { Float.NaN }
            val rawY = FloatArray(n) { Float.NaN }
            val heights = ArrayList<Float>()
            track.frames.forEachIndexed { i, f ->
                val vis = f.landmarks?.filter { it.visibility >= 0.5f }.orEmpty()
                if (vis.size < 8) return@forEachIndexed
                val minX = vis.minOf { it.x }; val maxX = vis.maxOf { it.x }
                val minY = vis.minOf { it.y }; val maxY = vis.maxOf { it.y }
                rawX[i] = (minX + maxX) - 1f          // ((min+max)/2)*2-1
                rawY[i] = 1f - (minY + maxY)          // y down -> NDC up
                heights += (maxY - minY) * 2f         // NDC height of the body
            }
            // One zoom for the video: typical body height should fill TARGET_FILL of the window.
            val body = heights.sorted().let { if (it.isEmpty()) 2f * baseH else it[it.size * 3 / 4] }
            val zoom = (TARGET_FILL * 2f * baseH / body.coerceAtLeast(0.05f)).coerceIn(1f, MAX_ZOOM)
            fill(rawX); fill(rawY)
            return Reframe(times, smooth(times, rawX), smooth(times, rawY), zoom, baseW / zoom, baseH / zoom)
        }

        /** Holds the last seen value over gaps; leading gap takes the first seen one (or centre). */
        private fun fill(v: FloatArray) {
            val first = v.firstOrNull { !it.isNaN() } ?: 0f
            var last = first
            for (i in v.indices) if (v[i].isNaN()) v[i] = last else last = v[i]
        }

        /** Centred moving average over [SMOOTH_MS]. */
        private fun smooth(t: LongArray, v: FloatArray): FloatArray {
            val out = FloatArray(v.size)
            var lo = 0
            var hi = 0
            var sum = 0.0
            for (i in v.indices) {
                while (hi < v.size && t[hi] <= t[i] + SMOOTH_MS / 2) { sum += v[hi]; hi++ }
                while (t[lo] < t[i] - SMOOTH_MS / 2) { sum -= v[lo]; lo++ }
                out[i] = (sum / (hi - lo)).toFloat()
            }
            return out
        }
    }
}
