package io.github.iampopovich.myoframe.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.tracker.WorkoutState
import io.github.iampopovich.myoframe.tracker.RunningWorkout
import io.github.iampopovich.myoframe.feature.wellbeing.formatAt
import io.github.iampopovich.myoframe.feature.workout.isForgotten
import io.github.iampopovich.myoframe.ui.components.appLocale
import io.github.iampopovich.myoframe.ui.components.formatClock
import io.github.iampopovich.myoframe.ui.components.parseDecimal
import kotlinx.coroutines.delay

/** Top app bar of every top-level screen: title, contextual [actions], then the overflow menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShellTopBar(
    title: String,
    onSettings: () -> Unit,
    onHelp: () -> Unit,
    onAbout: () -> Unit,
    actions: @Composable () -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = {
            actions()
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.menu_more)) }
            // Order and wording per the Android settings pattern: Settings first, then Help & feedback.
            DropdownMenu(menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.menu_settings)) }, onClick = { menu = false; onSettings() })
                DropdownMenuItem(text = { Text(stringResource(R.string.menu_help)) }, onClick = { menu = false; onHelp() })
                DropdownMenuItem(text = { Text(stringResource(R.string.menu_about)) }, onClick = { menu = false; onAbout() })
            }
        },
    )
}

/**
 * "Workout · 12:34 · Rest 0:45" above the navigation while a workout runs; tap returns to it. A workout
 * without activity for hours turns into "Finish or discard?" ([onForgotten] opens the question).
 */
@Composable
fun WorkoutMiniBar(workout: RunningWorkout, rest: WorkoutState.Rest?, onOpen: () -> Unit, onForgotten: () -> Unit, modifier: Modifier = Modifier) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    val session = workout.session
    val forgotten = workout.isForgotten(now)
    val parts = buildList {
        add(stringResource(R.string.mini_workout, formatClock(now - session.startedAt)))
        rest?.let { add(stringResource(R.string.workout_rest, formatClock(((it.endsAt - now) / 1000).coerceAtLeast(0) * 1000))) }
    }
    ListItem(
        headlineContent = {
            Text(if (forgotten) stringResource(R.string.forgotten_title) else parts.joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = if (forgotten) {
            { Text(stringResource(R.string.forgotten_since, formatAt(workout.lastActivity, appLocale())), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else {
            null
        },
        leadingContent = { Icon(Icons.Outlined.FitnessCenter, contentDescription = null) },
        trailingContent = { Text(stringResource(if (forgotten) R.string.forgotten_answer else R.string.today_continue), style = MaterialTheme.typography.labelLarge) },
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            headlineColor = MaterialTheme.colorScheme.onPrimaryContainer,
            supportingColor = MaterialTheme.colorScheme.onPrimaryContainer,
            leadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            trailingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        modifier = modifier.fillMaxWidth().clickable(onClick = if (forgotten) onForgotten else onOpen),
    )
}

@Composable
fun AddFab(onClick: () -> Unit) {
    FloatingActionButton(onClick = onClick) { Icon(Icons.Outlined.Add, contentDescription = stringResource(R.string.add_title)) }
}

/** What the shared "+" sheet can create. */
enum class AddAction(val label: Int, val icon: ImageVector) {
    Workout(R.string.add_workout, Icons.Outlined.FitnessCenter),
    CheckIn(R.string.add_checkin, Icons.Outlined.Mood),
    Note(R.string.add_note, Icons.Outlined.EditNote),
    BodyWeight(R.string.add_weight, Icons.Outlined.MonitorWeight),
    Who5(R.string.wb_who5_short, Icons.Outlined.Checklist),
    Reaction(R.string.wb_reaction_short, Icons.Outlined.Timer),
    Video(R.string.add_video, Icons.Outlined.VideoLibrary),
}

/** One shared "+" for Today and Diary: every kind of record starts here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(onDismiss: () -> Unit, onAction: (AddAction) -> Unit) {
    // Fully expanded: all seven actions are visible without dragging.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.add_title), style = MaterialTheme.typography.titleMedium) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            )
            AddAction.entries.forEach { a ->
                ListItem(
                    headlineContent = { Text(stringResource(a.label)) },
                    leadingContent = { Icon(a.icon, contentDescription = null) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.clickable { onAction(a) },
                )
            }
        }
    }
}

/** Body weight of today, in kg. */
@Composable
fun WeightDialog(onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val kg = parseDecimal(input)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.today_body_weight)) },
        text = {
            OutlinedTextField(
                input, { input = it }, Modifier.widthIn(max = 200.dp), singleLine = true,
                label = { Text(stringResource(R.string.unit_kg)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(onClick = { kg?.let(onSave) }, enabled = kg != null && kg in 20.0..400.0) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
