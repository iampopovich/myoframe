package io.github.iampopovich.myoframe.pose.analysis

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Axis-aligned rectangle in source-frame pixels. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2
    val centerY: Float get() = (top + bottom) / 2
}

/**
 * Region-of-interest geometry for detecting a small athlete in a big frame. The pose model sees
 * a 256 px input: a person 300 px tall in a 1920 px frame shrinks to ~40 px and is lost or
 * confused with gym equipment. So we crop around the person (tracking) and, when lost, search
 * overlapping tiles. Pure geometry here; the Android side does the cropping and inference.
 */
object Roi {
    /** Points that define the body box and the detection score (face and hands left out). */
    private val BODY = intArrayOf(
        BlazePose.LEFT_SHOULDER, BlazePose.RIGHT_SHOULDER, BlazePose.LEFT_HIP, BlazePose.RIGHT_HIP,
        BlazePose.LEFT_KNEE, BlazePose.RIGHT_KNEE, BlazePose.LEFT_ANKLE, BlazePose.RIGHT_ANKLE,
    )

    /** Mean visibility of the main body points, 0..1: how sure the model is that a body is there. */
    fun score(landmarks: List<Landmark>): Float = BODY.map { landmarks[it].visibility }.average().toFloat()

    /**
     * Square crop around the visible body points of [landmarks] (normalized to the frame), with
     * margin [scale] so the next frame's motion stays inside. Kept inside the frame by shifting.
     */
    fun around(
        landmarks: List<Landmark>,
        width: Int,
        height: Int,
        scale: Float = 1.8f,
        minVisibility: Float = 0.5f,
        minSide: Float = 0.25f * min(width, height),
    ): Box? {
        val pts = (BlazePose.JOINTS + BlazePose.NOSE).map { landmarks[it] }.filter { it.visibility >= minVisibility }
        if (pts.size < 4) return null
        val l = pts.minOf { it.x } * width
        val r = pts.maxOf { it.x } * width
        val t = pts.minOf { it.y } * height
        val b = pts.maxOf { it.y } * height
        val side = max(max(r - l, b - t) * scale, minSide)
        return square((l + r) / 2, (t + b) / 2, side, width, height)
    }

    /** Full frame plus overlapping squares of half the short side (50 % overlap). */
    fun searchTiles(width: Int, height: Int): List<Box> {
        val tiles = mutableListOf(Box(0f, 0f, width.toFloat(), height.toFloat()))
        val side = min(width, height) / 2f
        val stride = side / 2
        var y = 0f
        while (y + side <= height + 0.5f) {
            var x = 0f
            while (x + side <= width + 0.5f) {
                tiles += Box(x, y, x + side, y + side)
                x += stride
            }
            y += stride
        }
        return tiles
    }

    /** Maps landmarks normalized to [crop] back to coordinates normalized to the whole frame. */
    fun toFrame(landmarks: List<Landmark>, crop: Box, width: Int, height: Int): List<Landmark> =
        landmarks.map {
            Landmark(
                x = (crop.left + it.x * crop.width) / width,
                y = (crop.top + it.y * crop.height) / height,
                z = it.z * crop.width / width,
                visibility = it.visibility,
            )
        }

    /**
     * Picks the best candidate of a tile search. Score is body visibility minus a penalty for
     * being far from where the person was last seen ([last]): a punching bag can look like a
     * body to the model, but the athlete does not teleport across the gym.
     */
    fun pick(candidates: List<List<Landmark>>, width: Int, height: Int, last: Box?): List<Landmark>? =
        candidates.maxByOrNull { lms ->
            val base = score(lms)
            if (last == null) base else {
                val box = around(lms, width, height, scale = 1f, minSide = 0f) ?: return@maxByOrNull base
                val d = hypot(box.centerX - last.centerX, box.centerY - last.centerY) / hypot(width.toFloat(), height.toFloat())
                base - DISTANCE_PENALTY * d
            }
        }

    private const val DISTANCE_PENALTY = 1.5f

    private fun square(cx: Float, cy: Float, side: Float, width: Int, height: Int): Box {
        val w = min(side, width.toFloat())
        val h = min(side, height.toFloat())
        val left = (cx - w / 2).coerceIn(0f, width - w)
        val top = (cy - h / 2).coerceIn(0f, height - h)
        return Box(left, top, left + w, top + h)
    }
}
