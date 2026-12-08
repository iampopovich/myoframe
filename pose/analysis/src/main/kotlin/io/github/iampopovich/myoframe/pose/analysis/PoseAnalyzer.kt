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
) {
    fun analyze(track: PoseTrack): PoseAnalysis {
        val smoothed = smoother.smooth(track)
        val features = Features.compute(smoothed)
        return PoseAnalysis(track, smoothed, features, holdSegmenter.segment(features))
    }
}
