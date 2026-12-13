package io.github.iampopovich.myoframe.feature.wellbeing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.wellbeing.PromptBuilder
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity

@Composable
fun CheckInRoute(
    kind: String,
    sessionId: Long?,
    entryId: Long?,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CheckInViewModel = hiltViewModel<CheckInViewModel, CheckInViewModel.Factory>(
        key = "checkin-$kind-$sessionId-$entryId",
        creationCallback = { it.create(kind, sessionId, entryId) },
    ),
) {
    val entry by viewModel.entry.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    // An existing entry is shown only once it was read (no blank form flashing before the real values).
    if (!loaded) return
    CheckInScreen(
        entry = entry,
        editing = entryId != null,
        onUpdate = viewModel::update,
        onToggleTag = viewModel::toggleTag,
        onSave = { viewModel.save(onDone) },
        onDelete = { viewModel.delete(onDone) },
        onBack = onDone,
        modifier = modifier,
    )
}

/** Top app bar of a pushed screen: back arrow, title, optional actions (standard M3 TopAppBar). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BackHeader(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    androidx.compose.material3.TopAppBar(
        title = { Text(title, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } },
        actions = { actions() },
        // The shell Scaffold already pads pushed screens for the status bar.
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
    )
}

@Composable
fun kindTitle(kind: String): String = stringResource(
    when (kind) {
        MoodEntryEntity.KIND_MORNING -> R.string.wb_kind_morning
        MoodEntryEntity.KIND_PRE -> R.string.wb_kind_pre
        MoodEntryEntity.KIND_POST -> R.string.wb_kind_post
        else -> R.string.wb_kind_adhoc
    },
)

@Composable
fun tagLabel(tag: String): String = when (tag) {
    "low" -> stringResource(R.string.wb_tag_low)
    "apathy" -> stringResource(R.string.wb_tag_apathy)
    "uplifted" -> stringResource(R.string.wb_tag_uplifted)
    "calm" -> stringResource(R.string.wb_tag_calm)
    "anxious" -> stringResource(R.string.wb_tag_anxious)
    "irritated" -> stringResource(R.string.wb_tag_irritated)
    "focused" -> stringResource(R.string.wb_tag_focused)
    "scattered" -> stringResource(R.string.wb_tag_scattered)
    "energetic" -> stringResource(R.string.wb_tag_energetic)
    "drained" -> stringResource(R.string.wb_tag_drained)
    else -> tag
}

/**
 * The check-in form. Every field is optional. Morning shows the full set (sleep, Hooper,
 * cognitive load); before/after a workout only mood and energy plus tags and a note.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckInScreen(
    entry: MoodEntryEntity,
    editing: Boolean,
    onUpdate: ((MoodEntryEntity) -> MoodEntryEntity) -> Unit,
    onToggleTag: (String) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val full = entry.kind == MoodEntryEntity.KIND_MORNING || entry.kind == MoodEntryEntity.KIND_ADHOC
    var confirmDelete by remember { mutableStateOf(false) }
    var newTag by rememberSaveable { mutableStateOf("") }
    Column(modifier.fillMaxSize()) {
        BackHeader(kindTitle(entry.kind), onBack) {
            if (editing) TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.delete)) }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(stringResource(R.string.wb_all_optional), style = MaterialTheme.typography.bodySmall)
            OptionalSlider(stringResource(R.string.wb_mood), entry.mood, -3..3, { v -> onUpdate { it.copy(mood = v) } },
                lowHint = stringResource(R.string.wb_mood_low), highHint = stringResource(R.string.wb_mood_high), signed = true)
            OptionalSlider(stringResource(R.string.wb_energy), entry.energy, 1..5, { v -> onUpdate { it.copy(energy = v) } },
                lowHint = stringResource(R.string.wb_low), highHint = stringResource(R.string.wb_high))
            if (full) {
                OptionalSlider(stringResource(R.string.wb_calm), entry.calm, 1..5, { v -> onUpdate { it.copy(calm = v) } },
                    lowHint = stringResource(R.string.wb_calm_low), highHint = stringResource(R.string.wb_calm_high))
                OptionalSlider(stringResource(R.string.wb_stress), entry.stress, 1..5, { v -> onUpdate { it.copy(stress = v) } },
                    lowHint = stringResource(R.string.wb_low), highHint = stringResource(R.string.wb_high))
                OptionalSlider(stringResource(R.string.wb_motivation), entry.motivation, 1..5, { v -> onUpdate { it.copy(motivation = v) } },
                    lowHint = stringResource(R.string.wb_low), highHint = stringResource(R.string.wb_high))
                OptionalSlider(stringResource(R.string.wb_focus), entry.focus, 1..5, { v -> onUpdate { it.copy(focus = v) } },
                    lowHint = stringResource(R.string.wb_low), highHint = stringResource(R.string.wb_high))

                Text(stringResource(R.string.wb_cognitive_load), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("low" to R.string.wb_load_low, "mid" to R.string.wb_load_mid, "high" to R.string.wb_load_high).forEach { (id, label) ->
                        FilterChip(
                            selected = entry.cognitiveLoad == id,
                            onClick = { onUpdate { it.copy(cognitiveLoad = if (it.cognitiveLoad == id) null else id) } },
                            label = { Text(stringResource(label)) },
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(stringResource(R.string.wb_sleep), style = MaterialTheme.typography.titleSmall)
                var hours by rememberSaveable(entry.id) { mutableStateOf(entry.sleepH?.toString() ?: "") }
                OutlinedTextField(
                    hours,
                    { t -> hours = t; val h = t.replace(',', '.').toDoubleOrNull(); onUpdate { it.copy(sleepH = h?.takeIf { v -> v in 0.0..24.0 }) } },
                    Modifier.widthIn(max = 160.dp), singleLine = true,
                    label = { Text(stringResource(R.string.wb_sleep_hours)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OptionalSlider(stringResource(R.string.wb_sleep_quality), entry.sleepQ, 1..5, { v -> onUpdate { it.copy(sleepQ = v) } },
                    lowHint = stringResource(R.string.wb_bad), highHint = stringResource(R.string.wb_good))
                if (entry.kind == MoodEntryEntity.KIND_MORNING) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text(stringResource(R.string.wb_hooper), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.wb_hooper_hint), style = MaterialTheme.typography.bodySmall)
                    val good = stringResource(R.string.wb_hooper_good)
                    val bad = stringResource(R.string.wb_hooper_bad)
                    OptionalSlider(stringResource(R.string.wb_hooper_sleep), entry.hooperSleep, 1..7, { v -> onUpdate { it.copy(hooperSleep = v) } }, lowHint = good, highHint = bad)
                    OptionalSlider(stringResource(R.string.wb_hooper_stress), entry.hooperStress, 1..7, { v -> onUpdate { it.copy(hooperStress = v) } }, lowHint = good, highHint = bad)
                    OptionalSlider(stringResource(R.string.wb_hooper_fatigue), entry.hooperFatigue, 1..7, { v -> onUpdate { it.copy(hooperFatigue = v) } }, lowHint = good, highHint = bad)
                    OptionalSlider(stringResource(R.string.wb_hooper_doms), entry.hooperDoms, 1..7, { v -> onUpdate { it.copy(hooperDoms = v) } }, lowHint = good, highHint = bad)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.wb_tags), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (PromptBuilder.BUILTIN_TAGS + entry.tagList.filter { it !in PromptBuilder.BUILTIN_TAGS }).forEach { tag ->
                    FilterChip(selected = tag in entry.tagList, onClick = { onToggleTag(tag) }, label = { Text(tagLabel(tag)) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(newTag, { newTag = it }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.wb_own_tag)) })
                OutlinedButton(onClick = { onToggleTag(newTag.trim()); newTag = "" }, enabled = newTag.isNotBlank()) { Text(stringResource(R.string.wb_add)) }
            }
            OutlinedTextField(
                entry.note, { t -> onUpdate { it.copy(note = t) } }, Modifier.fillMaxWidth().padding(top = 8.dp),
                label = { Text(stringResource(R.string.wb_note)) }, minLines = 3,
                supportingText = { Text(stringResource(R.string.wb_note_hint)) },
            )
            Button(onClick = onSave, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)) { Text(stringResource(R.string.save)) }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.wb_delete_q)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
