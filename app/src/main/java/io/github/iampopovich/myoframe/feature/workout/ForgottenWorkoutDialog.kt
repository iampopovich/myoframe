package io.github.iampopovich.myoframe.feature.workout

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.feature.wellbeing.formatAt
import io.github.iampopovich.myoframe.tracker.RunningWorkout
import io.github.iampopovich.myoframe.tracker.logic.ForgottenWorkout
import io.github.iampopovich.myoframe.ui.components.appLocale
import kotlinx.coroutines.delay

/** Current time, refreshed every [periodMs] (for "no activity for 4 h" checks on screen). */
@Composable
fun rememberNow(periodMs: Long = 30_000): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) { while (true) { delay(periodMs); now = System.currentTimeMillis() } }
    return now
}

fun RunningWorkout.isForgotten(now: Long): Boolean = ForgottenWorkout.isForgotten(lastActivity, now)

/**
 * "Finish or discard?" for a workout left open: Finish keeps the sets and ends it at the last activity;
 * Discard deletes it after a second confirmation; Continue opens it.
 */
@Composable
fun ForgottenWorkoutDialog(
    workout: RunningWorkout,
    onFinish: () -> Unit,
    onDiscard: () -> Unit,
    onContinue: () -> Unit,
    onDismiss: () -> Unit,
) {
    var confirmDiscard by remember { mutableStateOf(false) }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.forgotten_discard_q)) },
            text = { Text(stringResource(R.string.forgotten_discard_text)) },
            confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.forgotten_discard)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.forgotten_title)) },
        text = { Text(stringResource(R.string.forgotten_text, formatAt(workout.lastActivity, appLocale()))) },
        confirmButton = { TextButton(onClick = onFinish) { Text(stringResource(R.string.forgotten_finish)) } },
        dismissButton = {
            Row {
                TextButton(onClick = { confirmDiscard = true }) { Text(stringResource(R.string.forgotten_discard)) }
                TextButton(onClick = onContinue) { Text(stringResource(R.string.today_continue)) }
            }
        },
    )
}
