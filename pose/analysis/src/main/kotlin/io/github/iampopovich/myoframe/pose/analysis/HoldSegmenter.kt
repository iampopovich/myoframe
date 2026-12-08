package io.github.iampopovich.myoframe.pose.analysis

import kotlin.math.abs
import kotlin.math.sqrt

/** A static position held long enough (stretch, plank, isometric). Times are video times. */
data class Hold(
    val startMs: Long,
    val endMs: Long,
    /** Mean angles over the hold, NaN where not visible. Indexed by [Angle.ordinal]. */
    val meanAngles: FloatArray,
    /** The working side when one side is clearly more bent than the other, else null. */
    val side: Side?,
) {
    val durationMs: Long get() = endMs - startMs
    fun mean(angle: Angle): Float = meanAngles[angle.ordinal]
}

/**
 * Finds holds (spec 4.5 step 5): stretches of the video where the joint angles stay stable for at
 * least [minHoldMs]. Motion is the second-highest absolute angular speed over visible joint
 * angles, averaged over [windowMs]. A hold is also split when the posture drifts more than
 * [maxDriftDeg] (RMS over angles) from where it started: one long still run may contain two
 * different positions joined by a slow transition.
 */
class HoldSegmenter(
    private val minHoldMs: Long = 2000,
    private val windowMs: Long = 600,
    private val maxSpeedDegPerSec: Float = 25f,
    private val maxDriftDeg: Float = 20f,
    private val mergeGapMs: Long = 400,
    private val sideDiffDeg: Float = 25f,
) {
    fun segment(features: List<FeatureFrame>): List<Hold> {
        if (features.size < 2) return emptyList()
        val speed = smoothedSpeed(features)
        val still = BooleanArray(features.size) { speed[it] <= maxSpeedDegPerSec }

        val runs = mutableListOf<IntRange>()
        var i = 0
        while (i < still.size) {
            if (!still[i]) { i++; continue }
            val s = i
            while (i < still.size && still[i]) i++
            runs += s until i
        }
        val merged = mergeShortGaps(runs, features)
        return merged
            .flatMap { splitOnDrift(it, features) }
            .filter { features[it.last].timeMs - features[it.first].timeMs >= minHoldMs }
            .map { toHold(it, features) }
    }

    private fun smoothedSpeed(features: List<FeatureFrame>): FloatArray {
        val n = features.size
        val raw = FloatArray(n) { Float.POSITIVE_INFINITY }
        for (k in 1 until n) {
            val dt = (features[k].timeMs - features[k - 1].timeMs) / 1000f
            if (dt <= 0f) continue
            val speeds = jointAngles.mapNotNull { a ->
                val v0 = features[k - 1][a]
                val v1 = features[k][a]
                if (v0.isNaN() || v1.isNaN()) null else abs(v1 - v0) / dt
            }
            // Need several visible angles to call a frame still; one visible elbow is not a pose.
            // Second-fastest angle: one moving limb changes at least two angles (knee + ankle),
            // while a single jittering point moves only one. A median would hide a moving leg.
            if (speeds.size >= MIN_VISIBLE_ANGLES) raw[k] = speeds.sortedDescending()[1]
        }
        raw[0] = raw.getOrElse(1) { Float.POSITIVE_INFINITY }
        val half = windowMs / 2
        return FloatArray(n) { k ->
            val t = features[k].timeMs
            var sum = 0f
            var cnt = 0
            var j = k
            while (j >= 0 && t - features[j].timeMs <= half) { if (raw[j].isFinite()) { sum += raw[j]; cnt++ }; j-- }
            j = k + 1
            while (j < n && features[j].timeMs - t <= half) { if (raw[j].isFinite()) { sum += raw[j]; cnt++ }; j++ }
            if (cnt == 0 || !raw[k].isFinite()) Float.POSITIVE_INFINITY else sum / cnt
        }
    }

    private fun mergeShortGaps(runs: List<IntRange>, features: List<FeatureFrame>): List<IntRange> {
        val out = mutableListOf<IntRange>()
        for (r in runs) {
            val last = out.lastOrNull()
            if (last != null &&
                features[r.first].timeMs - features[last.last].timeMs <= mergeGapMs &&
                rmsDiff(meanOf(last, features), meanOf(r, features)) <= maxDriftDeg
            ) {
                out[out.lastIndex] = last.first..r.last
            } else {
                out += r
            }
        }
        return out
    }

    private fun splitOnDrift(run: IntRange, features: List<FeatureFrame>): List<IntRange> {
        val parts = mutableListOf<IntRange>()
        var start = run.first
        // Reference posture = mean of the first ~0.5 s of the current part.
        var ref = meanOf(start..minOf(run.last, start + refFrames(features, start)), features)
        for (k in run) {
            if (rmsDiff(ref, features[k].angles) > maxDriftDeg) {
                if (k - 1 > start) parts += start until k
                start = k
                ref = meanOf(start..minOf(run.last, start + refFrames(features, start)), features)
            }
        }
        parts += start..run.last
        return parts
    }

    private fun refFrames(features: List<FeatureFrame>, start: Int): Int {
        var k = start
        while (k + 1 < features.size && features[k + 1].timeMs - features[start].timeMs <= 500) k++
        return k - start
    }

    private fun toHold(range: IntRange, features: List<FeatureFrame>): Hold {
        val mean = meanOf(range, features)
        return Hold(
            startMs = features[range.first].timeMs,
            endMs = features[range.last].timeMs,
            meanAngles = mean,
            side = workingSide(mean),
        )
    }

    /** The side whose knee and hip are bent more (sum of deviation from straight). */
    private fun workingSide(mean: FloatArray): Side? {
        fun bend(vararg a: Angle) = a.sumOf { v -> mean[v.ordinal].let { if (it.isNaN()) 0.0 else (180.0 - it) } }
        val left = bend(Angle.LEFT_KNEE, Angle.LEFT_HIP)
        val right = bend(Angle.RIGHT_KNEE, Angle.RIGHT_HIP)
        return when {
            left - right >= sideDiffDeg -> Side.LEFT
            right - left >= sideDiffDeg -> Side.RIGHT
            else -> null
        }
    }

    companion object {
        private const val MIN_VISIBLE_ANGLES = 4
        private val jointAngles = Angle.entries.filter { it != Angle.TORSO_LEAN }

        internal fun meanOf(range: IntRange, features: List<FeatureFrame>): FloatArray {
            val size = Angle.entries.size
            val sum = DoubleArray(size)
            val cnt = IntArray(size)
            for (k in range) for (a in 0 until size) {
                val v = features[k].angles[a]
                if (!v.isNaN()) { sum[a] += v.toDouble(); cnt[a]++ }
            }
            return FloatArray(size) { if (cnt[it] == 0) Float.NaN else (sum[it] / cnt[it]).toFloat() }
        }

        internal fun rmsDiff(a: FloatArray, b: FloatArray): Float {
            var sum = 0.0
            var cnt = 0
            for (i in a.indices) {
                if (a[i].isNaN() || b[i].isNaN()) continue
                val d = (a[i] - b[i]).toDouble()
                sum += d * d
                cnt++
            }
            return if (cnt == 0) 0f else sqrt(sum / cnt).toFloat()
        }
    }
}
