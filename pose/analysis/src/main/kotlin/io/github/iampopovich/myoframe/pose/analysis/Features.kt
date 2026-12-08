package io.github.iampopovich.myoframe.pose.analysis

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.sqrt

enum class Side { LEFT, RIGHT }

/**
 * Measured angles in degrees. Joint angles are the inner angle at the middle point (180 = straight).
 * TORSO_LEAN is the angle of the shoulder-midpoint to hip-midpoint line from vertical.
 */
enum class Angle(val side: Side?, val a: Int, val b: Int, val c: Int) {
    LEFT_KNEE(Side.LEFT, BlazePose.LEFT_HIP, BlazePose.LEFT_KNEE, BlazePose.LEFT_ANKLE),
    RIGHT_KNEE(Side.RIGHT, BlazePose.RIGHT_HIP, BlazePose.RIGHT_KNEE, BlazePose.RIGHT_ANKLE),
    LEFT_HIP(Side.LEFT, BlazePose.LEFT_SHOULDER, BlazePose.LEFT_HIP, BlazePose.LEFT_KNEE),
    RIGHT_HIP(Side.RIGHT, BlazePose.RIGHT_SHOULDER, BlazePose.RIGHT_HIP, BlazePose.RIGHT_KNEE),
    LEFT_ANKLE(Side.LEFT, BlazePose.LEFT_KNEE, BlazePose.LEFT_ANKLE, BlazePose.LEFT_FOOT_INDEX),
    RIGHT_ANKLE(Side.RIGHT, BlazePose.RIGHT_KNEE, BlazePose.RIGHT_ANKLE, BlazePose.RIGHT_FOOT_INDEX),
    LEFT_ELBOW(Side.LEFT, BlazePose.LEFT_SHOULDER, BlazePose.LEFT_ELBOW, BlazePose.LEFT_WRIST),
    RIGHT_ELBOW(Side.RIGHT, BlazePose.RIGHT_SHOULDER, BlazePose.RIGHT_ELBOW, BlazePose.RIGHT_WRIST),
    LEFT_SHOULDER(Side.LEFT, BlazePose.LEFT_HIP, BlazePose.LEFT_SHOULDER, BlazePose.LEFT_ELBOW),
    RIGHT_SHOULDER(Side.RIGHT, BlazePose.RIGHT_HIP, BlazePose.RIGHT_SHOULDER, BlazePose.RIGHT_ELBOW),
    TORSO_LEAN(null, -1, -1, -1),
}

/** Angles of one frame; NaN where the needed points are not visible. */
class FeatureFrame(val timeMs: Long, val angles: FloatArray) {
    operator fun get(angle: Angle): Float = angles[angle.ordinal]
}

object Features {
    /**
     * Computes all [Angle]s per frame in pixel space (normalized coordinates scaled by the frame
     * size), so a 90 degree knee on screen is 90 degrees here regardless of the aspect ratio.
     */
    fun compute(track: PoseTrack, minVisibility: Float = 0.5f): List<FeatureFrame> {
        val sx = track.width.toFloat()
        val sy = track.height.toFloat()
        return track.frames.map { frame ->
            val lms = frame.landmarks
            val values = FloatArray(Angle.entries.size) { Float.NaN }
            if (lms != null) {
                for (angle in Angle.entries) {
                    values[angle.ordinal] = if (angle == Angle.TORSO_LEAN) {
                        torsoLean(lms, sx, sy, minVisibility)
                    } else {
                        jointAngle(lms[angle.a], lms[angle.b], lms[angle.c], sx, sy, minVisibility)
                    }
                }
            }
            FeatureFrame(frame.timeMs, values)
        }
    }

    fun jointAngle(a: Landmark, b: Landmark, c: Landmark, sx: Float, sy: Float, minVisibility: Float = 0.5f): Float {
        if (a.visibility < minVisibility || b.visibility < minVisibility || c.visibility < minVisibility) {
            return Float.NaN
        }
        val v1x = (a.x - b.x) * sx
        val v1y = (a.y - b.y) * sy
        val v2x = (c.x - b.x) * sx
        val v2y = (c.y - b.y) * sy
        val n1 = sqrt(v1x * v1x + v1y * v1y)
        val n2 = sqrt(v2x * v2x + v2y * v2y)
        if (n1 < 1e-3f || n2 < 1e-3f) return Float.NaN
        val cos = ((v1x * v2x + v1y * v2y) / (n1 * n2)).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cos).toDouble()).toFloat()
    }

    private fun torsoLean(lms: List<Landmark>, sx: Float, sy: Float, minVisibility: Float): Float {
        val pts = listOf(BlazePose.LEFT_SHOULDER, BlazePose.RIGHT_SHOULDER, BlazePose.LEFT_HIP, BlazePose.RIGHT_HIP)
        if (pts.any { lms[it].visibility < minVisibility }) return Float.NaN
        val shX = (lms[BlazePose.LEFT_SHOULDER].x + lms[BlazePose.RIGHT_SHOULDER].x) / 2 * sx
        val shY = (lms[BlazePose.LEFT_SHOULDER].y + lms[BlazePose.RIGHT_SHOULDER].y) / 2 * sy
        val hipX = (lms[BlazePose.LEFT_HIP].x + lms[BlazePose.RIGHT_HIP].x) / 2 * sx
        val hipY = (lms[BlazePose.LEFT_HIP].y + lms[BlazePose.RIGHT_HIP].y) / 2 * sy
        // Image y grows downwards: an upright torso has the shoulders above (smaller y) the hips.
        val dx = shX - hipX
        val dy = hipY - shY
        return abs(Math.toDegrees(atan2(dx.toDouble(), dy.toDouble()))).toFloat()
    }
}
