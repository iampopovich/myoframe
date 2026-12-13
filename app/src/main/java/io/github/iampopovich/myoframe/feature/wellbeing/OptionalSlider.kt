package io.github.iampopovich.myoframe.feature.wellbeing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.iampopovich.myoframe.R

/**
 * A slider for an optional integer: untouched it shows "not set" and stores nothing (a missing
 * value is not a middle value). Touching it sets a value; the cross clears it again.
 */
@Composable
fun OptionalSlider(
    label: String,
    value: Int?,
    range: IntRange,
    onChange: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    lowHint: String? = null,
    highHint: String? = null,
    signed: Boolean = false,
) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(
                when {
                    value == null -> stringResource(R.string.wb_not_set)
                    signed && value > 0 -> "+$value"
                    else -> "$value"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            IconButton(onClick = { onChange(null) }, enabled = value != null, modifier = Modifier.alpha(if (value == null) 0f else 1f)) {
                Icon(Icons.Outlined.Close, stringResource(R.string.wb_clear))
            }
        }
        val mid = (range.first + range.last) / 2
        Slider(
            value = (value ?: mid).toFloat(),
            onValueChange = { onChange(Math.round(it)) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceAtLeast(0),
            // Unset: no filled part, so it does not read as a middle value.
            colors = if (value == null) SliderDefaults.colors(
                activeTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                inactiveTickColor = MaterialTheme.colorScheme.outline,
                activeTickColor = MaterialTheme.colorScheme.outline,
                thumbColor = MaterialTheme.colorScheme.outline,
            ) else SliderDefaults.colors(),
        )
        if (lowHint != null || highHint != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(lowHint.orEmpty(), style = MaterialTheme.typography.bodySmall)
                Text(highHint.orEmpty(), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
