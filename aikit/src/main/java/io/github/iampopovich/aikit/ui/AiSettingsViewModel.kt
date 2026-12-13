package io.github.iampopovich.aikit.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.iampopovich.aikit.core.ChatPrefs
import io.github.iampopovich.aikit.core.ConnectionCheck
import io.github.iampopovich.aikit.core.ConnectionChecker
import io.github.iampopovich.aikit.core.EndpointUrl
import io.github.iampopovich.aikit.core.LlmProviderKind
import io.github.iampopovich.aikit.core.LlmSettingsStore
import io.github.iampopovich.aikit.core.ModelInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface CheckState {
    data object Idle : CheckState
    data object Checking : CheckState

    /** [listed] = false: the custom server returned no list, the model id is typed in. */
    data class Passed(val models: List<ModelInfo>, val listed: Boolean, val message: UiText) : CheckState
    data class Failed(val message: UiText) : CheckState
}

internal data class SavedConfig(val provider: LlmProviderKind, val model: String, val baseUrl: String, val hasKey: Boolean)

/**
 * Connection wizard: provider -> key (+ URL only for Other) -> check (proves the key, loads the live catalog)
 * -> model -> save. The model step opens only after a passed check; editing provider/URL/key resets it.
 */
internal data class AiSettingsUiState(
    val loaded: Boolean = false,
    val providers: List<LlmProviderKind> = LlmProviderKind.entries,
    val saved: SavedConfig? = null,
    val editing: Boolean = true,
    val provider: LlmProviderKind = LlmProviderKind.DEFAULT,
    val baseUrl: String = "",
    val apiKey: String = "",
    val urlError: UiText? = null,
    val check: CheckState = CheckState.Idle,
    val query: String = "",
    val model: String = "",
    val busy: Boolean = false,
    /** Providers the user allowed to receive the app's data. */
    val consents: Set<String> = emptySet(),
) {
    /** Empty key field = keep the saved key (same provider only). */
    val canReuseSavedKey: Boolean get() = saved?.hasKey == true && saved.provider == provider
    val showKeyField: Boolean get() = provider.usesKey
    val showUrlField: Boolean get() = provider == LlmProviderKind.OTHER
    val modelStepEnabled: Boolean get() = check is CheckState.Passed
    val manualModel: Boolean get() = (check as? CheckState.Passed)?.listed == false
    val canSave: Boolean get() = check is CheckState.Passed && model.isNotBlank() && !busy

    val visibleModels: List<ModelInfo>
        get() {
            val models = (check as? CheckState.Passed)?.models.orEmpty()
            val q = query.trim().lowercase()
            if (q.isEmpty()) return models
            return models.filter { q in it.id.lowercase() || q in it.name.lowercase() }
        }
}

internal class AiSettingsViewModel(
    private val store: LlmSettingsStore,
    private val checker: ConnectionChecker,
    private val prefs: ChatPrefs,
    providers: List<LlmProviderKind>,
) : ViewModel() {
    private val _state = MutableStateFlow(
        AiSettingsUiState(providers = providers, provider = providers.firstOrNull() ?: LlmProviderKind.DEFAULT),
    )
    val state: StateFlow<AiSettingsUiState> = _state.asStateFlow()
    private var checkJob: Job? = null

    init {
        viewModelScope.launch {
            val saved = store.settings.first()?.let { SavedConfig(it.provider, it.model, it.baseUrl, it.hasKey) }
            _state.update { it.copy(loaded = true, saved = saved, editing = saved == null) }
        }
        viewModelScope.launch { prefs.consents.collect { c -> _state.update { it.copy(consents = c) } } }
    }

    /** Everything proven applied to the old address/key: drop the check and the model choice. */
    private fun AiSettingsUiState.invalidated() = copy(check = CheckState.Idle, model = "", query = "", urlError = null)

    private fun edit(transform: AiSettingsUiState.() -> AiSettingsUiState) {
        checkJob?.cancel()
        _state.update { it.transform().invalidated() }
    }

    fun selectProvider(provider: LlmProviderKind) {
        if (provider == _state.value.provider) return
        edit { copy(provider = provider, baseUrl = "", apiKey = "") }
    }

    fun setBaseUrl(value: String) = edit { copy(baseUrl = value) }

    fun setApiKey(value: String) = edit { copy(apiKey = value) }

    fun setQuery(value: String) = _state.update { it.copy(query = value) }

    fun selectModel(id: String) = _state.update { if (it.modelStepEnabled) it.copy(model = id.trim()) else it }

    fun check() {
        val s = _state.value
        if (s.check is CheckState.Checking) return
        val url = if (s.provider != LlmProviderKind.OTHER) {
            null
        } else {
            when (val v = EndpointUrl.validate(s.baseUrl)) {
                is EndpointUrl.Result.Invalid -> {
                    _state.update { it.copy(urlError = AiTexts.url(v.problem), check = CheckState.Idle) }
                    return
                }
                is EndpointUrl.Result.Valid -> v.url
            }
        }
        // A model chosen before the check (the saved one on "Change") stays if the server still lists it.
        val previousModel = s.model.ifBlank { s.saved?.takeIf { it.provider == s.provider }?.model.orEmpty() }
        _state.update { it.copy(urlError = null, check = CheckState.Checking, model = "") }
        checkJob = viewModelScope.launch {
            val key = if (!s.provider.usesKey) {
                null
            } else {
                s.apiKey.trim().ifBlank { if (s.canReuseSavedKey) store.apiKey().orEmpty() else "" }.ifBlank { null }
            }
            val result = checker.check(s.provider, url, key)
            _state.update { current ->
                val message = AiTexts.check(result, s.provider) ?: UiText.Raw("")
                val next = when (result) {
                    is ConnectionCheck.Ok -> CheckState.Passed(result.models, result.listed, message)
                    else -> CheckState.Failed(message)
                }
                val keep = (next as? CheckState.Passed)?.let { p ->
                    previousModel.takeIf { m -> m.isNotBlank() && (!p.listed || p.models.any { it.id == m }) }
                }
                current.copy(
                    check = next,
                    model = keep.orEmpty(),
                    urlError = (result as? ConnectionCheck.InvalidUrl)?.problem?.let(AiTexts::url),
                )
            }
        }
    }

    fun save() {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val url = if (s.provider == LlmProviderKind.OTHER) (EndpointUrl.validate(s.baseUrl) as? EndpointUrl.Result.Valid)?.url else null
            store.save(s.provider, s.model, url, s.apiKey)
            val saved = store.settings.first()?.let { SavedConfig(it.provider, it.model, it.baseUrl, it.hasKey) }
            _state.update { it.copy(saved = saved, editing = false, apiKey = "", busy = false) }
        }
    }

    /** Open the wizard with the saved provider and address; the check must pass again. */
    fun edit() {
        val saved = _state.value.saved ?: return
        checkJob?.cancel()
        _state.update {
            it.copy(
                editing = true,
                provider = saved.provider,
                baseUrl = if (saved.provider == LlmProviderKind.OTHER) saved.baseUrl else "",
                apiKey = "",
            ).invalidated().copy(model = saved.model)
        }
    }

    fun cancelEdit() {
        if (_state.value.saved == null) return
        checkJob?.cancel()
        _state.update { it.copy(editing = false, apiKey = "").invalidated() }
    }

    fun clearKey() {
        viewModelScope.launch {
            store.clearKey()
            _state.update { it.copy(saved = it.saved?.copy(hasKey = false)) }
        }
    }

    /** Forget provider, address, model and key; back to the wizard. */
    fun reset() {
        checkJob?.cancel()
        viewModelScope.launch {
            store.clear()
            _state.update {
                AiSettingsUiState(
                    loaded = true,
                    providers = it.providers,
                    provider = it.providers.firstOrNull() ?: LlmProviderKind.DEFAULT,
                    consents = it.consents,
                )
            }
        }
    }

    fun revokeConsents() {
        viewModelScope.launch { prefs.revokeConsents() }
    }
}
