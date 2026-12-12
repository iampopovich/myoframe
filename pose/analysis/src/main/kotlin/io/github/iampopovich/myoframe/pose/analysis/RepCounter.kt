package io.github.iampopovich.myoframe.pose.analysis

/**
 * One repetition: from leaving the rest position, through the turning point, back to rest.
 * [bottomAngle] is the value at the turning point (the lowest one for top-start reps, the highest
 * one for bottom-start reps, the detrended peak for cycles).
 */
data class Rep(val startMs: Long, val bottomMs: Long, val endMs: Long, val bottomAngle: Float)

/**
 * Counts reps on one primary feature with hysteresis (spec 4.5 rep {down, up}). NaN frames are
 * skipped.
 *
 * fromTop = true (squat, push-up, curl): rest is high, a rep starts when the value goes below
 * [downBelow] and ends when it goes back above [upAbove].
 * fromTop = false (overhead press, lateral raise): rest is low, a rep starts when the value goes
 * above [upAbove] after a rest below [downBelow] and ends when it falls below [downBelow] again.
 */
class RepCounter(private val downBelow: Float, private val upAbove: Float, private val fromTop: Boolean = true) {
    init { require(downBelow < upAbove) { "downBelow must be smaller than upAbove" } }

    fun count(features: List<FeatureFrame>, angle: Angle): List<Rep> {
        // A bottom-start rep is a top-start rep of the mirrored signal.
        val sign = if (fromTop) 1f else -1f
        val down = if (fromTop) downBelow else -upAbove
        val up = if (fromTop) upAbove else -downBelow
        val reps = mutableListOf<Rep>()
        var lastRestMs: Long? = null
        var inRep = false
        var turnMs = 0L
        var turn = Float.MAX_VALUE
        for (f in features) {
            val raw = f[angle]
            if (raw.isNaN()) continue
            val v = raw * sign
            if (!inRep) {
                if (v > up) lastRestMs = f.timeMs
                if (v < down && lastRestMs != null) {
                    inRep = true
                    turn = v
                    turnMs = f.timeMs
                }
            } else {
                if (v < turn) { turn = v; turnMs = f.timeMs }
                if (v > up) {
                    reps += Rep(lastRestMs!!, turnMs, f.timeMs, turn * sign)
                    inRep = false
                    lastRestMs = f.timeMs
                    turn = Float.MAX_VALUE
                }
            }
        }
        return reps
    }
}

/**
 * Counts fast periodic movement (jump rope: the hip goes up and down 2-3 times a second) on a
 * feature in torso lengths. The slow drift (walking, the camera zooming) is removed with a centred
 * moving average over [windowMs]; a cycle is counted when the rest goes above +[threshold] after
 * having been below -[threshold]. Needs >= 4 frames per cycle: 30 fps for jump rope.
 */
class OscillationCounter(
    private val threshold: Float = DEFAULT_THRESHOLD,
    private val windowMs: Long = 800,
) {
    fun count(features: List<FeatureFrame>, feature: Angle): List<Rep> {
        val t = ArrayList<Long>()
        val v = ArrayList<Float>()
        for (f in features) {
            val x = f[feature]
            if (!x.isNaN()) { t += f.timeMs; v += x }
        }
        if (v.size < 4) return emptyList()
        val detrended = detrend(t, v)
        val reps = mutableListOf<Rep>()
        var lowMs: Long? = null
        var high = false
        var peak = 0f
        var peakMs = 0L
        for (i in detrended.indices) {
            val d = detrended[i]
            if (!high) {
                if (d < -threshold) lowMs = t[i]
                if (d > threshold && lowMs != null) { high = true; peak = d; peakMs = t[i] }
            } else {
                if (t[i] - peakMs > 2 * MAX_HALF_CYCLE_MS) {
                    // No way down within a cycle: the movement stopped high. Close the cycle there.
                    reps += Rep(maxOf(lowMs!!, peakMs - MAX_HALF_CYCLE_MS), peakMs, peakMs + MAX_HALF_CYCLE_MS, peak)
                    high = false
                    lowMs = null
                    if (d < -threshold) lowMs = t[i]
                    continue
                }
                if (d > peak) { peak = d; peakMs = t[i] }
                if (d < -threshold) {
                    // After a pause the last "low" is the end of the previous bout: clamp.
                    reps += Rep(maxOf(lowMs!!, peakMs - MAX_HALF_CYCLE_MS), peakMs, t[i], peak)
                    high = false
                    lowMs = t[i]
                }
            }
        }
        if (high && lowMs != null) reps += Rep(maxOf(lowMs, peakMs - MAX_HALF_CYCLE_MS), peakMs, t.last(), peak)
        return reps
    }

    private fun detrend(t: List<Long>, v: List<Float>): FloatArray {
        val half = windowMs / 2
        val out = FloatArray(v.size)
        var lo = 0
        var hi = 0
        var sum = 0.0
        for (i in v.indices) {
            while (hi < v.size && t[hi] <= t[i] + half) { sum += v[hi]; hi++ }
            while (t[lo] < t[i] - half) { sum -= v[lo]; lo++ }
            out[i] = v[i] - (sum / (hi - lo)).toFloat()
        }
        return out
    }

    companion object {
        /** Torso lengths: a 4-5 cm hop of a 50 cm torso is about +-0.04 around the mean. */
        const val DEFAULT_THRESHOLD = 0.02f
        private const val MAX_HALF_CYCLE_MS = 600L
    }
}
