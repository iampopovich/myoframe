package io.github.iampopovich.myoframe.feature.settings

import android.content.Context
import android.net.Uri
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
    private val export: DataExport,
) : ViewModel() {
    val connection: StateFlow<LlmSettings?> = kit.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val wellbeingInExport: StateFlow<Boolean> = settings.wellbeingInExport

    fun setWellbeingInExport(on: Boolean) = settings.setWellbeingInExport(on)

    /** Writes the JSON export to a file the user chose (Storage Access Framework). */
    fun exportTo(uri: Uri, then: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = runCatching {
            val json = export.json()
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.use { it.write(json.toByteArray()) } }
        }.isSuccess
        then(ok)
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
