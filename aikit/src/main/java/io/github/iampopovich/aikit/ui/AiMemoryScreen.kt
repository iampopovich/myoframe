package io.github.iampopovich.aikit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.iampopovich.aikit.R
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.memory.MemoryStore
import io.github.iampopovich.aikit.memory.MemoryUpdater
import io.github.iampopovich.aikit.memory.MemoryVersion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * "What the assistant remembers": the current memory line by line (delete a line), the period summaries,
 * "Clear all" with a confirmation and the version history with Restore. Texts are shown exactly as stored.
 * [intro] = the host's one-line explanation (what is remembered and where it goes); [updater] shows a progress
 * line while an update runs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun AiMemoryScreen(
    kit: AiKit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    intro: String = stringResource(R.string.aikit_memory_intro),
    updater: MemoryUpdater? = null,
    document: String = MemoryStore.MAIN,
) {
    val versions by remember(kit, document) { kit.memory.versions(document) }.collectAsState(emptyList())
    val summaries by remember(kit) { kit.summaries.all() }.collectAsState(emptyList())
    val updating by (updater?.running ?: remember { MutableStateFlow(false) }).collectAsState()
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    val current = versions.firstOrNull()

    Column(modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.aikit_memory_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.aikit_back)) } },
            actions = {
                IconButton(onClick = { showHistory = true }, enabled = versions.isNotEmpty()) {
                    Icon(Icons.Outlined.History, contentDescription = stringResource(R.string.aikit_memory_history))
                }
                IconButton(onClick = { confirmClear = true }, enabled = versions.isNotEmpty() || summaries.isNotEmpty()) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = stringResource(R.string.aikit_memory_clear))
                }
            },
            // The host's Scaffold pads for the status bar.
            windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        )
        if (updating) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                ListItem(
                    headlineContent = { Text(intro, style = MaterialTheme.typography.bodyMedium) },
                    leadingContent = { Icon(Icons.Outlined.Psychology, contentDescription = null) },
                    supportingContent = current?.let { v -> { Text(stringResource(R.string.aikit_memory_updated, formatTime(v.at))) } },
                )
            }
            if (updating) item { ListItem(headlineContent = { Text(stringResource(R.string.aikit_memory_updating)) }) }
            item { HorizontalDivider() }
            val lines = current?.lines.orEmpty()
            if (lines.isEmpty()) {
                item { ListItem(headlineContent = { Text(stringResource(R.string.aikit_memory_empty)) }) }
            }
            itemsIndexed(lines) { i, line ->
                ListItem(
                    headlineContent = { Text(line) },
                    trailingContent = {
                        IconButton(onClick = { scope.launch { kit.memory.removeLine(i, document) } }) {
                            Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.aikit_memory_delete_line))
                        }
                    },
                )
            }
            if (summaries.isNotEmpty()) {
                item { HorizontalDivider() }
                item {
                    ListItem(headlineContent = { Text(stringResource(R.string.aikit_memory_summaries), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) })
                }
                items(summaries.reversed(), key = { it.key }) { s ->
                    ListItem(
                        overlineContent = { Text("${s.from} – ${s.to}") },
                        headlineContent = { Text(s.text, maxLines = 6, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium) },
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.aikit_memory_clear_q)) },
            text = { Text(stringResource(R.string.aikit_memory_clear_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    updater?.cancel()
                    scope.launch { kit.clearMemory() }
                }) { Text(stringResource(R.string.aikit_memory_clear)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.aikit_cancel)) } },
        )
    }
    if (showHistory) {
        ModalBottomSheet(onDismissRequest = { showHistory = false }) {
            ListItem(headlineContent = { Text(stringResource(R.string.aikit_memory_history), style = MaterialTheme.typography.titleMedium) })
            LazyColumn(Modifier.padding(bottom = 24.dp)) {
                itemsIndexed(versions, key = { _, v -> v.id }) { i, v ->
                    ListItem(
                        overlineContent = { Text(formatTime(v.at) + " · " + sourceLabel(v.source)) },
                        headlineContent = { Text(v.text, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium) },
                        supportingContent = if (i == 0) {
                            { Text(stringResource(R.string.aikit_memory_current)) }
                        } else {
                            null
                        },
                        trailingContent = if (i == 0) {
                            null
                        } else {
                            {
                                TextButton(onClick = {
                                    scope.launch { kit.memory.restore(v.id, document) }
                                    showHistory = false
                                }) { Text(stringResource(R.string.aikit_memory_restore)) }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun sourceLabel(source: MemoryVersion.Source): String = stringResource(
    when (source) {
        MemoryVersion.Source.UPDATE -> R.string.aikit_memory_source_update
        MemoryVersion.Source.EDIT -> R.string.aikit_memory_source_edit
        MemoryVersion.Source.RESTORE -> R.string.aikit_memory_source_restore
    },
)

private fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
