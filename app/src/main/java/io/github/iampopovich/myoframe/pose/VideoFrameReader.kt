package io.github.iampopovich.myoframe.pose

import android.content.Context
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Sequential hardware decode of a video track with MediaCodec, handing out YUV frames.
 * Unlike MediaMetadataRetriever.getFramesAtIndex it does not convert every decoded frame to a
 * full-size ARGB bitmap: on a Redmi Note 9 that conversion alone took 3.5 min per minute of video.
 * The caller converts only what it needs (a small crop of the kept frames, see [YuvFrame]).
 */
class VideoFrameReader(private val context: Context, private val uri: Uri) {

    class Info(val durationUs: Long, val rotation: Int, val frameRate: Float?)

    /**
     * Decodes the first video track. [wanted] decides by presentation time whether a frame is
     * needed; for those [onFrame] gets a [YuvFrame] valid only during the call.
     */
    suspend fun read(wanted: (timeUs: Long) -> Boolean, onFrame: suspend (YuvFrame) -> Unit): Info {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("No video track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) format.getInteger(MediaFormat.KEY_ROTATION) else 0
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            // getNumber() needs API 29; the frame rate is stored either as an int or a float.
            val frameRate = if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }
                    .getOrElse { runCatching { format.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrNull() }
            } else null

            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                currentCoroutineContext().ensureActive()
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (outIndex >= 0) {
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    if (info.size > 0 && wanted(info.presentationTimeUs)) {
                        val image: Image? = codec.getOutputImage(outIndex)
                        if (image != null) {
                            onFrame(YuvFrame(image, rotation, info.presentationTimeUs))
                            image.close()
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                }
            }
            return Info(durationUs, rotation, frameRate)
        } finally {
            codec?.run { runCatching { stop() }; release() }
            extractor.release()
        }
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
    }
}
