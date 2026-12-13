package io.github.iampopovich.aikit.memory

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * One saved state of a memory document. [text] is stored exactly as written (by the model or by the user's
 * edit); the kit never rewrites it. Ids grow with every version of the store.
 */
@Serializable
public data class MemoryVersion(
    val id: Long,
    val text: String,
    val at: Long,
    val source: Source,
) {
    public enum class Source {
        /** Written by the model after an answer ([MemoryUpdater]). */
        UPDATE,
        /** The user deleted a line on the memory screen. */
        EDIT,
        /** The user restored an older version. */
        RESTORE,
    }

    /** Non-blank lines, as shown on the memory screen. */
    val lines: List<String> get() = text.lines().filter { it.isNotBlank() }
}

/**
 * On-device memory of the assistant: verbatim text documents with a version history (newest first),
 * rollback and "clear all". The host decides what goes in by its update instruction; the kit only stores.
 */
public interface MemoryStore {
    /** Versions of [document], newest first; the first one is the current memory. */
    public fun versions(document: String = MAIN): Flow<List<MemoryVersion>>

    public suspend fun current(document: String = MAIN): MemoryVersion?

    /** Saves [text] as the new current version; null when it equals the current text (nothing saved). */
    public suspend fun save(text: String, source: MemoryVersion.Source, document: String = MAIN): MemoryVersion?

    /** Makes an older version current again by saving a copy of it (the history is kept). */
    public suspend fun restore(versionId: Long, document: String = MAIN): MemoryVersion?

    /** Deletes one line (index in [MemoryVersion.lines]) of the current version; saved as a new version. */
    public suspend fun removeLine(index: Int, document: String = MAIN): MemoryVersion?

    /** Every document and every version. */
    public suspend fun clearAll()

    /** All documents with their versions (newest first), for the host's export. */
    public suspend fun all(): Map<String, List<MemoryVersion>>

    public companion object {
        public const val MAIN: String = "main"
        /** Older versions beyond this are dropped. */
        public const val MAX_VERSIONS: Int = 30
    }
}

@Serializable
private data class MemoryFile(val nextId: Long = 1, val documents: Map<String, List<MemoryVersion>> = emptyMap())

/** One small JSON file in the app's private files dir (written atomically through a temp file). */
internal class FileMemoryStore(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxVersions: Int = MemoryStore.MAX_VERSIONS,
) : MemoryStore {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = MutableStateFlow<MemoryFile?>(null)

    private fun read(): MemoryFile = cache.value ?: (
        file.takeIf { it.exists() }?.let { f -> runCatching { json.decodeFromString(MemoryFile.serializer(), f.readText()) }.getOrNull() }
            ?: MemoryFile()
        ).also { cache.value = it }

    private fun write(m: MemoryFile) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(MemoryFile.serializer(), m))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
        cache.value = m
    }

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) { mutex.withLock { block() } }

    override fun versions(document: String): Flow<List<MemoryVersion>> =
        cache.onStart { locked { read() } }.map { it?.documents?.get(document).orEmpty() }

    override suspend fun current(document: String): MemoryVersion? = locked { read().documents[document]?.firstOrNull() }

    private fun MemoryFile.saving(document: String, text: String, source: MemoryVersion.Source): Pair<MemoryFile, MemoryVersion?> {
        val list = documents[document].orEmpty()
        if (list.firstOrNull()?.text == text) return this to null
        val v = MemoryVersion(nextId, text, clock(), source)
        return copy(nextId = nextId + 1, documents = documents + (document to (listOf(v) + list).take(maxVersions))) to v
    }

    override suspend fun save(text: String, source: MemoryVersion.Source, document: String): MemoryVersion? = locked {
        val (m, v) = read().saving(document, text, source)
        if (v != null) write(m)
        v
    }

    override suspend fun restore(versionId: Long, document: String): MemoryVersion? = locked {
        val m = read()
        val old = m.documents[document]?.firstOrNull { it.id == versionId } ?: return@locked null
        val (next, v) = m.saving(document, old.text, MemoryVersion.Source.RESTORE)
        if (v != null) write(next)
        v
    }

    override suspend fun removeLine(index: Int, document: String): MemoryVersion? = locked {
        val m = read()
        val cur = m.documents[document]?.firstOrNull() ?: return@locked null
        val lines = cur.lines
        if (index !in lines.indices) return@locked null
        val (next, v) = m.saving(document, lines.filterIndexed { i, _ -> i != index }.joinToString("\n"), MemoryVersion.Source.EDIT)
        if (v != null) write(next)
        v
    }

    override suspend fun clearAll() = locked {
        file.delete()
        cache.value = MemoryFile()
    }

    override suspend fun all(): Map<String, List<MemoryVersion>> = locked { read().documents }
}
