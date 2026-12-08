package io.github.iampopovich.myoframe.pose.analysis

/** One MediaPipe landmark. x and y are normalized to the image (0..1), z is relative depth. */
data class Landmark(val x: Float, val y: Float, val z: Float, val visibility: Float)

/** Landmarks of one analysed frame; [landmarks] is null when no person was found. */
data class PoseFrame(val timeMs: Long, val landmarks: List<Landmark>?)

/**
 * Pose of a whole video. [width] and [height] are the source frame size in pixels: they are
 * needed to measure angles in real proportions (normalized x and y have different scales).
 */
data class PoseTrack(
    val model: String,
    val fps: Float,
    val width: Int,
    val height: Int,
    val frames: List<PoseFrame>,
) {
    val durationMs: Long get() = frames.lastOrNull()?.timeMs ?: 0L
}
