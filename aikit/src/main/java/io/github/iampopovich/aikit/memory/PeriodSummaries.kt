package io.github.iampopovich.aikit.memory

import io.github.iampopovich.aikit.core.ChatMessage
import io.github.iampopovich.aikit.core.LlmGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * A summary the model wrote for one chunk of the host's records. [key] identifies the chunk (e.g. "2026-08"),
 * [from]/[to] are the host's period labels, [text] is the model's reply as is. [fingerprint] tells whether the
 * chunk changed since (then the summary is written again).
 */
@Serializable
public data class PeriodSummary(
    val key: String,
    val from: String,
    val to: String,
    val text: String,
    val at: Long,
    val fingerprint: String,
)

public interface PeriodSummaryStore {
    /** Every summary, oldest period first (by [PeriodSummary.from]). */
    public fun all(): Flow<List<PeriodSummary>>
    public suspend fun list(): List<PeriodSummary>
    public suspend fun get(key: String): PeriodSummary?
    public suspend fun put(summary: PeriodSummary)
    public suspend fun clear()
}

internal class FilePeriodSummaryStore(private val file: File) : PeriodSummaryStore {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(PeriodSummary.serializer())
    private val cache = MutableStateFlow<List<PeriodSummary>?>(null)

    private fun read(): List<PeriodSummary> = cache.value ?: (
        file.takeIf { it.exists() }?.let { f -> runCatching { json.decodeFromString(serializer, f.readText()) }.getOrNull() }.orEmpty()
        ).also { cache.value = it }

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) { mutex.withLock { block() } }

    override fun all(): Flow<List<PeriodSummary>> = cache.onStart { locked { read() } }.map { it.orEmpty() }

    override suspend fun list(): List<PeriodSummary> = locked { read() }

    override suspend fun get(key: String): PeriodSummary? = locked { read().firstOrNull { it.key == key } }

    override suspend fun put(summary: PeriodSummary) = locked {
        val next = (read().filter { it.key != summary.key } + summary).sortedBy { it.from }
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(serializer, next))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
        cache.value = next
    }

    override suspend fun clear() = locked {
        file.delete()
        cache.value = emptyList()
    }
}

/**
 * Lazy period summaries: the host asks for the summary of a chunk when it needs one; a stored summary of the
 * same chunk is returned as is, otherwise one call with the host's [instruction] writes it and it is stored
 * verbatim. Consent-gated like the memory; a failure returns null (the host goes on without it).
 */
public class PeriodSummarizer(
    private val gateway: LlmGateway,
    private val store: PeriodSummaryStore,
    private val gate: MemoryConsentGate,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    public suspend fun summary(key: String, from: String, to: String, chunk: String, instruction: String): PeriodSummary? {
        val fingerprint = fingerprint(chunk)
        store.get(key)?.takeIf { it.fingerprint == fingerprint }?.let { return it }
        return try {
            if (!gate.allows(gateway.provider())) return null
            val reply = StringBuilder()
            gateway.stream(instruction, listOf(ChatMessage(ChatMessage.Role.USER, chunk))).collect { reply.append(it) }
            val text = reply.toString().trim().takeIf { it.isNotEmpty() } ?: return null
            PeriodSummary(key, from, to, text, clock(), fingerprint).also { store.put(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    public companion object {
        /** Identity of a chunk's text (length + hash): a changed chunk gets a new summary. */
        public fun fingerprint(chunk: String): String = "${chunk.length}:${chunk.hashCode().toUInt().toString(16)}"
    }
}
