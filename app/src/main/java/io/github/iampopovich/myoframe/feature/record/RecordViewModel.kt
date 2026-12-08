package io.github.iampopovich.myoframe.feature.record

import android.content.Context
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.di.ApplicationScope
import io.github.iampopovich.myoframe.tracker.data.TrackerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class RecordViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val appScope: CoroutineScope,
    private val repo: TrackerRepository,
) : ViewModel() {
    /** New file in app-specific storage: videos never leave the app unless exported (spec 9). */
    fun newFile(): File = File(context.filesDir, "videos").apply { mkdirs() }.let { File(it, "set_${System.currentTimeMillis()}.mp4") }

    /** Saved in the app scope: the screen closes right after recording stops. */
    fun saved(file: File, sessionId: Long?, exerciseId: String?, durationMs: Long) {
        appScope.launch { repo.addRecording(file.absolutePath, sessionId, exerciseId, durationMs) }
    }
}
