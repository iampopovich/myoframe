package io.github.iampopovich.myoframe.pose

import android.graphics.Bitmap
import android.media.Image
import io.github.iampopovich.myoframe.pose.analysis.Box
import kotlin.math.roundToInt

/** A decoded video frame the pose tracker can take crops from (coordinates as displayed). */
interface CroppableFrame {
    val width: Int
    val height: Int

    /** ARGB_8888 bitmap of [box], scaled down so its long side is at most [maxSide]. */
    fun crop(box: Box, maxSide: Int): Bitmap
}

/** Frame already in a bitmap (fallback decode path). */
class BitmapFrame(private val bitmap: Bitmap) : CroppableFrame {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height

    override fun crop(box: Box, maxSide: Int): Bitmap {
        val left = box.left.roundToInt().coerceIn(0, width - 1)
        val top = box.top.roundToInt().coerceIn(0, height - 1)
        val w = box.width.roundToInt().coerceIn(1, width - left)
        val h = box.height.roundToInt().coerceIn(1, height - top)
        val cut = Bitmap.createBitmap(bitmap, left, top, w, h)
        val s = minOf(1f, maxSide.toFloat() / maxOf(w, h))
        if (s >= 1f) return if (cut.config == Bitmap.Config.ARGB_8888) cut else cut.copy(Bitmap.Config.ARGB_8888, false)
        val out = Bitmap.createScaledBitmap(cut, (w * s).roundToInt().coerceAtLeast(1), (h * s).roundToInt().coerceAtLeast(1), true)
        if (cut !== bitmap) cut.recycle()
        return out
    }
}

/**
 * YUV_420_888 decoder output. A crop is converted straight from YUV with nearest-neighbour
 * sampling, applying the container rotation, so only the pixels the model will see are touched.
 */
class YuvFrame(private val image: Image, private val rotation: Int, val timeUs: Long) : CroppableFrame {
    // Bulk copy of the Y, U, V planes, made once per frame on the first crop: per-pixel
    // ByteBuffer.get() is several times slower than array access.
    private val planeBytes: Array<ByteArray> by lazy {
        image.planes.map { pl ->
            val b = pl.buffer.duplicate().apply { rewind() }
            ByteArray(b.remaining()).also { b.get(it) }
        }.toTypedArray()
    }

    private val crop = image.cropRect
    private val codedW = crop.width()
    private val codedH = crop.height()
    private val swap = rotation == 90 || rotation == 270

    override val width: Int get() = if (swap) codedH else codedW
    override val height: Int get() = if (swap) codedW else codedH

    override fun crop(box: Box, maxSide: Int): Bitmap {
        val s = minOf(1f, maxSide.toFloat() / maxOf(box.width, box.height))
        val outW = (box.width * s).roundToInt().coerceAtLeast(1)
        val outH = (box.height * s).roundToInt().coerceAtLeast(1)
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val yBuf = planeBytes[0]
        val uBuf = planeBytes[1]
        val vBuf = planeBytes[2]
        val yRow = yPlane.rowStride
        val yPix = yPlane.pixelStride
        val uvRow = uPlane.rowStride
        val uvPix = uPlane.pixelStride
        val pixels = IntArray(outW * outH)
        val inv = 1f / s
        for (v in 0 until outH) {
            val dy = (box.top + (v + 0.5f) * inv).toInt().coerceIn(0, height - 1)
            for (u in 0 until outW) {
                val dx = (box.left + (u + 0.5f) * inv).toInt().coerceIn(0, width - 1)
                // Display -> coded coordinates (inverse of the clockwise container rotation).
                val x: Int
                val y: Int
                when (rotation) {
                    90 -> { x = dy; y = codedH - 1 - dx }
                    180 -> { x = codedW - 1 - dx; y = codedH - 1 - dy }
                    270 -> { x = codedW - 1 - dy; y = dx }
                    else -> { x = dx; y = dy }
                }
                val cx = crop.left + x
                val cy = crop.top + y
                val yy = (yBuf[cy * yRow + cx * yPix].toInt() and 0xFF) - 16
                val uvIndex = (cy shr 1) * uvRow + (cx shr 1) * uvPix
                val cb = (uBuf[uvIndex].toInt() and 0xFF) - 128
                val cr = (vBuf[uvIndex].toInt() and 0xFF) - 128
                // BT.601 limited range, fixed point (x1024).
                val c = 1192 * maxOf(yy, 0)
                val r = ((c + 1634 * cr) shr 10).coerceIn(0, 255)
                val g = ((c - 833 * cr - 400 * cb) shr 10).coerceIn(0, 255)
                val b = ((c + 2066 * cb) shr 10).coerceIn(0, 255)
                pixels[v * outW + u] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
    }
}
