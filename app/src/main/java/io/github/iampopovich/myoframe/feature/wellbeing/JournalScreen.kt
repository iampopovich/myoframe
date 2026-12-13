package io.github.iampopovich.myoframe.feature.wellbeing

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.wellbeing.data.LlmReportEntity
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import io.github.iampopovich.myoframe.wellbeing.data.ReactionTestEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingCheckEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

/** One row of the journal: any record type, newest first. */
sealed interface JournalItem {
    val at: Long
    data class Entry(val e: MoodEntryEntity) : JournalItem { override val at get() = e.at }
    data class Check(val c: WellbeingCheckEntity) : JournalItem { override val at get() = c.at }
    data class Reaction(val r: ReactionTestEntity) : JournalItem { override val at get() = r.at }
    data class Report(val r: LlmReportEntity) : JournalItem { override val at get() = r.at }
}

@HiltViewModel
class JournalViewModel @Inject constructor(private val repo: WellbeingRepository) : ViewModel() {
    val items: StateFlow<List<JournalItem>> = combine(repo.entries, repo.checks, repo.reactions, repo.reports) { e, c, r, rep ->
        (e.map(JournalItem::Entry) + c.map(JournalItem::Check) + r.map(JournalItem::Reaction) + rep.map(JournalItem::Report))
            .sortedByDescending { it.at }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(item: JournalItem) = viewModelScope.launch {
        when (item) {
            is JournalItem.Entry -> repo.delete(item.e)
            is JournalItem.Check -> repo.delete(item.c)
            is JournalItem.Reaction -> repo.delete(item.r)
            is JournalItem.Report -> repo.delete(item.r)
        }
    }
}

fun formatAt(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))

/**
 * The wellbeing journal: the user's own records exactly as entered, plus entry points to new
 * records and to the LLM prompt. No charts or conclusions here by design (spec 4.10).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JournalRoute(
    onNew: (String) -> Unit,
    onEdit: (Long) -> Unit,
    onWho5: () -> Unit,
    onReaction: () -> Unit,
    onPrompt: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: JournalViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<JournalItem?>(null) }
    var confirmDelete by remember { mutableStateOf<JournalItem?>(null) }
    Column(modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.wb_title), onBack)
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                Text(stringResource(R.string.wb_journal_hint), style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    Button(onClick = { onNew(MoodEntryEntity.KIND_MORNING) }) { Text(stringResource(R.string.wb_kind_morning)) }
                    OutlinedButton(onClick = { onNew(MoodEntryEntity.KIND_ADHOC) }) { Text(stringResource(R.string.wb_kind_adhoc)) }
                    OutlinedButton(onClick = onWho5) { Text(stringResource(R.string.wb_who5_short)) }
                    OutlinedButton(onClick = onReaction) { Text(stringResource(R.string.wb_reaction_short)) }
                }
                Button(onClick = onPrompt, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wb_prompt_open)) }
                HelpCard(Modifier.padding(vertical = 12.dp))
                if (items.isEmpty()) Text(stringResource(R.string.wb_empty), style = MaterialTheme.typography.bodyMedium)
            }
            items(items, key = { "${it::class.simpleName}-${it.at}-${it.hashCode()}" }) { item ->
                Column(
                    Modifier.fillMaxWidth().clickable {
                        if (item is JournalItem.Entry) onEdit(item.e.id) else open = item
                    }.padding(vertical = 10.dp),
                ) {
                    Text(formatAt(item.at) + " · " + itemTitle(item), style = MaterialTheme.typography.labelLarge)
                    Text(itemBody(item), style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                HorizontalDivider()
            }
        }
    }
    open?.let { item ->
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(formatAt(item.at) + " · " + itemTitle(item)) },
            text = {
                Text(
                    if (item is JournalItem.Report) item.r.response else itemBody(item),
                    Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = { open = null }) { Text(stringResource(R.string.ok)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = item; open = null }) { Text(stringResource(R.string.delete)) } },
        )
    }
    confirmDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.wb_delete_q)) },
            confirmButton = { TextButton(onClick = { viewModel.delete(item); confirmDelete = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun itemTitle(item: JournalItem): String = when (item) {
    is JournalItem.Entry -> kindTitle(item.e.kind)
    is JournalItem.Check -> stringResource(R.string.wb_who5_short)
    is JournalItem.Reaction -> stringResource(R.string.wb_reaction_short)
    is JournalItem.Report -> stringResource(R.string.wb_report, item.r.provider)
}

/** The stored values as they are, labelled; nothing computed. */
@Composable
private fun itemBody(item: JournalItem): String = when (item) {
    is JournalItem.Entry -> {
        val e = item.e
        listOfNotNull(
            e.mood?.let { stringResource(R.string.wb_mood) + " " + (if (it > 0) "+$it" else "$it") },
            e.energy?.let { stringResource(R.string.wb_energy) + " $it" },
            e.calm?.let { stringResource(R.string.wb_calm) + " $it" },
            e.stress?.let { stringResource(R.string.wb_stress) + " $it" },
            e.motivation?.let { stringResource(R.string.wb_motivation) + " $it" },
            e.focus?.let { stringResource(R.string.wb_focus) + " $it" },
            e.sleepH?.let { stringResource(R.string.wb_sleep_hours) + " $it" },
            e.sleepQ?.let { stringResource(R.string.wb_sleep_quality) + " $it" },
            e.tagList.takeIf { it.isNotEmpty() }?.map { tagLabel(it) }?.joinToString(", "),
            e.note.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }
    is JournalItem.Check -> item.c.answers
    is JournalItem.Reaction -> stringResource(R.string.wb_reaction_raw, item.r.trialsMs.split(',').size) + ": " + item.r.trialsMs
    is JournalItem.Report -> item.r.response
}

/** Static, unconditional "where to get help" card (spec 4.10: no logic decides when to show it). */
@Composable
fun HelpCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.wb_help_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.wb_help_text), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://findahelpline.com"))) }
            }) { Text("findahelpline.com") }
        }
    }
}
