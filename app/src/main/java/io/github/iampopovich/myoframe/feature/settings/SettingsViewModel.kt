package io.github.iampopovich.myoframe.feature.settings

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.core.LlmSettings
import io.github.iampopovich.myoframe.crash.CrashLog
import io.github.iampopovich.myoframe.settings.AppSettings
import io.github.iampopovich.myoframe.settings.DataExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val kit: AiKit,
    private val settings: AppSettings,
    private val dataExport: DataExport,
) : ViewModel() {
    val connection: StateFlow<LlmSettings?> = kit.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val wellbeingInExport: StateFlow<Boolean> = settings.wellbeingInExport

    fun setWellbeingInExport(on: Boolean) = settings.setWellbeingInExport(on)

    enum class ExportState { Idle, Running, Done, Failed }

    private val _export = MutableStateFlow(ExportState.Idle)
    /** Running = progress + Cancel in the Data section; Done/Failed are shown once, then [exportShown]. */
    val export: StateFlow<ExportState> = _export.asStateFlow()
    private var exportJob: Job? = null

    /**
     * Writes the JSON export to a file the user chose (Storage Access Framework). Cancel stops it and deletes
     * the half-written file; nothing is restarted.
     */
    fun exportTo(uri: Uri) {
        if (_export.value == ExportState.Running) return
        _export.value = ExportState.Running
        exportJob = viewModelScope.launch {
            try {
                val json = dataExport.json()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
                        val bytes = json.toByteArray()
                        var at = 0
                        while (at < bytes.size) {
                            ensureActive()
                            val n = minOf(CHUNK, bytes.size - at)
                            out.write(bytes, at, n)
                            at += n
                        }
                    }
                }
                _export.value = ExportState.Done
            } catch (e: CancellationException) {
                withContext(NonCancellable + Dispatchers.IO) { runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) } }
                _export.value = ExportState.Idle
                throw e
            } catch (e: Exception) {
                _export.value = ExportState.Failed
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
    }

    fun exportShown() {
        if (_export.value != ExportState.Running) _export.value = ExportState.Idle
    }

    private companion object {
        const val CHUNK = 64 * 1024
    }
}

data class CrashEntry(val file: File, val title: String, val text: String)

/** Local crash log of Help & feedback. */
@HiltViewModel
class CrashLogViewModel @Inject constructor(@ApplicationContext private val context: Context) : ViewModel() {
    private val _crashes = MutableStateFlow<List<CrashEntry>>(emptyList())
    val crashes: StateFlow<List<CrashEntry>> = _crashes.asStateFlow()

    init { refresh() }

    fun refresh() = viewModelScope.launch {
        _crashes.value = withContext(Dispatchers.IO) {
            CrashLog.list(context).map { f ->
                val text = f.readText()
                // Title: the exception line (first line of the trace after the header).
                val title = text.lines().dropWhile { it.isNotBlank() }.firstOrNull { it.isNotBlank() } ?: f.name
                CrashEntry(f, title, text)
            }
        }
    }

    fun clear() = viewModelScope.launch {
        withContext(Dispatchers.IO) { CrashLog.clear(context) }
        refresh()
    }

    /** All logs as one text file chosen by the user (Storage Access Framework). */
    fun saveAll(uri: Uri, then: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri)!!.use { out ->
                    out.write(_crashes.value.joinToString("\n\n========\n\n") { it.text }.toByteArray())
                }
            }.isSuccess
        }
        then(ok)
    }
}
