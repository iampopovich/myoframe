package io.github.iampopovich.myoframe.feature.wellbeing

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.wellbeing.data.MoodEntryEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Date and time of a record in the given locale. */
fun formatAt(ms: Long, locale: Locale = Locale.getDefault()): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale))

/** Time of day of a record in the given locale. */
fun formatTime(ms: Long, locale: Locale = Locale.getDefault()): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))

/** The stored values of a wellbeing entry as they are, labelled; nothing computed. */
@Composable
fun entryBody(e: MoodEntryEntity): String = listOfNotNull(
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

/** Static, unconditional "where to get help" card (spec 4.10: no logic decides when to show it). Tap opens findahelpline.com. */
@Composable
fun HelpCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Card(
        onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://findahelpline.com"))) } },
        modifier = modifier.fillMaxWidth(),
    ) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.wb_help_title)) },
            supportingContent = { Text(stringResource(R.string.wb_help_text)) },
            leadingContent = { Icon(Icons.Outlined.SupportAgent, contentDescription = null) },
            trailingContent = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "findahelpline.com") },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        )
    }
}
