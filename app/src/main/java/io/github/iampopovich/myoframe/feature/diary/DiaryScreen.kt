package io.github.iampopovich.myoframe.feature.diary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.feature.wellbeing.BackHeader
import io.github.iampopovich.myoframe.feature.wellbeing.HelpCard
import io.github.iampopovich.myoframe.feature.wellbeing.entryBody
import io.github.iampopovich.myoframe.feature.wellbeing.formatAt
import io.github.iampopovich.myoframe.feature.wellbeing.formatTime
import io.github.iampopovich.myoframe.feature.wellbeing.kindTitle
import io.github.iampopovich.myoframe.ui.components.SectionHeader
import io.github.iampopovich.myoframe.ui.components.appLocale
import io.github.iampopovich.myoframe.ui.components.formatClock
import io.github.iampopovich.myoframe.ui.components.DayFormat
import io.github.iampopovich.myoframe.ui.components.formatKg
import io.github.iampopovich.myoframe.ui.components.formatMonth
import io.github.iampopovich.myoframe.ui.components.weekdayName
import java.time.LocalDate
import java.util.Locale

/**
 * Diary = what happened: one card per day with pictograms of what was recorded; a tap opens the
 * day ([DiaryDayRoute]). The records themselves are shown exactly as entered (spec 4.10).
 */
@Composable
fun DiaryRoute(
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DiaryViewModel = hiltViewModel(),
) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val months by viewModel.months.collectAsStateWithLifecycle()
    val locale = appLocale()
    val dayFormat = remember(locale) { DayFormat(locale) }
    // One painter per pictogram for the whole list: a vector is built once, not again on every card.
    val painters = DiaryMark.entries.associateWith { rememberVectorPainter(markIcon(it)) }

    LazyColumn(modifier.fillMaxSize()) {
        item(contentType = "filters") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DiaryFilter.entries.forEach { f ->
                    FilterChip(
                        selected = f == filter,
                        onClick = { viewModel.setFilter(f) },
                        label = { Text(stringResource(filterLabel(f))) },
                        // The same pictograms as on the cards: the chips double as their legend.
                        leadingIcon = filterIcon(f)?.let { { Icon(it, contentDescription = null, Modifier.size(FilterChipDefaults.IconSize)) } },
                    )
                }
            }
            if (filter == DiaryFilter.Wellbeing) HelpCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (showEmptyState(items, filter)) ListItem(headlineContent = { Text(stringResource(R.string.diary_empty)) })
        }
        months.orEmpty().forEach { (month, days) ->
            item(key = "m$month", contentType = "month") { SectionHeader(formatMonth(month, locale)) }
            items(days, key = { "d${it.date}" }, contentType = { "day" }) { day ->
                DayCard(day, locale, dayFormat, painters, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { onOpenDay(day.date) }
            }
        }
        if (filter != DiaryFilter.Wellbeing) item(contentType = "help") { HelpCard(Modifier.padding(horizontal = 16.dp).padding(top = 24.dp)) }
        // Room for the "+" button over the last row.
        item(contentType = "space") { Spacer(Modifier.height(88.dp)) }
    }
}

/** Calendar leaf (day number, weekday) and the pictograms of what the day has. */
@Composable
private fun DayCard(day: DiaryDay, locale: Locale, dayFormat: DayFormat, painters: Map<DiaryMark, VectorPainter>, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val fullDate = remember(day.date, dayFormat) { dayFormat.format(day.date) }
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        ListItem(
            leadingContent = {
                // Read out as one full date instead of "27", "Sun".
                Column(Modifier.width(40.dp).clearAndSetSemantics { contentDescription = fullDate }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${day.date.dayOfMonth}", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(weekdayName(day.date.dayOfWeek.value, locale = locale), style = MaterialTheme.typography.labelMedium)
                }
            },
            headlineContent = {
                // Every kind has its own column on all cards, so a month is read down the column.
                Row(Modifier.widthIn(max = 400.dp)) {
                    DiaryMark.entries.forEach { m ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { if (m in day.marks) MarkIcon(m, painters.getValue(m)) }
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

@Composable
private fun MarkIcon(m: DiaryMark, painter: VectorPainter = rememberVectorPainter(markIcon(m))) {
    val tint = when (m) {
        DiaryMark.Workout -> MaterialTheme.colorScheme.primary
        DiaryMark.Record -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(painter, contentDescription = stringResource(markLabel(m)), tint = tint)
}

/** All records of one day; workouts, wellbeing entries and videos open their own screens. */
@Composable
fun DiaryDayRoute(
    date: LocalDate,
    onBack: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onEditEntry: (Long) -> Unit,
    onOpenVideo: () -> Unit,
    viewModel: DiaryViewModel = hiltViewModel(),
) {
    val byDay by viewModel.byDay.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<DiaryItem?>(null) }
    var confirmDelete by remember { mutableStateOf<DiaryItem?>(null) }
    val locale = appLocale()
    val items = byDay?.get(date).orEmpty()
    // The last record of the day was deleted: its card is gone from the Diary too.
    val gone = byDay != null && items.isEmpty()
    LaunchedEffect(gone) { if (gone) onBack() }

    Column(Modifier.fillMaxSize()) {
        BackHeader(remember(date, locale) { DayFormat(locale).format(date) }, onBack)
        LazyColumn(Modifier.fillMaxSize()) {
            items(items, key = { it.key }) { item ->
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

private fun filterIcon(f: DiaryFilter): ImageVector? = when (f) {
    DiaryFilter.All -> null
    DiaryFilter.Workouts -> markIcon(DiaryMark.Workout)
    DiaryFilter.Wellbeing -> markIcon(DiaryMark.CheckIn)
    DiaryFilter.Body -> markIcon(DiaryMark.Weight)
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
        leadingContent = { Icon(markIcon(item.mark()), contentDescription = null) },
        trailingContent = if (item is DiaryItem.Workout && item.record) { { MarkIcon(DiaryMark.Record) } } else null,
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** The same pictograms as in the "+" sheet, so a record looks the same where it is added and where it is found. */
private fun markIcon(m: DiaryMark): ImageVector = when (m) {
    DiaryMark.Workout -> Icons.Outlined.FitnessCenter
    DiaryMark.Record -> Icons.Outlined.EmojiEvents
    DiaryMark.Video -> Icons.Outlined.VideoLibrary
    DiaryMark.CheckIn -> Icons.Outlined.Mood
    DiaryMark.Note -> Icons.Outlined.EditNote
    DiaryMark.Weight -> Icons.Outlined.MonitorWeight
    DiaryMark.Who5 -> Icons.Outlined.Checklist
    DiaryMark.Reaction -> Icons.Outlined.Timer
}

private fun markLabel(m: DiaryMark): Int = when (m) {
    DiaryMark.Workout -> R.string.add_workout
    DiaryMark.Record -> R.string.workout_record
    DiaryMark.Video -> R.string.diary_video
    DiaryMark.CheckIn -> R.string.add_checkin
    DiaryMark.Note -> R.string.add_note
    DiaryMark.Weight -> R.string.add_weight
    DiaryMark.Who5 -> R.string.wb_who5_short
    DiaryMark.Reaction -> R.string.wb_reaction_short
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
