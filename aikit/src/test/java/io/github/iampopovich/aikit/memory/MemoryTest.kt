package io.github.iampopovich.aikit.memory

import io.github.iampopovich.aikit.core.ChatEvent
import io.github.iampopovich.aikit.core.ChatMessage
import io.github.iampopovich.aikit.core.ChatPrefs
import io.github.iampopovich.aikit.core.LlmException
import io.github.iampopovich.aikit.core.LlmGateway
import io.github.iampopovich.aikit.core.LlmProblem
import io.github.iampopovich.aikit.core.ProviderInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** Fake gateway: records every call, answers with [reply] (or throws [error]). */
private class FakeGateway(var reply: String = "", var error: Exception? = null, var provider: ProviderInfo? = ProviderInfo("P", "Provider", "m")) : LlmGateway {
    val calls = mutableListOf<Pair<String, List<ChatMessage>>>()
    override fun stream(system: String, history: List<ChatMessage>): Flow<String> = flow {
        calls += system to history
        error?.let { throw it }
        reply.chunked(5).forEach { emit(it) }
    }
    override fun chat(conversationId: String, userText: String, useContext: Boolean): Flow<ChatEvent> = emptyFlow()
    override suspend fun history(conversationId: String): List<ChatMessage> = emptyList()
    override suspend fun deleteConversation(conversationId: String) = Unit
    override suspend fun provider(): ProviderInfo? = provider
}

private class FakePrefs(consented: Set<String> = setOf("P")) : ChatPrefs {
    override val consents = MutableStateFlow(consented)
    override suspend fun hasConsent(providerKey: String) = providerKey in consents.value
    override suspend fun grantConsent(providerKey: String) { consents.value += providerKey }
    override suspend fun revokeConsent(providerKey: String) { consents.value -= providerKey }
    override suspend fun revokeConsents() { consents.value = emptySet() }
    override suspend fun useContext(): Boolean? = null
    override suspend fun setUseContext(enabled: Boolean) = Unit
    override suspend fun conversationId(): String? = null
    override suspend fun setConversationId(id: String) = Unit
}

class MemoryTest {
    private fun store(max: Int = MemoryStore.MAX_VERSIONS): FileMemoryStore {
        var t = 1000L
        return FileMemoryStore(Files.createTempDirectory("mem").resolve("m/memory.json").toFile(), clock = { t++ }, maxVersions = max)
    }

    private val texts = MemoryUpdateTexts("INSTR", "CURRENT:", "(empty)", "DATA:", "REQUEST:", "ANSWER:")

    @Test
    fun `store keeps verbatim versions newest first, skips unchanged, survives reload`() = runBlocking {
        val dir = Files.createTempDirectory("mem").resolve("memory.json").toFile()
        val s = FileMemoryStore(dir)
        val v1 = s.save("  line one\n\nline two  ", MemoryVersion.Source.UPDATE)!!
        assertNull(s.save("  line one\n\nline two  ", MemoryVersion.Source.UPDATE))
        val v2 = s.save("line three", MemoryVersion.Source.UPDATE)!!
        assertEquals(listOf(v2.id, v1.id), s.versions().first().map { it.id })
        assertEquals("  line one\n\nline two  ", s.versions().first()[1].text)
        assertEquals(listOf("  line one", "line two  "), v1.lines)
        // A fresh store on the same file reads the same history.
        assertEquals(listOf(v2.id, v1.id), FileMemoryStore(dir).versions().first().map { it.id })
    }

    @Test
    fun `restore saves a copy of an old version, removeLine saves an edit, clearAll drops everything`() = runBlocking {
        val s = store()
        val v1 = s.save("a\nb\nc", MemoryVersion.Source.UPDATE)!!
        s.save("x", MemoryVersion.Source.UPDATE)
        val r = s.restore(v1.id)!!
        assertEquals("a\nb\nc", r.text)
        assertEquals(MemoryVersion.Source.RESTORE, r.source)
        assertEquals(3, s.versions().first().size)
        val e = s.removeLine(1)!!
        assertEquals("a\nc", e.text)
        assertEquals(MemoryVersion.Source.EDIT, e.source)
        assertNull(s.removeLine(5))
        s.clearAll()
        assertTrue(s.versions().first().isEmpty())
        assertNull(s.current())
        assertTrue(s.all().isEmpty())
    }

    @Test
    fun `history is capped`() = runBlocking {
        val s = store(max = 3)
        (1..5).forEach { s.save("v$it", MemoryVersion.Source.UPDATE) }
        assertEquals(listOf("v5", "v4", "v3"), s.versions().first().map { it.text })
    }

    @Test
    fun `updater saves the reply verbatim and sends current memory, context, request and answer`() = runBlocking {
        val s = store()
        s.save("old fact", MemoryVersion.Source.UPDATE)
        val g = FakeGateway(reply = "  new fact 1\nnew fact 2\n")
        val u = MemoryUpdater(g, s, MemoryConsentGate(FakePrefs()), CoroutineScope(Dispatchers.Unconfined))
        val r = u.update(MemoryExchange("the question", "the answer", context = "raw data"), texts)
        assertTrue(r is MemoryUpdateResult.Updated)
        assertEquals("new fact 1\nnew fact 2", s.current()!!.text)
        val (system, msgs) = g.calls.single()
        assertEquals("INSTR", system)
        assertEquals("CURRENT:\nold fact\n\nDATA:\nraw data\n\nREQUEST:\nthe question\n\nANSWER:\nthe answer", msgs.single().text)
    }

    @Test
    fun `updater failure never throws and leaves the memory as it was`() = runBlocking {
        val s = store()
        s.save("keep me", MemoryVersion.Source.UPDATE)
        val g = FakeGateway(error = LlmException(LlmProblem.Network))
        val u = MemoryUpdater(g, s, MemoryConsentGate(FakePrefs()), CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        val r = u.update(MemoryExchange("q", "a"), texts)
        assertTrue(r is MemoryUpdateResult.Failed)
        assertEquals("keep me", s.current()!!.text)
        // An empty reply is a failure too, not an empty memory.
        g.error = null
        g.reply = "   "
        assertTrue(u.update(MemoryExchange("q", "a"), texts) is MemoryUpdateResult.Failed)
        assertEquals("keep me", s.current()!!.text)
        // launch(): the background job finishes normally, the result is published.
        u.launch(MemoryExchange("q", "a"), texts).join()
        assertTrue(u.last.value is MemoryUpdateResult.Failed)
    }

    @Test
    fun `consent gate - no consent or no provider sends nothing`() = runBlocking {
        val s = store()
        val g = FakeGateway(reply = "fact")
        val u = MemoryUpdater(g, s, MemoryConsentGate(FakePrefs(consented = emptySet())), CoroutineScope(Dispatchers.Unconfined))
        assertEquals(MemoryUpdateResult.Skipped, u.update(MemoryExchange("q", "a"), texts))
        g.provider = null
        val u2 = MemoryUpdater(g, s, MemoryConsentGate(FakePrefs()), CoroutineScope(Dispatchers.Unconfined))
        assertEquals(MemoryUpdateResult.Skipped, u2.update(MemoryExchange("q", "a"), texts))
        assertTrue(g.calls.isEmpty())
        assertNull(s.current())
        assertTrue(MemoryConsentGate(FakePrefs()).allows(ProviderInfo("P", "t", "m")))
    }

    @Test
    fun `a context over the budget is left out of the update call`() {
        val big = "x".repeat(400)
        val msg = MemoryUpdater.userMessage(null, MemoryExchange("q", "a", context = big), texts, contextBudget = 50)
        assertEquals("CURRENT:\n(empty)\n\nREQUEST:\nq\n\nANSWER:\na", msg)
    }

    @Test
    fun `summarizer stores the reply verbatim, reuses it, and rewrites it when the chunk changed`() = runBlocking {
        val store = FilePeriodSummaryStore(Files.createTempDirectory("sum").resolve("s.json").toFile())
        val g = FakeGateway(reply = "summary A")
        val sum = PeriodSummarizer(g, store, MemoryConsentGate(FakePrefs()), clock = { 5L })
        val a = sum.summary("2026-08", "2026-08-01", "2026-08-31", "chunk 1", "SUM")!!
        assertEquals("summary A", a.text)
        assertEquals("2026-08-01", a.from)
        g.reply = "summary B"
        assertEquals("summary A", sum.summary("2026-08", "2026-08-01", "2026-08-31", "chunk 1", "SUM")!!.text)
        assertEquals(1, g.calls.size)
        assertEquals("summary B", sum.summary("2026-08", "2026-08-01", "2026-08-31", "chunk 1 changed", "SUM")!!.text)
        assertEquals(listOf("SUM" to "chunk 1", "SUM" to "chunk 1 changed"), g.calls.map { it.first to it.second.single().text })
        store.put(PeriodSummary("2026-07", "2026-07-01", "2026-07-31", "July", 1, "f"))
        assertEquals(listOf("2026-07", "2026-08"), store.list().map { it.key })
        // No consent: nothing new is written, a failure returns null.
        val none = PeriodSummarizer(g, store, MemoryConsentGate(FakePrefs(emptySet())))
        assertNull(none.summary("2026-09", "2026-09-01", "2026-09-30", "c", "SUM"))
        g.error = IllegalStateException("boom")
        assertNull(sum.summary("2026-10", "2026-10-01", "2026-10-31", "c", "SUM"))
        store.clear()
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun `assembler keeps everything under budget, in order`() {
        val a = ContextAssembler(1000).assemble(
            "base",
            listOf(ContextSection("mem", "MEMORY", "m"), ContextSection("empty", "X", " "), ContextSection("data", "", "data block", droppable = false)),
            history = listOf(ChatMessage(ChatMessage.Role.USER, "q1"), ChatMessage(ChatMessage.Role.ASSISTANT, "a1")),
            question = "q",
        )
        assertEquals("MEMORY\nm\n\ndata block", a.context)
        assertEquals(2, a.history.size)
        assertTrue(a.dropped.isEmpty())
        assertTrue(!a.overBudget)
    }

    @Test
    fun `assembler trims history first, then sections by priority, never fixed ones`() {
        val h = (1..6).map { ChatMessage(if (it % 2 == 1) ChatMessage.Role.USER else ChatMessage.Role.ASSISTANT, "h".repeat(40)) } // 10 tokens each
        val sections = listOf(
            ContextSection("memory", "", "m".repeat(40), droppable = false), // 10
            ContextSection("reports", "", "r".repeat(80), priority = 2), // 20
            ContextSection("summary-old", "", "s".repeat(40), priority = 0), // 10
            ContextSection("summary-new", "", "s".repeat(40), priority = 1), // 10
            ContextSection("data", "", "d".repeat(80), droppable = false), // 20
        )
        // Budget 90: sections 70 (+ separators) + history 60 -> history goes down to the last 2 messages first.
        val a = ContextAssembler(95).assemble("", sections, h, "")
        assertEquals(4, a.droppedMessages)
        assertEquals(2, a.history.size)
        assertTrue(a.dropped.isEmpty())
        // Budget 75: after history, the lowest priority sections go: old summary, then new summary.
        val b = ContextAssembler(75).assemble("", sections, h, "")
        assertEquals(listOf("summary-old", "summary-new"), b.dropped)
        assertTrue(!b.overBudget)
        // Budget 10: everything droppable is gone, fixed parts stay, over budget is reported.
        val c = ContextAssembler(10).assemble("", sections, h, "")
        assertEquals(listOf("summary-old", "summary-new", "reports"), c.dropped)
        assertTrue(c.context.contains("m".repeat(40)) && c.context.contains("d".repeat(80)))
        assertTrue(c.overBudget)
    }
}
