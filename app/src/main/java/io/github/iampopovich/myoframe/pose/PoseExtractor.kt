package io.github.iampopovich.myoframe.pose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.pose.analysis.Landmark
import io.github.iampopovich.myoframe.pose.analysis.PoseFrame
import io.github.iampopovich.myoframe.pose.analysis.PoseTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

/**
 * Video -> raw PoseTrack with MediaPipe Pose Landmarker in VIDEO mode (spec 4.5 steps 1-2).
 * Frames are decoded sequentially in small batches (getFramesAtIndex), every n-th frame is kept
 * to reach about [targetFps], scaled so the long side is at most [maxSide] px.
 */
@Singleton
class PoseExtractor @Inject constructor(@ApplicationContext private val context: Context) {

    suspend fun extract(
        uri: Uri,
        targetFps: Float = 15f,
        maxSide: Int = 960,
        onProgress: (Float) -> Unit = {},
    ): PoseTrack = withContext(Dispatchers.Default) {
        val retriever = MediaMetadataRetriever()
        val landmarker = createLandmarker()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?: error("No duration in video metadata")
            val frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull()
            val frames = if (frameCount != null && frameCount > 0) {
                extractByIndex(retriever, landmarker, frameCount, durationMs, targetFps, maxSide, onProgress)
            } else {
                // Some containers do not report a frame count: fall back to a seek per frame.
                extractByTime(retriever, landmarker, durationMs, targetFps, maxSide, onProgress)
            }
            PoseTrack(
                model = MODEL_NAME,
                fps = frames.fps,
                width = frames.width,
                height = frames.height,
                frames = frames.list,
            )
        } finally {
            landmarker.close()
            retriever.release()
        }
    }

    private class Extracted(val list: List<PoseFrame>, val width: Int, val height: Int, val fps: Float)

    private suspend fun extractByIndex(
        retriever: MediaMetadataRetriever,
        landmarker: PoseLandmarker,
        frameCount: Int,
        durationMs: Long,
        targetFps: Float,
        maxSide: Int,
        onProgress: (Float) -> Unit,
    ): Extracted {
        val sourceFps = frameCount * 1000f / durationMs
        val step = (sourceFps / targetFps).roundToInt().coerceAtLeast(1)
        val params = MediaMetadataRetriever.BitmapParams().apply { preferredConfig = Bitmap.Config.RGB_565 }
        val out = ArrayList<PoseFrame>(frameCount / step + 1)
        var width = 0
        var height = 0
        var index = 0
        while (index < frameCount) {
            coroutineContext.ensureActive()
            val count = minOf(BATCH, frameCount - index)
            // Sequential decode of a short run is much cheaper than a seek per frame.
            val batch = retriever.getFramesAtIndex(index, count, params)
            batch.forEachIndexed { k, bitmap ->
                val frameIndex = index + k
                if (frameIndex % step == 0) {
                    val timeMs = frameIndex.toLong() * durationMs / frameCount
                    if (width == 0) { width = bitmap.width; height = bitmap.height }
                    out += detect(landmarker, bitmap, timeMs, maxSide)
                }
                bitmap.recycle()
            }
            index += count
            onProgress(index.toFloat() / frameCount)
        }
        return Extracted(out, width, height, sourceFps / step)
    }

    private suspend fun extractByTime(
        retriever: MediaMetadataRetriever,
        landmarker: PoseLandmarker,
        durationMs: Long,
        targetFps: Float,
        maxSide: Int,
        onProgress: (Float) -> Unit,
    ): Extracted {
        val stepMs = (1000f / targetFps).toLong()
        val out = ArrayList<PoseFrame>()
        var width = 0
        var height = 0
        var t = 0L
        while (t < durationMs) {
            coroutineContext.ensureActive()
            val bitmap = retriever.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
            if (bitmap != null) {
                if (width == 0) { width = bitmap.width; height = bitmap.height }
                out += detect(landmarker, bitmap, t, maxSide)
                bitmap.recycle()
            }
            t += stepMs
            onProgress(t.toFloat() / durationMs)
        }
        return Extracted(out, width, height, targetFps)
    }

    private fun detect(landmarker: PoseLandmarker, source: Bitmap, timeMs: Long, maxSide: Int): PoseFrame {
        val input = toArgb(source, maxSide)
        val result = landmarker.detectForVideo(BitmapImageBuilder(input).build(), timeMs)
        input.recycle()
        val pose = result.landmarks().firstOrNull() ?: return PoseFrame(timeMs, null)
        return PoseFrame(timeMs, pose.map { lm ->
            Landmark(lm.x(), lm.y(), lm.z(), lm.visibility().orElse(0f))
        })
    }

    /** MediaPipe wants ARGB_8888; also downscale, the model input is 256 px anyway. */
    private fun toArgb(source: Bitmap, maxSide: Int): Bitmap {
        val scale = minOf(1f, maxSide.toFloat() / maxOf(source.width, source.height))
        val w = (source.width * scale).roundToInt()
        val h = (source.height * scale).roundToInt()
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            scale(scale, scale)
            drawBitmap(source, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    private fun createLandmarker(): PoseLandmarker {
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL_ASSET).build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(0.5f)
            .setMinPosePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .build()
        return PoseLandmarker.createFromOptions(context, options)
    }

    companion object {
        const val MODEL_NAME = "pose_landmarker_full"
        private const val MODEL_ASSET = "models/pose_landmarker_full.task"
        private const val BATCH = 8
    }
}