package io.github.iampopovich.myoframe.feature.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.memory.MemoryUpdater
import io.github.iampopovich.aikit.ui.AiMemoryScreen
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.feature.wellbeing.BackHeader
import io.github.iampopovich.myoframe.wellbeing.data.AthleteProfileEntity
import io.github.iampopovich.myoframe.wellbeing.data.ProfileRepository
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(private val repo: ProfileRepository) : ViewModel() {
    suspend fun load(): AthleteProfileEntity = repo.get()
    fun save(p: AthleteProfileEntity, then: () -> Unit) = viewModelScope.launch { repo.save(p); then() }
}

/**
 * Athlete profile: what the user wants the assistant to know (goals, injuries/limitations, preferences,
 * equipment, anything else). Free text, sent as typed together with the user's data.
 */
@Composable
fun ProfileRoute(onBack: () -> Unit, viewModel: ProfileViewModel = hiltViewModel()) {
    var loaded by rememberSaveable { mutableStateOf(false) }
    var goals by rememberSaveable { mutableStateOf("") }
    var injuries by rememberSaveable { mutableStateOf("") }
    var preferences by rememberSaveable { mutableStateOf("") }
    var equipment by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (!loaded) {
            val p = viewModel.load()
            goals = p.goals; injuries = p.injuries; preferences = p.preferences; equipment = p.equipment; notes = p.notes
            loaded = true
        }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        BackHeader(stringResource(R.string.profile_title), onBack)
        if (!loaded) return@Column
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.profile_hint), style = MaterialTheme.typography.bodyMedium)
            Field(goals, { goals = it }, R.string.profile_goals, R.string.profile_goals_hint)
            Field(injuries, { injuries = it }, R.string.profile_injuries, R.string.profile_injuries_hint)
            Field(preferences, { preferences = it }, R.string.profile_preferences, R.string.profile_preferences_hint)
            Field(equipment, { equipment = it }, R.string.profile_equipment, R.string.profile_equipment_hint)
            Field(notes, { notes = it }, R.string.profile_notes, null)
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.End) {
                Button(onClick = {
                    viewModel.save(AthleteProfileEntity(goals = goals, injuries = injuries, preferences = preferences, equipment = equipment, notes = notes), onBack)
                }) { Text(stringResource(R.string.save)) }
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: Int, hint: Int?) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        supportingText = hint?.let { { Text(stringResource(it)) } },
        minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
}

@HiltViewModel
class MemoryViewModel @Inject constructor(val kit: AiKit, val updater: MemoryUpdater) : ViewModel()

/** aikit's "What the assistant remembers" screen. */
@Composable
fun MemoryRoute(onBack: () -> Unit, viewModel: MemoryViewModel = hiltViewModel()) {
    AiMemoryScreen(kit = viewModel.kit, onBack = onBack, updater = viewModel.updater, intro = stringResource(R.string.memory_intro))
}
