package io.github.iampopovich.myoframe.feature.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.core.LlmSettings
import io.github.iampopovich.aikit.ui.AiChatController
import io.github.iampopovich.aikit.ui.AiChatScreen
import io.github.iampopovich.aikit.ui.AiConsentDialog
import io.github.iampopovich.aikit.ui.AiMarkdown
import io.github.iampopovich.aikit.ui.AiSettingsScreen
import io.github.iampopovich.aikit.ui.ChatContextOptions
import io.github.iampopovich.aikit.ui.aiErrorMessage
import io.github.iampopovich.aikit.ui.aiProviderTitle
import io.github.iampopovich.myoframe.R
import io.github.iampopovich.myoframe.feature.wellbeing.BackHeader
import io.github.iampopovich.myoframe.feature.wellbeing.formatAt
import io.github.iampopovich.myoframe.wellbeing.data.LlmReportEntity
import io.github.iampopovich.myoframe.wellbeing.data.WellbeingRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Settings of the connection: null until loaded, then Configured(settings) or NotConfigured. */
sealed interface Connection {
    data object Loading : Connection
    data object NotConfigured : Connection
    data class Configured(val settings: LlmSettings) : Connection
}

@HiltViewModel
class AssistantViewModel @Inject constructor(
    val kit: AiKit,
    val session: AssistantSession,
    val chat: AiChatController,
    private val repo: WellbeingRepository,
) : ViewModel() {
    val connection: StateFlow<Connection> = kit.settings.settings
        .map { s -> if (s != null && s.model.isNotBlank()) Connection.Configured(s) else Connection.NotConfigured }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Connection.Loading)

    val reports: StateFlow<List<LlmReportEntity>> = repo.reports.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun report(id: Long) = repo.report(id)

    fun delete(r: LlmReportEntity) = viewModelScope.launch { repo.delete(r) }
}

/** What goes to the provider, in plain words: shown in every consent dialog of the app. */
@Composable
fun consentItems(): List<String> = listOf(
    stringResource(R.string.as_consent_checkins),
    stringResource(R.string.as_consent_notes),
    stringResource(R.string.as_consent_workouts),
    stringResource(R.string.as_consent_weight),
    stringResource(R.string.as_consent_questionnaires),
    stringResource(R.string.as_consent_reaction),
)

/**
 * The Assistant tab (all AI features): connection, one-tap analysis of the period with streaming answer and
 * Stop, chat, and the history of past analyses. No prompt is shown anywhere: it is built internally.
 */
@Composable
fun AssistantRoute(
    onSettings: () -> Unit,
    onChat: () -> Unit,
    onOpenReport: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AssistantViewModel = hiltViewModel(),
) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val state by viewModel.session.state.collectAsStateWithLifecycle()
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf<LlmReportEntity?>(null) }
    val session = viewModel.session

    state.consent?.let { provider ->
        AiConsentDialog(provider, consentItems(), onAccept = session::acceptConsent, onCancel = session::cancelConsent)
    }

    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(R.string.tab_assistant), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = onSettings) { Icon(Icons.Outlined.Tune, contentDescription = stringResource(R.string.as_settings)) }
            }
        }
        when (val c = connection) {
            Connection.Loading -> Unit
            Connection.NotConfigured -> item { IntroCard(onSettings) }
            is Connection.Configured -> item { AnalysisCard(c.settings, state, session, onSettings) }
        }
        item {
            OutlinedButton(onClick = onChat, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.as_chat), modifier = Modifier.padding(start = 8.dp))
            }
        }
        item { Text(stringResource(R.string.as_history), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
        if (reports.isEmpty()) {
            item { Text(stringResource(R.string.as_history_empty), style = MaterialTheme.typography.bodyMedium) }
        }
        items(reports, key = { it.id }) { r ->
            Row(Modifier.fillMaxWidth().clickable { onOpenReport(r.id) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(formatAt(r.at), style = MaterialTheme.typography.labelLarge)
                    Text(r.provider, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { confirmDelete = r }) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.delete)) }
            }
            HorizontalDivider()
        }
        item { Text(stringResource(R.string.as_disclaimer), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
    }
    confirmDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.as_delete_q)) },
            confirmButton = { TextButton(onClick = { viewModel.delete(r); confirmDelete = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun IntroCard(onConnect: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                Text(stringResource(R.string.as_intro_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
            }
            Text(stringResource(R.string.as_intro_text), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onConnect) { Text(stringResource(R.string.as_connect)) }
        }
    }
}

private val PERIODS = listOf(7, 30, 90)

@Composable
private fun AnalysisCard(settings: LlmSettings, state: AnalysisState, session: AssistantSession, onSettings: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.as_period), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PERIODS.forEach { d ->
                    FilterChip(
                        selected = state.days == d,
                        onClick = { session.setDays(d) },
                        enabled = !state.running,
                        label = { Text(stringResource(R.string.as_days, d)) },
                    )
                }
            }
            Text(
                stringResource(R.string.as_analysis_hint, aiProviderTitle(settings.provider), settings.model),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.running) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.as_running), modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = session::stop) { Text(stringResource(R.string.as_stop)) }
                }
            } else {
                Button(onClick = session::start, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.as_analysis), modifier = Modifier.padding(start = 8.dp))
                }
            }
            state.error?.let { e ->
                Text(aiErrorMessage(e), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onSettings) { Text(stringResource(R.string.as_settings)) }
            }
            if (state.text.isNotEmpty()) {
                HorizontalDivider()
                AiMarkdown(state.text, streaming = state.running)
            }
            when {
                state.stopped -> Text(stringResource(R.string.as_stopped), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                state.savedId != null -> Text(stringResource(R.string.as_saved), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (!state.running && (state.text.isNotEmpty() || state.error != null)) {
                TextButton(onClick = session::dismiss) { Text(stringResource(R.string.as_hide)) }
            }
        }
    }
}

/** A saved analysis: the full Markdown answer (the request it answered is stored but never shown). */
@Composable
fun ReportRoute(id: Long, onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    val report by remember(id) { viewModel.report(id) }.collectAsStateWithLifecycle(null)
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        BackHeader(stringResource(R.string.as_report_title), onBack) {
            if (report != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.delete)) }
        }
        report?.let { r ->
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(formatAt(r.at) + " · " + r.provider, style = MaterialTheme.typography.labelLarge)
                }
                item { AiMarkdown(r.response) }
                item { Text(stringResource(R.string.as_disclaimer), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
            }
        }
    }
    val r = report
    if (confirmDelete && r != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.as_delete_q)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete(r)
                    onBack()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun AssistantSettingsRoute(onBack: () -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    AiSettingsScreen(kit = viewModel.kit, onBack = onBack)
}

@Composable
fun AssistantChatRoute(onBack: () -> Unit, onSettings: () -> Unit, viewModel: AssistantViewModel = hiltViewModel()) {
    AiChatScreen(
        controller = viewModel.chat,
        onOpenSettings = onSettings,
        onBack = onBack,
        context = ChatContextOptions.Toggle(
            label = stringResource(R.string.as_use_data),
            consentItems = consentItems(),
            hintWithData = stringResource(R.string.as_chat_hint_data),
        ),
    )
}
