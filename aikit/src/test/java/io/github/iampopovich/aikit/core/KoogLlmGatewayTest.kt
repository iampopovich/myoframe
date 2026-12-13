package io.github.iampopovich.aikit.core

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetSocketAddress

/** The streaming gateway end to end through the real Koog OpenAI client against a local SSE server. */
class KoogLlmGatewayTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: HttpServer? = null
    private val bodies = mutableListOf<String>()

    @After fun tearDown() {
        server?.stop(0)
        scope.cancel()
    }

    private val plain = object : SecretCipher {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String) = encoded
    }

    private fun sse(vararg pieces: String): String = buildString {
        pieces.forEach { p ->
            val text = p.replace("\"", "\\\"")
            append("data: {\"id\":\"m\",\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"mock\",\"system_fingerprint\":\"fp\",")
            append("\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"$text\"},\"finish_reason\":null}]}\n\n")
        }
        append("data: {\"id\":\"m\",\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"mock\",\"system_fingerprint\":\"fp\",")
        append("\"choices\":[{\"index\":0,\"delta\":{},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n")
    }

    private fun serve(status: Int, body: String, type: String = "text/event-stream"): String {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { ex ->
            bodies += ex.requestBody.readBytes().decodeToString()
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", type)
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        http.start()
        server = http
        return "http://127.0.0.1:${http.address.port}/v1"
    }

    private suspend fun gateway(url: String, planner: TurnPlanner = TurnPlanner.plain { "You are a helpful assistant ($it)." }): Pair<LlmGateway, ChatHistoryStore> {
        val store = LlmSettingsStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") }, plain)
        store.save(LlmProviderKind.OTHER, "mock-mini", url, "sk-test")
        val history = FileChatHistory(tmp.newFolder("chat"))
        return KoogLlmGateway(store, history, planner, languageTag = { "ru" }) to history
    }

    @Test
    fun `stream returns the text deltas`() = runBlocking {
        val (gw, _) = gateway(serve(200, sse("## Hello", " **world**")))
        assertEquals("## Hello **world**", gw.stream("system text", listOf(ChatMessage(ChatMessage.Role.USER, "hi"))).toList().joinToString(""))
        assertTrue(bodies.single(), bodies.single().contains("system text"))
        assertTrue(bodies.single(), bodies.single().contains("\"stream\":true"))
    }

    @Test
    fun `chat uses the planner prompt with the language line and keeps the dialog`() = runBlocking {
        val planner = TurnPlanner { input ->
            TurnPlan.Direct("Always answer in the language ${input.languageTag}.\nDATA=" + input.useContext)
        }
        val (gw, history) = gateway(serve(200, sse("answer one")), planner)
        val first = gw.chat("c1", "question one", useContext = true).filterIsInstance<ChatEvent.Text>().toList()
        assertEquals("answer one", first.joinToString("") { it.delta })
        assertTrue(bodies[0], bodies[0].contains("Always answer in the language ru."))
        assertTrue(bodies[0], bodies[0].contains("DATA=true"))
        assertEquals(
            listOf(ChatMessage(ChatMessage.Role.USER, "question one"), ChatMessage(ChatMessage.Role.ASSISTANT, "answer one")),
            history.transcript("c1"),
        )
        gw.chat("c1", "question two", useContext = false).toList()
        // The saved dialog goes along with the next question.
        assertTrue(bodies[1], bodies[1].contains("question one") && bodies[1].contains("answer one") && bodies[1].contains("DATA=false"))
        assertEquals(4, gw.history("c1").size)
        gw.deleteConversation("c1")
        assertEquals(0, gw.history("c1").size)
    }

    @Test
    fun `a planner note is emitted before the answer text and not saved in the dialog`() = runBlocking {
        val planner = TurnPlanner { TurnPlan.Direct("system", note = "Used the last 21 days of records") }
        val (gw, history) = gateway(serve(200, sse("answer")), planner)
        val events = gw.chat("c2", "q", useContext = true).toList()
        val note = events.indexOfFirst { it is ChatEvent.Note }
        assertEquals(ChatEvent.Note("Used the last 21 days of records"), events[note])
        assertTrue(note < events.indexOfFirst { it is ChatEvent.Text })
        assertEquals(listOf("q", "answer"), history.transcript("c2").map { it.text })
    }

    @Test
    fun `http errors become typed problems and nothing is saved`() = runBlocking {
        val (gw, history) = gateway(serve(401, """{"error":{"message":"Invalid API key (mock)"}}""", "application/json"))
        try {
            gw.chat("c2", "q", useContext = false).toList()
            fail("expected an error")
        } catch (e: LlmException) {
            assertEquals(LlmProblem.Unauthorized, e.problem)
            assertEquals("Invalid API key (mock)", e.serverDetail)
        }
        assertEquals(0, history.transcript("c2").size)
    }

    @Test
    fun `not configured is reported before any request`() = runBlocking {
        val store = LlmSettingsStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "empty.preferences_pb") }, plain)
        val gw = KoogLlmGateway(store, FileChatHistory(tmp.newFolder("c")), TurnPlanner.plain { "You are a helpful assistant ($it)." }, { "en" })
        try {
            gw.stream("s", emptyList()).toList()
            fail("expected an error")
        } catch (e: LlmException) {
            assertEquals(LlmProblem.NotConfigured, e.problem)
        }
    }
}
