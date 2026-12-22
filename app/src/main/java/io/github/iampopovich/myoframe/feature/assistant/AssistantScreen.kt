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
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.School
import io.github.iampopovich.myoframe.wellbeing.PromptBudget
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.res.pluralStringResource
import io.github.iampopovich.myoframe.ui.components.SectionHeader
import io.github.iampopovich.myoframe.ui.components.appLocale
import io.github.iampopovich.myoframe.wellbeing.AnalysisPeriod
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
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
import io.github.iampopovich.aikit.agent.Agent
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.core.LlmSettings
import io.github.iampopovich.aikit.ui.AiChatController
import io.github.iampopovich.aikit.ui.AiChatScreen
import io.github.iampopovich.aikit.ui.AiConsentDialog
import io.github.iampopovich.aikit.ui.AiMarkdown
import io.github.iampopovich.aikit.ui.AiSettingsScreen
import io.github.iampopovich.aikit.ui.ChatContextOptions
import io.github.iampopovich.aikit.ui.agentToolLabels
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
    val agent: Agent,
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
    stringResource(R.string.as_consent_profile),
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
    onProfile: () -> Unit = {},
    onMemory: () -> Unit = {},
    onSkills: () -> Unit = {},
    onArtifacts: () -> Unit = {},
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
    state.tooLarge?.let { large -> TooLargeDialog(large, onShorter = session::sendShorter, onCancel = session::cancelLarge) }

    LazyColumn(modifier.fillMaxSize()) {
        when (val c = connection) {
            Connection.Loading -> Unit
            Connection.NotConfigured -> item { IntroCard(onSettings) }
            is Connection.Configured -> item { AnalysisCard(c.settings, state, session, onSettings, onOpenReport) }
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.as_chat)) },
                leadingContent = { Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onChat),
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.profile_title)) },
                supportingContent = { Text(stringResource(R.string.profile_entry_hint)) },
                leadingContent = { Icon(Icons.Outlined.Person, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onProfile),
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(io.github.iampopovich.aikit.R.string.aikit_memory_title)) },
                supportingContent = { Text(stringResource(R.string.memory_entry_hint)) },
                leadingContent = { Icon(Icons.Outlined.Psychology, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onMemory),
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(io.github.iampopovich.aikit.R.string.aikit_skills_title)) },
                supportingContent = { Text(stringResource(R.string.as_skills_hint)) },
                leadingContent = { Icon(Icons.Outlined.School, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onSkills),
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(io.github.iampopovich.aikit.R.string.aikit_artifacts_title)) },
                supportingContent = { Text(stringResource(R.string.as_artifacts_hint)) },
                leadingContent = { Icon(Icons.Outlined.Checklist, contentDescription = null) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onArtifacts),
            )
        }
        item { HorizontalDivider() }
        item { SectionHeader(stringResource(R.string.as_history)) }
        if (reports.isEmpty()) {
            item { ListItem(headlineContent = { Text(stringResource(R.string.as_history_empty)) }) }
        }
        items(reports, key = { it.id }) { r ->
            ListItem(
                headlineContent = { Text(formatAt(r.at, appLocale())) },
                supportingContent = { Text(r.provider, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = { Icon(Icons.Outlined.Description, contentDescription = null) },
                trailingContent = { IconButton(onClick = { confirmDelete = r }) { Icon(Icons.Outlined.Delete, contentDescription = stringResource(R.string.delete)) } },
                modifier = Modifier.clickable { onOpenReport(r.id) },
            )
        }
        item { ListItem(headlineContent = { Text(stringResource(R.string.as_disclaimer), style = MaterialTheme.typography.bodySmall) }) }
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
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.as_intro_title), style = MaterialTheme.typography.titleMedium) },
            supportingContent = { Text(stringResource(R.string.as_intro_text)) },
            leadingContent = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.End) {
            Button(onClick = onConnect) { Text(stringResource(R.string.as_connect)) }
        }
    }
}

/** Label of an analysis period in its own unit ("30 days", "3 months"). */
@Composable
private fun periodLabel(p: AnalysisPeriod): String = when (p) {
    is AnalysisPeriod.Days -> pluralStringResource(R.plurals.as_days, p.days, p.days)
    is AnalysisPeriod.Months -> pluralStringResource(R.plurals.as_months, p.months, p.months)
}

/**
 * One-tap analysis: period as a segmented button, Start / Stop, live text while streaming, and a
 * compact "Saved — open" item once the answer is stored (the full text lives in the report).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnalysisCard(settings: LlmSettings, state: AnalysisState, session: AssistantSession, onSettings: () -> Unit, onOpenReport: (Long) -> Unit) {
    val itemColors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.as_analysis), style = MaterialTheme.typography.titleMedium) },
            supportingContent = { Text(stringResource(R.string.as_analysis_hint, aiProviderTitle(settings.provider), settings.model)) },
            leadingContent = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null) },
            colors = itemColors,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            AnalysisPeriod.CHOICES.forEachIndexed { i, p ->
                SegmentedButton(
                    selected = state.period == p,
                    onClick = { session.setPeriod(p) },
                    enabled = !state.running,
                    shape = SegmentedButtonDefaults.itemShape(i, AnalysisPeriod.CHOICES.size),
                    label = { Text(periodLabel(p)) },
                )
            }
        }
        if (state.running) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.as_running)) },
                leadingContent = { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) },
                trailingContent = { OutlinedButton(onClick = session::stop) { Text(stringResource(R.string.as_stop)) } },
                colors = itemColors,
            )
        } else {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.End) {
                Button(onClick = session::start) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.as_start), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
        }
        state.error?.let { e ->
            ListItem(
                headlineContent = { Text(aiErrorMessage(e), color = MaterialTheme.colorScheme.error) },
                trailingContent = { TextButton(onClick = onSettings) { Text(stringResource(R.string.as_settings)) } },
                colors = itemColors,
            )
        }
        if (state.empty) {
            ListItem(
                headlineContent = { Text(stringResource(R.string.as_empty_period)) },
                leadingContent = { Icon(Icons.Outlined.Info, contentDescription = null) },
                colors = itemColors,
            )
        }
        state.notEnoughSince?.let { since ->
            val date = since.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(appLocale()))
            ListItem(
                headlineContent = { Text(stringResource(R.string.as_not_enough, periodLabel(state.period), date)) },
                leadingContent = { Icon(Icons.Outlined.Info, contentDescription = null) },
                colors = itemColors,
            )
        }
        if (state.text.isNotEmpty() && (state.running || state.stopped)) {
            HorizontalDivider()
            AiMarkdown(state.text, streaming = state.running, modifier = Modifier.padding(16.dp))
        }
        val saved = state.savedId
        when {
            state.stopped -> ListItem(headlineContent = { Text(stringResource(R.string.as_stopped)) }, colors = itemColors)
            saved != null -> ListItem(
                headlineContent = { Text(stringResource(R.string.as_saved_open), color = MaterialTheme.colorScheme.primary) },
                leadingContent = { Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                trailingContent = { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null) },
                colors = itemColors,
                modifier = Modifier.clickable { onOpenReport(saved) },
            )
        }
        if (!state.running && (state.stopped || state.error != null || saved != null || state.empty || state.notEnoughSince != null)) {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = session::dismiss) { Text(stringResource(R.string.as_hide)) }
            }
        }
    }
}

/** Warning before a very large request: send a shorter period of the same unit, or cancel. */
@Composable
private fun TooLargeDialog(large: TooLarge, onShorter: () -> Unit, onCancel: () -> Unit) {
    val locale = appLocale()
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.as_too_large_title)) },
        text = {
            Text(
                stringResource(R.string.as_too_large_text, "%,d".format(locale, large.tokens), "%,d".format(locale, PromptBudget.MAX_TOKENS)) +
                    if (large.fit == null) "\n\n" + stringResource(R.string.as_too_large_none) else "",
            )
        },
        confirmButton = {
            when (val fit = large.fit) {
                is AnalysisPeriod.Days -> TextButton(onClick = onShorter) { Text(pluralStringResource(R.plurals.as_too_large_send, fit.days, fit.days)) }
                is AnalysisPeriod.Months -> TextButton(onClick = onShorter) { Text(pluralStringResource(R.plurals.as_too_large_send_months, fit.months, fit.months)) }
                null -> Unit
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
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
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    ListItem(
                        headlineContent = { Text(formatAt(r.at, appLocale())) },
                        supportingContent = { Text(r.provider) },
                        leadingContent = { Icon(Icons.Outlined.Description, contentDescription = null) },
                    )
                }
                item { AiMarkdown(r.response, modifier = Modifier.padding(horizontal = 16.dp)) }
                item { ListItem(headlineContent = { Text(stringResource(R.string.as_disclaimer), style = MaterialTheme.typography.bodySmall) }) }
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
    val catalog = stringResource(R.string.as_tool_exercises)
    AiChatScreen(
        controller = viewModel.chat,
        onOpenSettings = onSettings,
        onBack = onBack,
        context = ChatContextOptions.Toggle(
            label = stringResource(R.string.as_use_data),
            consentItems = consentItems(),
            hintWithData = stringResource(R.string.as_chat_hint_data),
        ),
        toolLabel = agentToolLabels(viewModel.agent) { if (it == FIND_EXERCISES) catalog else it },
    )
}
