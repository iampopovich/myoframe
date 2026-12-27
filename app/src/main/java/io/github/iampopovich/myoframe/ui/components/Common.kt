package io.github.iampopovich.myoframe.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import io.github.iampopovich.myoframe.R
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** "- value +" control for small integers. */
@Composable
fun Stepper(label: String, value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, min: Int = 0, max: Int = 999) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        IconButton(onClick = { onChange((value - 1).coerceAtLeast(min)) }) { Icon(Icons.Outlined.Remove, null) }
        Text("$value", style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { onChange((value + 1).coerceAtMost(max)) }) { Icon(Icons.Outlined.Add, null) }
    }
}

/** Dialog asking for one line of text. */
@Composable
fun TextInputDialog(title: String, initial: String = "", onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onConfirm(text.trim()) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

fun weekdayName(day: Int, full: Boolean = false, locale: Locale = Locale.getDefault()): String =
    DayOfWeek.of(day).getDisplayName(if (full) TextStyle.FULL_STANDALONE else TextStyle.SHORT_STANDALONE, locale)
        .replaceFirstChar { it.titlecase(locale) }

/** 62.5 -> "62.5" ("62,5" in Russian), 60.0 -> "60". */
fun formatKg(v: Double?, locale: Locale = Locale.getDefault()): String = when {
    v == null -> "—"
    else -> NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 2
        isGroupingUsed = false
    }.format(v)
}

/** The app's current locale (per-app language aware) for formatting inside composables. */
@Composable
fun appLocale(): Locale = LocalConfiguration.current.locales[0]

/** Elapsed time as "m:ss" or "h:mm:ss". */
fun formatClock(ms: Long): String {
    val t = ms.coerceAtLeast(0) / 1000
    return if (t >= 3600) "%d:%02d:%02d".format(Locale.US, t / 3600, t / 60 % 60, t % 60) else "%d:%02d".format(Locale.US, t / 60, t % 60)
}

/** A number typed by the user with either decimal separator ("62,5" or "62.5"); null if not a number. */
fun parseDecimal(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

/** Medium date in the given locale ("13 Dec 2026", "13 дек. 2026 г."). */
fun formatDate(date: LocalDate, locale: Locale = Locale.getDefault()): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))

/** Weekday and date in the given locale ("Sunday, December 27", "Воскресенье, 27 декабря"); the year only when it is not the current one. */
class DayFormat(private val locale: Locale) {
    // Finding the pattern of a locale is slow: once per list, not once per row.
    private val thisYear = formatter("EEEEMMMMd")
    private val otherYear = formatter("EEEEMMMMdyyyy")

    private fun formatter(skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

    fun format(date: LocalDate, today: LocalDate = LocalDate.now()): String =
        date.format(if (date.year == today.year) thisYear else otherYear).replaceFirstChar { it.titlecase(locale) }
}

/** Month as a list header ("December 2026", "Декабрь 2026"). */
fun formatMonth(month: YearMonth, locale: Locale = Locale.getDefault()): String =
    month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) }
