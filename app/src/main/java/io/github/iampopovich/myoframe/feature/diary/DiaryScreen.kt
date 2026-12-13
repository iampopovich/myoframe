package io.github.iampopovich.myoframe.feature.diary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import io.github.iampopovich.myoframe.ui.components.SectionHeader
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.feature.wellbeing.HelpCard
import io.github.iampopovich.myoframe.feature.wellbeing.entryBody
import io.github.iampopovich.myoframe.feature.wellbeing.formatAt
import io.github.iampopovich.myoframe.feature.wellbeing.formatTime
import io.github.iampopovich.myoframe.feature.wellbeing.kindTitle
import io.github.iampopovich.myoframe.ui.components.appLocale
import io.github.iampopovich.myoframe.ui.components.formatClock
import io.github.iampopovich.myoframe.ui.components.formatDate
import io.github.iampopovich.myoframe.ui.components.formatKg
import io.github.iampopovich.myoframe.ui.components.weekdayName

/**
 * Diary = what happened: one chronological feed by day of workouts, wellbeing entries, body
 * weight, WHO-5, reaction tests and analysed videos, exactly as recorded (no conclusions, spec 4.10).
 */
@Composable
fun DiaryRoute(
    onOpenSession: (Long) -> Unit,
    onEditEntry: (Long) -> Unit,
    onOpenVideo: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DiaryViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<DiaryItem?>(null) }
    var confirmDelete by remember { mutableStateOf<DiaryItem?>(null) }
    val locale = appLocale()
    val days = remember(items, filter) { group(items.orEmpty().filter { it.matches(filter) }) }

    LazyColumn(modifier.fillMaxSize()) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiaryFilter.entries.forEach { f ->
                    FilterChip(selected = f == filter, onClick = { viewModel.setFilter(f) }, label = { Text(stringResource(filterLabel(f))) })
                }
            }
            if (filter == DiaryFilter.Wellbeing) {
                ListItem(headlineContent = { Text(stringResource(R.string.wb_journal_hint)) })
                HelpCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            if (showEmptyState(items, filter)) ListItem(headlineContent = { Text(stringResource(R.string.diary_empty)) })
        }
        days.forEach { (day, dayItems) ->
            item(key = "d$day") { SectionHeader("${weekdayName(day.dayOfWeek.value, full = true)}, ${formatDate(day, locale)}") }
            items(dayItems, key = { it.key }) { item ->
                DiaryRow(item) {
                    when (item) {
                        is DiaryItem.Workout -> onOpenSession(item.s.id)
                        is DiaryItem.Entry -> onEditEntry(item.e.id)
                        is DiaryItem.Video -> { viewModel.openVideo(item.v.videoUri); onOpenVideo() }
                        else -> open = item
                    }
                }
                HorizontalDivider()
            }
        }
        if (filter != DiaryFilter.Wellbeing) item { HelpCard(Modifier.padding(horizontal = 16.dp).padding(top = 24.dp)) }
        // Room for the "+" button over the last row.
        item { Spacer(Modifier.height(88.dp)) }
    }
    open?.let { item ->
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(formatAt(item.at, locale) + " · " + itemTitle(item)) },
            text = { Text(itemBody(item), Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) },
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

private fun filterLabel(f: DiaryFilter): Int = when (f) {
    DiaryFilter.All -> R.string.diary_filter_all
    DiaryFilter.Workouts -> R.string.diary_filter_workouts
    DiaryFilter.Wellbeing -> R.string.diary_filter_wellbeing
    DiaryFilter.Body -> R.string.diary_filter_body
}

@Composable
private fun DiaryRow(item: DiaryItem, onClick: () -> Unit) {
    val locale = appLocale()
    val body = itemBody(item)
    ListItem(
        headlineContent = { Text((if (item is DiaryItem.Weight) "" else formatTime(item.at, locale) + " · ") + itemTitle(item)) },
        supportingContent = if (body.isBlank()) null else { { Text(body, maxLines = 3, overflow = TextOverflow.Ellipsis) } },
        leadingContent = { Icon(itemIcon(item), contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

private fun itemIcon(item: DiaryItem): ImageVector = when (item) {
    is DiaryItem.Workout -> Icons.Outlined.FitnessCenter
    is DiaryItem.Entry -> Icons.Outlined.Mood
    is DiaryItem.Check -> Icons.Outlined.Checklist
    is DiaryItem.Reaction -> Icons.Outlined.Timer
    is DiaryItem.Weight -> Icons.Outlined.MonitorWeight
    is DiaryItem.Video -> Icons.Outlined.VideoLibrary
}

@Composable
private fun itemTitle(item: DiaryItem): String = when (item) {
    is DiaryItem.Workout -> stringResource(R.string.workout_title)
    is DiaryItem.Entry -> kindTitle(item.e.kind)
    is DiaryItem.Check -> stringResource(R.string.wb_who5_short)
    is DiaryItem.Reaction -> stringResource(R.string.wb_reaction_short)
    is DiaryItem.Weight -> stringResource(R.string.today_body_weight)
    is DiaryItem.Video -> stringResource(R.string.diary_video)
}

/** The stored values as they are; nothing computed beyond the session length and set count. */
@Composable
private fun itemBody(item: DiaryItem): String = when (item) {
    is DiaryItem.Workout -> {
        val s = item.s
        val minutes = (((s.endedAt ?: s.startedAt) - s.startedAt) / 60_000).toInt()
        listOfNotNull(
            pluralStringResource(R.plurals.diary_minutes, minutes, minutes),
            pluralStringResource(R.plurals.diary_sets, item.sets, item.sets),
            s.rpe?.let { stringResource(R.string.diary_rpe, it) },
            s.note.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }
    is DiaryItem.Entry -> entryBody(item.e)
    is DiaryItem.Check -> item.c.answers
    is DiaryItem.Reaction -> {
        val n = item.r.trialsMs.split(',').size
        pluralStringResource(R.plurals.wb_reaction_raw, n, n) + ": " + item.r.trialsMs
    }
    is DiaryItem.Weight -> stringResource(R.string.diary_weight, formatKg(item.w.kg, appLocale()))
    is DiaryItem.Video -> listOfNotNull(
        item.name ?: stringResource(R.string.diary_video_untitled),
        item.v.durationMs?.let(::formatClock),
        pluralStringResource(R.plurals.diary_frames, item.v.frameCount, item.v.frameCount),
    ).joinToString(" · ")
}
