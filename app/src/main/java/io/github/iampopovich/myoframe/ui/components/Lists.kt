package io.github.iampopovich.myoframe.ui.components

import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Section header of a list (M3 list subheader: a ListItem with a primary-coloured title). */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    ListItem(
        headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) },
        modifier = modifier,
    )
}
