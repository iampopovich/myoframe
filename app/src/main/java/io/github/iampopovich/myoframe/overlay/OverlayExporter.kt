package io.github.iampopovich.myoframe.overlay

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import android.graphics.Matrix
import androidx.media3.common.Effect
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Exports the video with the pose overlay burned in (spec 4.6): Media3 Transformer, one
 * [BitmapOverlay] redrawn by [OverlayRenderer] for every frame. Audio is kept. The result goes
 * to Movies/Myoframe in the gallery (API 29+) or to the app's Movies folder on Android 9.
 */
@Singleton
@UnstableApi
class OverlayExporter @Inject constructor(@ApplicationContext private val context: Context) {
    sealed interface State {
        data object Idle : State
        data class Running(val progress: Float) : State
        data class Done(val uri: Uri) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null

    fun export(video: Uri, scene: OverlayScene, format: ExportFormat = ExportFormat.ORIGINAL) = main.post {
        if (_state.value is State.Running) return@post
        _state.value = State.Running(0f)
        val out = File(context.cacheDir, "export_${System.currentTimeMillis()}.mp4")
        val renderer = OverlayRenderer(scene, solid = format == ExportFormat.GREEN_SCREEN)
        val plan = format.aspect?.let { Reframe.plan(scene.track, it) }
        val viewport = android.graphics.RectF()
        val w = scene.track.width.coerceAtLeast(2)
        val h = scene.track.height.coerceAtLeast(2)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // Same pixel size as the frame: Media3 draws the overlay full-frame then.
        val overlay = object : BitmapOverlay() {
            override fun getBitmap(presentationTimeUs: Long): Bitmap {
                // Green screen: an opaque key colour covers the video, only the overlay stays.
                bitmap.eraseColor(if (format == ExportFormat.GREEN_SCREEN) KEY_GREEN else Color.TRANSPARENT)
                val ms = presentationTimeUs / 1000
                val vp = plan?.let { p ->
                    val (cx, cy) = p.center(ms)
                    val px = (cx + 1) / 2 * w; val py = (1 - cy) / 2 * h
                    val hw = p.halfW * w / 2; val hh = p.halfH * h / 2
                    viewport.apply { set(px - hw, py - hh, px + hw, py + hh) }
                }
                renderer.draw(canvas, w, h, ms, vp)
                return bitmap
            }
        }
        val effects = mutableListOf<Effect>(OverlayEffect(listOf<TextureOverlay>(overlay)))
        if (plan != null) {
            val aspect = format.aspect!!
            // Overlay first (it matches the source frame), then the virtual camera: move the
            // athlete to the centre and zoom, then crop to the output aspect.
            val m = Matrix()
            effects += MatrixTransformation { us ->
                val (cx, cy) = plan.center(us / 1000)
                m.reset()
                m.postTranslate(-cx, -cy)
                m.postScale(plan.zoom, plan.zoom)
                m
            }
            val (ow, oh) = if (aspect < 1f) 1080 to 1920 else 1920 to 1080
            effects += Presentation.createForWidthAndHeight(ow, oh, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)
        }
        val item = EditedMediaItem.Builder(MediaItem.fromUri(video))
            .setRemoveAudio(format == ExportFormat.GREEN_SCREEN)
            .setEffects(Effects(emptyList(), effects))
            .build()
        val t = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    transformer = null
                    _state.value = runCatching { State.Done(publish(out, format)) }
                        .getOrElse { State.Failed(it.message ?: it.javaClass.simpleName) }
                    out.delete()
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    transformer = null
                    out.delete()
                    _state.value = State.Failed(exportException.message ?: "export failed")
                }
            })
            .build()
        transformer = t
        t.start(item, out.absolutePath)
        pollProgress()
    }

    private companion object {
        val KEY_GREEN = Color.rgb(0, 255, 0)
    }

    fun cancel() = main.post {
        transformer?.cancel()
        transformer = null
        _state.value = State.Idle
    }

    fun dismiss() { if (_state.value !is State.Running) _state.value = State.Idle }

    private fun pollProgress() {
        val t = transformer ?: return
        val holder = ProgressHolder()
        if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) _state.value = State.Running(holder.progress / 100f)
        main.postDelayed(::pollProgress, 300)
    }

    private fun publish(file: File, format: ExportFormat): Uri {
        val name = "myoframe_" + (if (format == ExportFormat.GREEN_SCREEN) "overlay_" else "") + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Myoframe")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("gallery refused the file")
            resolver.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "").apply { mkdirs() }
        val dest = File(dir, name)
        file.copyTo(dest, overwrite = true)
        return Uri.fromFile(dest)
    }
}
