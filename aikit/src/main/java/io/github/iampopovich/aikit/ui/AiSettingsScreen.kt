package io.github.iampopovich.aikit.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.iampopovich.aikit.R
import io.github.iampopovich.aikit.core.AiKit
import io.github.iampopovich.aikit.core.LlmProviderKind
import io.github.iampopovich.aikit.core.ModelInfo
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Connection settings: the wizard (provider -> key/URL -> check -> model from the live list) or, once saved,
 * a summary card with Change / Delete key, plus revoking data-sharing consents. No navigation or DI inside.
 */
@Composable
public fun AiSettingsScreen(kit: AiKit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val viewModel = viewModel { AiSettingsViewModel(kit.settings, kit.checker, kit.chatPrefs, kit.config.providers) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(end = 16.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.aikit_back)) }
            Text(stringResource(R.string.aikit_settings_title), style = MaterialTheme.typography.titleLarge)
        }
        if (!state.loaded) return@Column
        if (!state.editing && state.saved != null) {
            SavedSummary(state, viewModel)
        } else {
            Wizard(state, viewModel, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SavedSummary(state: AiSettingsUiState, vm: AiSettingsViewModel) {
    val saved = state.saved ?: return
    var confirmReset by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val key = stringResource(
                    when {
                        !saved.provider.usesKey -> R.string.aikit_key_none
                        saved.hasKey -> R.string.aikit_key_saved
                        saved.provider.needsKey -> R.string.aikit_key_missing
                        else -> R.string.aikit_key_none
                    },
                )
                Text("${aiProviderTitle(saved.provider)} · ${saved.model} · $key", style = MaterialTheme.typography.titleMedium)
                Text(saved.baseUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::edit) { Text(stringResource(R.string.aikit_change)) }
            if (saved.hasKey) OutlinedButton(onClick = vm::clearKey) { Text(stringResource(R.string.aikit_clear_key)) }
        }
        TextButton(onClick = { confirmReset = true }) { Text(stringResource(R.string.aikit_reset)) }
        Text(stringResource(R.string.aikit_key_storage), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ConsentSection(state, vm)
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.aikit_reset_q)) },
            confirmButton = { TextButton(onClick = { confirmReset = false; vm.reset() }) { Text(stringResource(R.string.aikit_reset)) } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.aikit_cancel)) } },
        )
    }
}

@Composable
private fun ConsentSection(state: AiSettingsUiState, vm: AiSettingsViewModel) {
    HorizontalDivider()
    Text(stringResource(R.string.aikit_consent_section), style = MaterialTheme.typography.titleSmall)
    if (state.consents.isEmpty()) {
        Text(stringResource(R.string.aikit_consent_none), style = MaterialTheme.typography.bodySmall)
    } else {
        val names = state.consents.map { k -> LlmProviderKind.entries.firstOrNull { it.name == k }?.let { aiProviderTitle(it) } ?: k }
        Text(stringResource(R.string.aikit_consent_granted, names.joinToString(", ")), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = vm::revokeConsents) { Text(stringResource(R.string.aikit_consent_revoke)) }
    }
}

@Composable
private fun Wizard(state: AiSettingsUiState, vm: AiSettingsViewModel, modifier: Modifier) {
    Column(modifier.fillMaxWidth()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
            item { ProviderStep(state.providers, state.provider, vm::selectProvider) }
            item { ConnectionStep(state, vm) }
            item { StepTitle(stringResource(R.string.aikit_step_model), enabled = state.modelStepEnabled) }
            when {
                !state.modelStepEnabled -> item {
                    Text(
                        stringResource(R.string.aikit_model_locked),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                }
                state.manualModel -> item {
                    OutlinedTextField(
                        value = state.model,
                        onValueChange = vm::selectModel,
                        label = { Text(stringResource(R.string.aikit_model_id)) },
                        placeholder = { Text(stringResource(R.string.aikit_model_id_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    )
                }
                else -> {
                    item {
                        val total = (state.check as? CheckState.Passed)?.models?.size ?: 0
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = vm::setQuery,
                            label = { Text(stringResource(R.string.aikit_model_search)) },
                            singleLine = true,
                            supportingText = { Text(stringResource(R.string.aikit_models_shown, state.visibleModels.size, total)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    items(state.visibleModels, key = { it.id }) { model ->
                        ModelRow(model, selected = model.id == state.model, onClick = { vm.selectModel(model.id) })
                    }
                }
            }
        }
        BottomBar(state, vm)
    }
}

@Composable
private fun StepTitle(text: String, enabled: Boolean = true) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun ProviderStep(providers: List<LlmProviderKind>, selected: LlmProviderKind, onProvider: (LlmProviderKind) -> Unit) {
    Column {
        StepTitle(stringResource(R.string.aikit_step_provider))
        Column(Modifier.selectableGroup()) {
            providers.forEach { kind ->
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = kind == selected, onClick = { onProvider(kind) }, role = Role.RadioButton)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = kind == selected, onClick = null)
                    Text(aiProviderTitle(kind), Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun ConnectionStep(state: AiSettingsUiState, vm: AiSettingsViewModel) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val checking = state.check is CheckState.Checking
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StepTitle(stringResource(R.string.aikit_step_connection))
        if (state.provider == LlmProviderKind.OLLAMA) {
            Text(stringResource(R.string.aikit_ollama_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.showUrlField) OutlinedTextField(
            value = state.baseUrl,
            onValueChange = vm::setBaseUrl,
            label = { Text(stringResource(R.string.aikit_api_url)) },
            placeholder = { Text("http://192.168.1.5:1234/v1") },
            isError = state.urlError != null,
            supportingText = { Text(state.urlError?.asString() ?: stringResource(R.string.aikit_api_url_help)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.showKeyField) OutlinedTextField(
            value = state.apiKey,
            onValueChange = vm::setApiKey,
            label = { Text(stringResource(if (state.provider.needsKey) R.string.aikit_api_key else R.string.aikit_api_key_optional)) },
            placeholder = { Text(stringResource(if (state.canReuseSavedKey) R.string.aikit_key_saved_hint else R.string.aikit_key_paste_hint)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.check() }),
            trailingIcon = {
                TextButton(onClick = {
                    scope.launch {
                        val text = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
                        if (!text.isNullOrBlank()) vm.setApiKey(text.trim())
                    }
                }) { Text(stringResource(R.string.aikit_paste)) }
            },
            supportingText = { Text(stringResource(R.string.aikit_key_storage_short)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = vm::check, enabled = !checking) { Text(stringResource(R.string.aikit_check)) }
            if (checking) {
                Spacer(Modifier.width(12.dp))
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.aikit_checking))
            }
        }
        when (val check = state.check) {
            is CheckState.Passed -> Text("✓ ${check.message.asString()}", color = MaterialTheme.colorScheme.primary)
            is CheckState.Failed -> Text(check.message.asString(), color = MaterialTheme.colorScheme.error)
            else -> Unit
        }
    }
}

@Composable
private fun ModelRow(model: ModelInfo, selected: Boolean, onClick: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick, role = Role.RadioButton).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null)
            Column(Modifier.padding(start = 8.dp)) {
                Text(model.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (model.recommended) FontWeight.Medium else null)
                val tags = buildList {
                    if (model.name != model.id) add(model.id)
                    model.contextLength?.let { add(stringResource(R.string.aikit_context, contextLabel(it))) }
                    if (model.isFree == true) add(stringResource(R.string.aikit_free))
                    if (model.recommended) add(stringResource(R.string.aikit_recommended))
                }
                if (tags.isNotEmpty()) {
                    Text(
                        tags.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        HorizontalDivider()
    }
}

private fun contextLabel(tokens: Long): String = when {
    tokens >= 1_000_000 && tokens % 1_000_000 < 50_000 -> "${tokens / 1_000_000}M"
    tokens >= 1_000_000 -> String.format(Locale.getDefault(), "%.1fM", tokens / 1_000_000.0)
    tokens >= 1_000 -> "${tokens / 1_000}K"
    else -> tokens.toString()
}

@Composable
private fun BottomBar(state: AiSettingsUiState, vm: AiSettingsViewModel) {
    Surface(tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (state.model.isNotBlank() && state.modelStepEnabled) stringResource(R.string.aikit_model_selected, state.model)
                else stringResource(R.string.aikit_model_none),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (state.saved != null) TextButton(onClick = vm::cancelEdit) { Text(stringResource(R.string.aikit_cancel)) }
            Button(onClick = vm::save, enabled = state.canSave) { Text(stringResource(R.string.aikit_save)) }
        }
    }
}
