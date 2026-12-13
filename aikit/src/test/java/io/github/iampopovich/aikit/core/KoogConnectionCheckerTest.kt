package io.github.iampopovich.aikit.core

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

/**
 * Ported from ECULense KoogConnectionCheckerTest: real Koog clients against a local JDK HttpServer that answers
 * like a provider. Paths are Koog's; the test checks that the replies become the right states.
 */
class KoogConnectionCheckerTest {
    private var server: HttpServer? = null
    private val seen = mutableListOf<String>()
    private val bodies = mutableListOf<String>()
    private var currentRoot = "http://127.0.0.1:1"
    private val checker = KoogConnectionChecker { kind, otherUrl, key ->
        KoogClients.client(kind, key, otherBaseUrl = otherUrl, presetBaseUrlForTests = currentRoot.takeIf { kind != LlmProviderKind.OTHER })
    }

    private class Reply(val status: Int, val body: String, val type: String = "application/json")

    @After fun tearDown() {
        server?.stop(0)
    }

    private fun serve(routes: Map<String, Reply>): String {
        val http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { ex ->
            val headers = listOf("Authorization", "x-api-key").mapNotNull { h -> ex.requestHeaders.getFirst(h)?.let { "$h=$it" } }
            seen += "${ex.requestMethod} ${ex.requestURI} ${headers.joinToString(" ")}".trim()
            bodies += ex.requestBody.readBytes().decodeToString()
            val reply = routes[ex.requestURI.path] ?: Reply(404, """{"error":{"message":"not found"}}""")
            val bytes = reply.body.toByteArray()
            ex.responseHeaders.add("Content-Type", reply.type)
            ex.sendResponseHeaders(reply.status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        http.start()
        server = http
        currentRoot = "http://127.0.0.1:${http.address.port}"
        return currentRoot
    }

    private fun openRouterModel(id: String, prompt: String = "0.0000004") = """
        {"id":"$id","canonical_slug":"$id","name":"$id","created":1,"description":"d",
         "pricing":{"prompt":"$prompt","completion":"$prompt"},"context_length":131072,
         "architecture":{"tokenizer":"Other","modality":"text->text"},
         "top_provider":{"context_length":131072,"is_moderated":false}}
    """.trimIndent()

    private val openRouterCatalog = """{"data":[
        ${openRouterModel("z-ai/glm-4.6")},
        ${openRouterModel("openai/gpt-4.1-mini")},
        ${openRouterModel("meta-llama/llama-3.3-70b-instruct:free", "0")}
    ]}"""

    private val completion = """{"id":"gen-1","object":"chat.completion","created":1,"model":"m",
        "choices":[{"index":0,"message":{"role":"assistant","content":"o"},"finish_reason":"length"}],
        "usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}"""

    private fun openAiCatalog(vararg ids: String) =
        """{"object":"list","data":[${ids.joinToString(",") { """{"id":"$it","object":"model","created":1,"owned_by":"o"}""" }}]}"""

    @Test
    fun `openrouter lists the public catalog then proves the key with a one-token request to a free model`() = runBlocking {
        serve(mapOf("/api/v1/models" to Reply(200, openRouterCatalog), "/api/v1/chat/completions" to Reply(200, completion)))
        val result = checker.check(LlmProviderKind.OPENROUTER, null, "sk-or-test")
        assertTrue(result.toString(), result is ConnectionCheck.Ok)
        val models = (result as ConnectionCheck.Ok).models
        // Recommended first, the rest alphabetically; ":free" is marked as free.
        assertEquals(listOf("openai/gpt-4.1-mini", "meta-llama/llama-3.3-70b-instruct:free", "z-ai/glm-4.6"), models.map { it.id })
        assertTrue(models.first().recommended)
        assertEquals(true, models[1].isFree)
        assertEquals("POST /api/v1/chat/completions Authorization=Bearer sk-or-test", seen[1])
        assertTrue(bodies[1], bodies[1].contains("meta-llama/llama-3.3-70b-instruct:free"))
    }

    @Test
    fun `openrouter bad key is caught by the probe even though the catalog is public`() = runBlocking {
        serve(
            mapOf(
                "/api/v1/models" to Reply(200, openRouterCatalog),
                "/api/v1/chat/completions" to Reply(401, """{"error":{"message":"User not found.","code":401}}"""),
            ),
        )
        assertEquals(ConnectionCheck.Unauthorized("User not found."), checker.check(LlmProviderKind.OPENROUTER, null, "sk-or-bad"))
    }

    @Test
    fun `403 is a block with the server reason, not a bad key`() = runBlocking {
        serve(mapOf("/api/v1/models" to Reply(403, """{ "success": false, "error": "Access denied by security policy." }""")))
        assertEquals(ConnectionCheck.Blocked("Access denied by security policy."), checker.check(LlmProviderKind.OPENROUTER, null, "sk-or-1"))
    }

    @Test
    fun `openai lists models with bearer auth and 401 is a bad key without leaking it`() = runBlocking {
        serve(mapOf("/v1/models" to Reply(200, openAiCatalog("gpt-4o-mini", "gpt-4.1-mini"))))
        val ok = checker.check(LlmProviderKind.OPENAI, null, "sk-1") as ConnectionCheck.Ok
        assertEquals(listOf("gpt-4.1-mini", "gpt-4o-mini"), ok.models.map { it.id })
        assertEquals(listOf("GET /v1/models Authorization=Bearer sk-1"), seen)

        server?.stop(0)
        serve(mapOf("/v1/models" to Reply(401, """{"error":{"message":"Incorrect API key provided: sk-secret-777."}}""")))
        val bad = checker.check(LlmProviderKind.OPENAI, null, "sk-secret-777")
        assertTrue(bad.toString(), bad is ConnectionCheck.Unauthorized)
        assertFalse(bad.toString(), bad.toString().contains("sk-secret-777"))
    }

    @Test
    fun `other server gets the full base url and a placeholder bearer when no key`() = runBlocking {
        val root = serve(mapOf("/v1/models" to Reply(200, openAiCatalog("qwen2.5-7b-instruct"))))
        val ok = checker.check(LlmProviderKind.OTHER, "$root/v1", "") as ConnectionCheck.Ok
        assertEquals(listOf("qwen2.5-7b-instruct"), ok.models.map { it.id })
        assertTrue(ok.listed)
        assertEquals(listOf("GET /v1/models Authorization=Bearer not-needed"), seen)
    }

    @Test
    fun `other server that cannot list models allows a manual model id`() = runBlocking {
        val root = serve(mapOf("/x/v1/models" to Reply(200, """{"object":"list","data":[]}""")))
        assertEquals(ConnectionCheck.Ok(emptyList(), listed = false), checker.check(LlmProviderKind.OTHER, "$root/v1", null))
        assertEquals(ConnectionCheck.Ok(emptyList(), listed = false), checker.check(LlmProviderKind.OTHER, "$root/x/v1", null))
    }

    @Test
    fun `missing key, bad url and public http are caught locally, nothing listening is unreachable`() = runBlocking {
        assertEquals(ConnectionCheck.KeyMissing, checker.check(LlmProviderKind.OPENROUTER, null, " "))
        assertTrue(checker.check(LlmProviderKind.OTHER, "garbage", null) is ConnectionCheck.InvalidUrl)
        val publicHttp = checker.check(LlmProviderKind.OTHER, "http://example.com/v1", null)
        assertTrue(publicHttp.toString(), publicHttp is ConnectionCheck.InvalidUrl && publicHttp.reason.contains("https://"))
        assertTrue(seen.isEmpty())
        val result = checker.check(LlmProviderKind.OTHER, "http://127.0.0.1:1/v1", null)
        assertTrue(result.toString(), result is ConnectionCheck.Unreachable)
    }
}
