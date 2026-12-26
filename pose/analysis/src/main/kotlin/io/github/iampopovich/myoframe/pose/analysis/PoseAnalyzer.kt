package io.github.iampopovich.myoframe.pose.analysis

/** Result of the analysis pipeline for one video (spec 7.3, without the spec engine yet). */
class PoseAnalysis(
    val raw: PoseTrack,
    val smoothed: PoseTrack,
    val features: List<FeatureFrame>,
    val holds: List<Hold>,
) {
    /** Share of analysed frames where a person was found, 0..1. */
    val detectionRate: Float
        get() = if (raw.frames.isEmpty()) 0f else raw.frames.count { it.landmarks != null }.toFloat() / raw.frames.size
}

class PoseAnalyzer(
    private val smoother: Smoother = Smoother(),
    private val holdSegmenter: HoldSegmenter = HoldSegmenter(),
    /** For hops (2-3 a second): the smoothing of slow movement removes more than half of their height. */
    private val fastSmoother: Smoother = Smoother(minCutoff = 4.0),
) {
    fun analyze(track: PoseTrack): PoseAnalysis {
        val smoothed = smoother.smooth(track)
        val fast = Features.compute(fastSmoother.smooth(track))
        val features = Features.compute(smoothed).onEachIndexed { i, f ->
            f.angles[Angle.HIP_LIFT.ordinal] = fast[i][Angle.HIP_LIFT]
        }
        return PoseAnalysis(track, smoothed, features, holdSegmenter.segment(features))
    }
}
