package io.github.iampopovich.myoframe.pose.analysis

/**
 * Cleans a raw track (spec 4.5 step 3): drops points with low visibility, fills only short gaps
 * by linear interpolation, then runs a One Euro filter over every coordinate.
 * A point stays missing (visibility 0) if its gap is longer than [maxGapMs].
 */
class Smoother(
    private val minVisibility: Float = 0.5f,
    private val maxGapMs: Long = 300,
    private val minCutoff: Double = 1.0,
    private val beta: Double = 0.3,
) {
    fun smooth(track: PoseTrack): PoseTrack {
        val n = track.frames.size
        if (n == 0) return track
        val times = LongArray(n) { track.frames[it].timeMs }
        // [point][frame] -> landmark or null when unusable
        val cols = Array(BlazePose.COUNT) { p ->
            Array(n) { i ->
                track.frames[i].landmarks?.getOrNull(p)?.takeIf { it.visibility >= minVisibility }
            }
        }
        val out = Array(n) { arrayOfNulls<Landmark>(BlazePose.COUNT) }
        for (p in 0 until BlazePose.COUNT) {
            val col = cols[p]
            fillShortGaps(col, times)
            val fx = OneEuroFilter(minCutoff, beta)
            val fy = OneEuroFilter(minCutoff, beta)
            val fz = OneEuroFilter(minCutoff, beta)
            for (i in 0 until n) {
                val lm = col[i]
                if (lm == null) {
                    // Restart the filters after a long gap: the body may be somewhere else now.
                    fx.reset(); fy.reset(); fz.reset()
                    continue
                }
                val t = times[i] / 1000.0
                out[i][p] = Landmark(
                    fx.filter(lm.x.toDouble(), t).toFloat(),
                    fy.filter(lm.y.toDouble(), t).toFloat(),
                    fz.filter(lm.z.toDouble(), t).toFloat(),
                    lm.visibility,
                )
            }
        }
        val frames = List(n) { i ->
            val src = track.frames[i]
            if (src.landmarks == null && out[i].all { it == null }) {
                PoseFrame(src.timeMs, null)
            } else {
                PoseFrame(src.timeMs, out[i].map { it ?: MISSING })
            }
        }
        return track.copy(frames = frames)
    }

    private fun fillShortGaps(col: Array<Landmark?>, times: LongArray) {
        var i = 0
        while (i < col.size) {
            if (col[i] != null) { i++; continue }
            val start = i
            while (i < col.size && col[i] == null) i++
            val before = start - 1
            val after = i
            if (before < 0 || after >= col.size) continue
            if (times[after] - times[before] > maxGapMs) continue
            val a = col[before]!!
            val b = col[after]!!
            for (k in start until after) {
                val t = (times[k] - times[before]).toFloat() / (times[after] - times[before])
                col[k] = Landmark(
                    a.x + (b.x - a.x) * t,
                    a.y + (b.y - a.y) * t,
                    a.z + (b.z - a.z) * t,
                    minOf(a.visibility, b.visibility),
                )
            }
        }
    }

    companion object {
        /** Placeholder for a point that is not usable in this frame. */
        val MISSING = Landmark(0f, 0f, 0f, 0f)
    }
}
