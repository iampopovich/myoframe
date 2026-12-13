package io.github.iampopovich.myoframe.feature.wellbeing

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.catalog.search.LibraryIndex
import io.github.iampopovich.myoframe.wellbeing.PromptBuilder
import io.github.iampopovich.myoframe.wellbeing.PromptSections
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

data class PromptUiState(
    val days: Int = 30,
    val sections: PromptSections = PromptSections(),
    val instruction: String = "",
    val text: String = "",
    val building: Boolean = true,
)

/**
 * The only way wellbeing data leaves the app (spec 4.10): pick a period and sections, edit the
 * instruction, read the full text, then copy or share it. The user's instruction is remembered.
 */
@HiltViewModel
class PromptViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: WellbeingRepository,
    private val index: LibraryIndex,
) : ViewModel() {
    private val prefs = context.getSharedPreferences("wellbeing", Context.MODE_PRIVATE)
    private val defaultInstruction = context.getString(R.string.wb_prompt_default)

    private val _state = MutableStateFlow(PromptUiState(instruction = prefs.getString(KEY_INSTRUCTION, null) ?: defaultInstruction))
    val state: StateFlow<PromptUiState> = _state.asStateFlow()
    private var job: Job? = null

    init { rebuild() }

    fun setDays(d: Int) { _state.update { it.copy(days = d) }; rebuild() }
    fun setSections(s: PromptSections) { _state.update { it.copy(sections = s) }; rebuild() }
    fun setInstruction(t: String) {
        _state.update { it.copy(instruction = t) }
        prefs.edit().putString(KEY_INSTRUCTION, t).apply()
        rebuild()
    }
    fun resetInstruction() = setInstruction(defaultInstruction)

    fun saveAnswer(provider: String, answer: String) = viewModelScope.launch {
        repo.saveReport(provider.ifBlank { "chat" }, _state.value.text, answer)
    }

    private fun rebuild() {
        job?.cancel()
        _state.update { it.copy(building = true) }
        job = viewModelScope.launch {
            val s = _state.value
            val zone = ZoneId.systemDefault()
            val to = LocalDate.now()
            val from = to.minusDays(s.days.toLong() - 1)
            val text = withContext(Dispatchers.Default) {
                val names = index.get().exercises.associate { it.id to it.name["en"] }
                val data = repo.since(from.atStartOfDay(zone).toInstant().toEpochMilli())
                PromptBuilder.build(s.instruction, from, to, data, s.sections, { names[it] ?: it }, zone)
            }
            _state.update { it.copy(text = text, building = false) }
        }
    }

    private companion object {
        const val KEY_INSTRUCTION = "instruction"
    }
}
