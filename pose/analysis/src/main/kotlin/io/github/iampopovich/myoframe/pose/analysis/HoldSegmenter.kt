package io.github.iampopovich.myoframe.pose.analysis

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
 * least [minHoldMs].
 *
 * Stillness is measured as the spread of each angle in a sliding window ([windowMs]) after a short
 * median filter, not as frame-to-frame speed: on a phone video the athlete is often ~300 px tall,
 * a shin is ~70 px, and a few pixels of landmark jitter already give 40 deg/s of fake speed.
 * The frame is still when the [motionRank]-th largest spread is at most [maxStdDeg] (with
 * hysteresis up to [releaseStdDeg] once a hold has started): a real
 * movement moves several angles together (knee and hip, shoulder and elbow), noise does not.
 * A hold is also split when the posture drifts more than [maxDriftDeg] (RMS over angles) from
 * where it started: one long still run may contain two positions joined by a slow transition.
 */
class HoldSegmenter(
    private val minHoldMs: Long = 2000,
    private val windowMs: Long = 1000,
    private val maxStdDeg: Float = 10f,
    private val releaseStdDeg: Float = 16f,
    private val motionRank: Int = 3,
    private val maxDriftDeg: Float = 30f,
    private val mergeGapMs: Long = 400,
    private val sideDiffDeg: Float = 25f,
) {
    fun segment(features: List<FeatureFrame>): List<Hold> {
        if (features.size < 2) return emptyList()
        val motion = motion(features)
        // Hysteresis: a hold starts below maxStdDeg but survives small adjustments up to
        // releaseStdDeg (re-gripping the foot in a quad stretch is not the end of the stretch).
        val still = BooleanArray(features.size)
        var holding = false
        for (k in motion.indices) {
            holding = if (holding) motion[k] <= releaseStdDeg else motion[k] <= maxStdDeg
            still[k] = holding
        }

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
            .mapNotNull { trimToPosture(it, features) }
            .filter { features[it.last].timeMs - features[it.first].timeMs >= minHoldMs }
            .map { toHold(it, features) }
    }

    /** Per frame: the [motionRank]-th largest windowed standard deviation over [motionAngles]. */
    internal fun motion(features: List<FeatureFrame>): FloatArray {
        val n = features.size
        val times = LongArray(n) { features[it].timeMs }
        val series = motionAngles.map { a -> medianFilter(FloatArray(n) { features[it][a] }) }
        val half = windowMs / 2
        val out = FloatArray(n) { Float.POSITIVE_INFINITY }
        var lo = 0
        var hi = 0
        for (k in 0 until n) {
            while (times[k] - times[lo] > half) lo++
            while (hi + 1 < n && times[hi + 1] - times[k] <= half) hi++
            val window = hi - lo + 1
            val stds = series.mapNotNull { v -> std(v, lo, hi, minCount = (window * MIN_SAMPLE_SHARE).toInt().coerceAtLeast(3)) }
            // Need several visible angles to judge a pose; one visible elbow is not a pose.
            if (stds.size >= maxOf(motionRank, MIN_VISIBLE_ANGLES)) {
                out[k] = stds.sortedDescending()[motionRank - 1]
            }
        }
        return out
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

    /**
     * Drops frames at both ends that are far from the hold's core posture (middle half): a slow
     * transition passes the stillness test, so a drift split leaves half of it on each side.
     */
    private fun trimToPosture(range: IntRange, features: List<FeatureFrame>): IntRange? {
        if (range.count() < 4) return range
        val q = range.count() / 4
        val core = meanOf((range.first + q)..(range.last - q), features)
        val limit = maxDriftDeg * 2 / 3
        var s = range.first
        var e = range.last
        while (s < e && rmsDiff(core, features[s].angles) > limit) s++
        while (e > s && rmsDiff(core, features[e].angles) > limit) e--
        return if (e > s) s..e else null
    }

    private fun refFrames(features: List<FeatureFrame>, start: Int): Int {
        var k = start
        while (k + 1 < features.size && features[k + 1].timeMs - features[start].timeMs <= 500) k++
        return k - start
    }

    private fun toHold(range: IntRange, features: List<FeatureFrame>): Hold {
        // Posture from the core of the hold: its edges blend into the movement before and after.
        val half = windowMs / 2
        val start = features[range.first].timeMs + half
        val end = features[range.last].timeMs - half
        val core = range.filter { features[it].timeMs in start..end }
        val mean = meanOf(if (core.size >= 3) core.first()..core.last() else range, features)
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
        private const val MIN_VISIBLE_ANGLES = 3
        private const val MIN_SAMPLE_SHARE = 0.6f
        private const val MEDIAN_RADIUS = 2

        /** Ankles are left out: the foot points are the noisiest and add nothing to "is it still". */
        private val motionAngles = listOf(
            Angle.LEFT_KNEE, Angle.RIGHT_KNEE, Angle.LEFT_HIP, Angle.RIGHT_HIP,
            Angle.LEFT_ELBOW, Angle.RIGHT_ELBOW, Angle.LEFT_SHOULDER, Angle.RIGHT_SHOULDER,
        )

        /** Median over +-[MEDIAN_RADIUS] frames, ignoring NaN; NaN if too few values. */
        private fun medianFilter(v: FloatArray): FloatArray {
            val buf = FloatArray(2 * MEDIAN_RADIUS + 1)
            return FloatArray(v.size) { i ->
                var c = 0
                for (j in maxOf(0, i - MEDIAN_RADIUS)..minOf(v.lastIndex, i + MEDIAN_RADIUS)) {
                    if (!v[j].isNaN()) buf[c++] = v[j]
                }
                if (c <= MEDIAN_RADIUS || v[i].isNaN()) Float.NaN else buf.copyOf(c).sorted()[c / 2]
            }
        }

        private fun std(v: FloatArray, from: Int, to: Int, minCount: Int): Float? {
            var sum = 0.0
            var sq = 0.0
            var c = 0
            for (j in from..to) {
                val x = v[j]
                if (x.isNaN()) continue
                sum += x; sq += x.toDouble() * x; c++
            }
            if (c < minCount) return null
            val mean = sum / c
            return kotlin.math.sqrt(maxOf(0.0, sq / c - mean * mean)).toFloat()
        }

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

        private val segmentationIdx = Angle.SEGMENTATION.map { it.ordinal }.toIntArray()

        /** RMS difference over [Angle.SEGMENTATION] (degrees only, the set the tuning was done on). */
        internal fun rmsDiff(a: FloatArray, b: FloatArray): Float {
            var sum = 0.0
            var cnt = 0
            for (i in segmentationIdx) {
                if (a[i].isNaN() || b[i].isNaN()) continue
                val d = (a[i] - b[i]).toDouble()
                sum += d * d
                cnt++
            }
            return if (cnt == 0) 0f else sqrt(sum / cnt).toFloat()
        }
    }
}