package io.github.iampopovich.myoframe.feature.wellbeing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Edits one wellbeing entry: a new one of [kind] (optionally tied to a session) or [entryId]. */
@HiltViewModel(assistedFactory = CheckInViewModel.Factory::class)
class CheckInViewModel @AssistedInject constructor(
    private val repo: WellbeingRepository,
    @Assisted("kind") kind: String,
    @Assisted("session") sessionId: Long?,
    @Assisted("entry") entryId: Long?,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(@Assisted("kind") kind: String, @Assisted("session") sessionId: Long?, @Assisted("entry") entryId: Long?): CheckInViewModel
    }

    private val _entry = MutableStateFlow(MoodEntryEntity(at = System.currentTimeMillis(), kind = kind, sessionId = sessionId))
    val entry: StateFlow<MoodEntryEntity> = _entry.asStateFlow()

    /** False while an existing entry is being read: the form is not shown, so nothing can be typed over it. */
    private val _loaded = MutableStateFlow(entryId == null)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    init {
        if (entryId != null) viewModelScope.launch {
            repo.entry(entryId)?.let { _entry.value = it }
            _loaded.value = true
        }
    }

    fun update(f: (MoodEntryEntity) -> MoodEntryEntity) = _entry.update(f)

    fun toggleTag(tag: String) = _entry.update { e ->
        val list = e.tagList
        e.copy(tags = (if (tag in list) list - tag else list + tag).joinToString("\n"))
    }

    fun save(then: () -> Unit) = viewModelScope.launch { if (_loaded.value) repo.save(_entry.value); then() }
    fun delete(then: () -> Unit) = viewModelScope.launch { if (_entry.value.id != 0L) repo.delete(_entry.value); then() }
}
