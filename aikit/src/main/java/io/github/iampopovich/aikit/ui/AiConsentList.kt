package io.github.iampopovich.aikit.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.iampopovich.aikit.R
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.core.LlmProviderKind
import kotlinx.coroutines.launch

/**
 * Providers the user allowed to receive the host app's data, one list item each with its own Revoke:
 * revoking one provider does not touch the others (the next request to it asks again). [header] draws
 * the list's section header; a host that has its own header passes false.
 */
@Composable
public fun AiConsentList(kit: AiKit, modifier: Modifier = Modifier, header: Boolean = true) {
    val consents by kit.chatPrefs.consents.collectAsStateWithLifecycle(emptySet())
    val scope = rememberCoroutineScope()
    Column(modifier) {
        if (header) {
            ListItem(headlineContent = {
                Text(stringResource(R.string.aikit_consent_section), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            })
        }
        if (consents.isEmpty()) {
            ListItem(headlineContent = { Text(stringResource(R.string.aikit_consent_none)) })
        }
        consents.sorted().forEach { key ->
            val name = LlmProviderKind.entries.firstOrNull { it.name == key }?.let { aiProviderTitle(it) } ?: key
            ListItem(
                headlineContent = { Text(name) },
                supportingContent = { Text(stringResource(R.string.aikit_consent_granted_hint)) },
                trailingContent = {
                    TextButton(onClick = { scope.launch { kit.chatPrefs.revokeConsent(key) } }) { Text(stringResource(R.string.aikit_consent_revoke)) }
                },
            )
        }
    }
}
