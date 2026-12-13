package io.github.iampopovich.aikit.ui

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.iampopovich.aikit.R
import io.github.iampopovich.aikit.core.ConnectionCheck
import io.github.iampopovich.aikit.core.LlmException
import io.github.iampopovich.aikit.core.LlmProblem
import io.github.iampopovich.aikit.core.LlmProviderKind
import io.github.iampopovich.aikit.core.NetworkProblem
import io.github.iampopovich.aikit.core.ProviderInfo
import io.github.iampopovich.aikit.core.UrlProblem

/** Text resolved in the composition: view models hold ids, never strings. */
internal sealed interface UiText {
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    data class Plural(@PluralsRes val id: Int, val count: Int) : UiText
    data class Raw(val text: String) : UiText

    @Composable
    fun asString(): String = when (this) {
        is Res -> stringResource(id, *args.map { if (it is UiText) it.asString() else it }.toTypedArray())
        is Plural -> pluralStringResource(id, count, count)
        is Raw -> text
    }
}

/** AI errors and provider names in the app language. */
internal object AiTexts {
    fun error(e: Throwable): UiText {
        if (e !is LlmException) return e.message?.let { UiText.Raw(it) } ?: UiText.Res(R.string.aikit_error_generic)
        val text = when (val p = e.problem) {
            LlmProblem.NotConfigured -> UiText.Res(R.string.aikit_err_not_configured)
            LlmProblem.KeyMissing -> UiText.Res(R.string.aikit_err_key_missing)
            LlmProblem.UrlMissing -> UiText.Res(R.string.aikit_err_url_missing)
            is LlmProblem.InvalidUrl -> UiText.Res(R.string.aikit_err_invalid_url)
            LlmProblem.Unauthorized -> UiText.Res(R.string.aikit_err_401)
            LlmProblem.Forbidden -> UiText.Res(R.string.aikit_err_403)
            LlmProblem.PaymentRequired -> UiText.Res(R.string.aikit_err_402)
            LlmProblem.NotFound -> UiText.Res(R.string.aikit_err_404)
            LlmProblem.RateLimited -> UiText.Res(R.string.aikit_err_429)
            is LlmProblem.ServerDown -> UiText.Res(R.string.aikit_err_server, listOf(p.status))
            is LlmProblem.Rejected -> UiText.Res(R.string.aikit_err_rejected, listOf(p.status))
            LlmProblem.Network -> UiText.Res(R.string.aikit_err_network)
            is LlmProblem.Other -> UiText.Res(R.string.aikit_err_other, listOf(p.detail))
        }
        val detail = e.serverDetail
        return if (detail.isNullOrBlank()) text else UiText.Res(R.string.aikit_err_with_server, listOf(text, detail))
    }

    fun check(result: ConnectionCheck, provider: LlmProviderKind): UiText? = when (result) {
        is ConnectionCheck.Ok ->
            if (result.listed) UiText.Plural(R.plurals.aikit_check_ok, result.models.size) else UiText.Res(R.string.aikit_check_unlisted)
        ConnectionCheck.NoModels ->
            if (provider == LlmProviderKind.OLLAMA) UiText.Res(R.string.aikit_err_ollama_empty) else UiText.Res(R.string.aikit_err_empty_catalog)
        ConnectionCheck.KeyMissing -> UiText.Res(R.string.aikit_err_key_missing_check)
        is ConnectionCheck.InvalidUrl -> url(result.problem)
        is ConnectionCheck.Unauthorized -> UiText.Res(R.string.aikit_check_401).withDetail(result.detail)
        is ConnectionCheck.Blocked -> UiText.Res(R.string.aikit_check_403).withDetail(result.detail)
        is ConnectionCheck.Unreachable -> UiText.Res(R.string.aikit_check_unreachable, listOf(network(result.problem, result.detail)))
        is ConnectionCheck.Failed -> UiText.Res(R.string.aikit_check_status, listOf(result.status)).withDetail(result.detail)
    }

    /** The server's own reason is shown verbatim after our localized explanation. */
    private fun UiText.withDetail(detail: String?): UiText =
        if (detail.isNullOrBlank()) this else UiText.Res(R.string.aikit_with_detail, listOf(this, UiText.Raw(detail)))

    fun url(problem: UrlProblem): UiText = UiText.Res(
        when (problem) {
            UrlProblem.EMPTY -> R.string.aikit_url_empty
            UrlProblem.WHITESPACE -> R.string.aikit_url_whitespace
            UrlProblem.MALFORMED -> R.string.aikit_url_malformed
            UrlProblem.SCHEME -> R.string.aikit_url_scheme
            UrlProblem.PORT -> R.string.aikit_url_port
            UrlProblem.NO_HOST -> R.string.aikit_url_no_host
            UrlProblem.QUERY -> R.string.aikit_url_query
            UrlProblem.PUBLIC_HTTP -> R.string.aikit_url_public_http
        },
    )

    private fun network(problem: NetworkProblem, detail: String?): UiText = when (problem) {
        NetworkProblem.NO_API -> UiText.Res(R.string.aikit_net_no_api)
        NetworkProblem.NOT_API -> UiText.Res(R.string.aikit_net_not_api)
        NetworkProblem.DNS -> UiText.Res(R.string.aikit_net_dns)
        NetworkProblem.CLEARTEXT -> UiText.Res(R.string.aikit_net_cleartext)
        NetworkProblem.CONNECT -> UiText.Res(R.string.aikit_net_connect)
        NetworkProblem.TIMEOUT -> UiText.Res(R.string.aikit_net_timeout)
        NetworkProblem.TLS -> UiText.Res(R.string.aikit_net_tls)
        NetworkProblem.OTHER -> detail?.takeIf { it.isNotBlank() }?.let { UiText.Raw(it) } ?: UiText.Res(R.string.aikit_check_unreachable_hint)
    }
}

/** AI request error in the app language (the provider's own reason appended verbatim). */
@Composable
public fun aiErrorMessage(error: Throwable): String = AiTexts.error(error).asString()

/** Provider name: brand names as they are, only "Other" is localized. */
@Composable
public fun aiProviderTitle(kind: LlmProviderKind): String =
    if (kind == LlmProviderKind.OTHER) stringResource(R.string.aikit_provider_other) else kind.title

@Composable
public fun aiProviderTitle(provider: ProviderInfo): String =
    LlmProviderKind.entries.firstOrNull { it.name == provider.key }?.let { aiProviderTitle(it) } ?: provider.title
