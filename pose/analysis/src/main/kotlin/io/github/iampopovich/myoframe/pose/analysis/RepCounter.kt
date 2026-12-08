package io.github.iampopovich.myoframe.pose.analysis

/** One repetition: from leaving the top position, through the bottom, back to the top. */
data class Rep(val startMs: Long, val bottomMs: Long, val endMs: Long, val bottomAngle: Float)

/**
 * Counts reps on one primary angle with hysteresis (spec 4.5 rep {down, up}): a rep starts when the
 * angle goes below [downBelow] and ends when it goes back above [upAbove]. NaN frames are skipped.
 */
class RepCounter(private val downBelow: Float, private val upAbove: Float) {
    init { require(downBelow < upAbove) { "downBelow must be smaller than upAbove" } }

    fun count(features: List<FeatureFrame>, angle: Angle): List<Rep> {
        val reps = mutableListOf<Rep>()
        var lastTopMs: Long? = null
        var inRep = false
        var bottomMs = 0L
        var bottom = Float.MAX_VALUE
        for (f in features) {
            val v = f[angle]
            if (v.isNaN()) continue
            if (!inRep) {
                if (v > upAbove) lastTopMs = f.timeMs
                if (v < downBelow && lastTopMs != null) {
                    inRep = true
                    bottom = v
                    bottomMs = f.timeMs
                }
            } else {
                if (v < bottom) { bottom = v; bottomMs = f.timeMs }
                if (v > upAbove) {
                    reps += Rep(lastTopMs!!, bottomMs, f.timeMs, bottom)
                    inRep = false
                    lastTopMs = f.timeMs
                    bottom = Float.MAX_VALUE
                }
            }
        }
        return reps
    }
}
