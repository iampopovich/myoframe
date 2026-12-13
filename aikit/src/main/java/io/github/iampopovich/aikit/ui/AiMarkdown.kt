package io.github.iampopovich.aikit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.rememberStreamingMarkdownState
import io.github.iampopovich.aikit.R
import io.github.iampopovich.aikit.core.ProviderInfo

/**
 * An AI answer as Markdown. The renderer's streaming state is append-only: each new chunk appends only the
 * tail. HTML entities are decoded first (the renderer does not), holding back an unfinished one while streaming.
 */
@Composable
public fun AiMarkdown(text: String, modifier: Modifier = Modifier, streaming: Boolean = false) {
    val shown = HtmlEntities.decode(text, complete = !streaming)
    // A text that is not a continuation of the previous one (a new answer in the same place) starts a new state.
    val tracker = remember { Tracker() }
    if (!shown.startsWith(tracker.last)) tracker.epoch++
    tracker.last = shown
    key(tracker.epoch) {
        val markdown = rememberStreamingMarkdownState()
        LaunchedEffect(markdown, shown) {
            val have = markdown.content.length
            if (shown.length > have) markdown.append(shown.substring(have))
        }
        // Default headings use display styles (huge on a phone): shrink them to title styles.
        val type = MaterialTheme.typography
        Markdown(
            streamingMarkdownState = markdown,
            typography = markdownTypography(h1 = type.titleLarge, h2 = type.titleLarge, h3 = type.titleMedium, h4 = type.titleMedium, h5 = type.titleSmall, h6 = type.titleSmall),
            modifier = modifier.fillMaxWidth(),
        )
    }
}

private class Tracker {
    var epoch = 0
    var last = ""
}

/**
 * Consent before the app's data first goes to a cloud provider: what is sent ([items], plain words from the
 * host app) and to whom. Tapping outside does not close it: the decision must be explicit. [onDecline] = null
 * means there is no "without my data" option (the request makes no sense without data): Cancel only.
 */
@Composable
public fun AiConsentDialog(
    provider: ProviderInfo,
    items: List<String>,
    onAccept: () -> Unit,
    onCancel: () -> Unit,
    onDecline: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.aikit_consent_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.aikit_consent_intro))
                items.forEach { Text("• $it") }
                Text(stringResource(R.string.aikit_consent_where, aiProviderTitle(provider), provider.model), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.aikit_consent_not_sent),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onAccept) { Text(stringResource(R.string.aikit_consent_allow)) } },
        dismissButton = {
            if (onDecline != null) {
                TextButton(onClick = onDecline) { Text(stringResource(R.string.aikit_consent_decline)) }
            } else {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.aikit_cancel)) }
            }
        },
    )
}

/**
 * Models sometimes send HTML entities (`&gt;`) and the markdown renderer does not decode them. While streaming
 * (complete = false) an unfinished entity at the tail is held back, so the decoded prefix only ever grows.
 */
internal object HtmlEntities {
    private val entity = Regex("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z][a-zA-Z0-9]{1,7});")
    private val partialTail = Regex("&(#[xX]?[0-9a-fA-F]{0,7}|[a-zA-Z][a-zA-Z0-9]{0,7})?$")
    private val named = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0",
        "ndash" to "–", "mdash" to "—", "laquo" to "«", "raquo" to "»", "hellip" to "…", "deg" to "°",
        "plusmn" to "±", "times" to "×", "le" to "≤", "ge" to "≥", "ne" to "≠", "asymp" to "≈", "rarr" to "→", "larr" to "←",
    )

    fun decode(text: String, complete: Boolean = true): String {
        if ('&' !in text) return text
        val body = if (complete) text else text.replace(partialTail, "")
        return entity.replace(body) { m ->
            val name = m.groupValues[1]
            when {
                name.startsWith("#x") || name.startsWith("#X") -> name.drop(2).toIntOrNull(16)?.codePointString()
                name.startsWith("#") -> name.drop(1).toIntOrNull()?.codePointString()
                else -> named[name]
            } ?: m.value
        }
    }

    private fun Int.codePointString(): String? =
        if (this in 1..0x10FFFF && this !in 0xD800..0xDFFF) String(Character.toChars(this)) else null
}
