package com.alishahabi.kokua.api

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CustomProviderTest {
    private lateinit var server: MockWebServer
    private lateinit var base: String

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        base = server.url("").toString().trimEnd('/')
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun normalizeCustomBaseUrlHandlesCommonUserInputs() {
        assertEquals("https://api.example.com/v1", normalizeCustomBaseUrl("https://api.example.com"))
        assertEquals("https://api.example.com/v1", normalizeCustomBaseUrl("https://api.example.com/"))
        assertEquals("https://api.example.com/v1", normalizeCustomBaseUrl("https://api.example.com/v1/"))
        assertEquals("https://api.example.com/v1", normalizeCustomBaseUrl("api.example.com"))
        // Plain http is only allowed for local/LAN servers; remote endpoints must use HTTPS.
        assertEquals("http://10.0.2.2:11434/v1", normalizeCustomBaseUrl("http://10.0.2.2:11434/v1"))
        assertEquals("http://192.168.1.5:11434/v1", normalizeCustomBaseUrl("http://192.168.1.5:11434/v1"))
        assertEquals("http://localhost:11434/v1", normalizeCustomBaseUrl("http://localhost:11434/v1"))
        assertNull(normalizeCustomBaseUrl("http://api.example.com/v1"))
        assertEquals("https://api.example.com/v1", normalizeCustomBaseUrl("  https://api.example.com/v1/chat/completions  "))
        assertEquals("https://my.host/openai/v1", normalizeCustomBaseUrl("https://my.host/openai/v1?x=1#frag"))
        assertNull(normalizeCustomBaseUrl(""))
        assertNull(normalizeCustomBaseUrl("   "))
        assertNull(normalizeCustomBaseUrl("not a url"))
        assertNull(normalizeCustomBaseUrl("ftp://example.com/v1"))
    }

    @Test
    fun parseCustomModelsReadsStandardAndAlternateShapes() {
        val json = Json { ignoreUnknownKeys = true }
        val standard = json.parseToJsonElement(
            """{"data":[
                {"id":"qwen2.5-72b","name":"Qwen 2.5 72B","context_length":131072},
                {"id":"llama-3.1-70b","display_name":"Llama 3.1 70B","context_window":128000},
                {"id":"qwen2.5-72b"},
                {"name":"mistral-7b"}
            ]}"""
        ) as kotlinx.serialization.json.JsonObject
        val models = parseCustomModels(standard)
        assertEquals(listOf("llama-3.1-70b", "mistral-7b", "qwen2.5-72b"), models.map { it.id })
        assertEquals("Llama 3.1 70B", models[0].name)
        assertEquals(128000, models[0].context)
        assertEquals("Qwen 2.5 72B", models[2].name)
        assertEquals(131072, models[2].context)

        val alternate = json.parseToJsonElement("""{"models":[{"id":"local-model"}]}""") as kotlinx.serialization.json.JsonObject
        assertEquals(listOf("local-model"), parseCustomModels(alternate).map { it.id })
        val empty = json.parseToJsonElement("""{"data":[]}""") as kotlinx.serialization.json.JsonObject
        assertTrue(parseCustomModels(empty).isEmpty())
    }

    @Test
    fun gatewayRoutesCustomProviderToUserBaseUrlAndOmitsBlankAuth() = runTest {
        val gateway = MultiProviderGateway(customBaseUrlProvider = { "$base/v1/" })
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("""{"data":[{"id":"llama-3.1-70b","name":"Llama 3.1 70B"}],"object":"list"}""")
        )
        val models = gateway.fetchModels(AiProviders.CUSTOM, "")
        assertEquals(listOf("llama-3.1-70b"), models.map { it.id })
        val modelsRequest = server.takeRequest()
        assertEquals("/v1/models", modelsRequest.path)
        assertNull(modelsRequest.getHeader("Authorization"))

        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"content":"hi"}}]}""")
        )
        val reply = gateway.complete(AiProviders.CUSTOM, "sk-custom", "llama-3.1-70b", listOf(ApiMessage.User("Hello")), "")
        assertEquals("hi", reply)
        val chatRequest = server.takeRequest()
        assertEquals("/v1/chat/completions", chatRequest.path)
        assertEquals("Bearer sk-custom", chatRequest.getHeader("Authorization"))
        val body = chatRequest.body.readUtf8()
        assertTrue(body.contains("\"model\":\"llama-3.1-70b\""))
        assertTrue(body.contains("\"stream\":false"))
    }

    @Test
    fun gatewaySurfacesCustomEndpointAuthErrorsAndNeedsBaseUrl() = runTest {
        val gateway = MultiProviderGateway(customBaseUrlProvider = { "$base/v1" })
        server.enqueue(
            MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}""")
        )
        var message = ""
        try {
            gateway.fetchModels(AiProviders.CUSTOM, "wrong")
        } catch (e: ApiException) {
            message = e.message.orEmpty()
            assertEquals(ApiException.Kind.AUTH, e.kind)
        }
        assertTrue(message.contains("Invalid API key"))

        val noUrl = MultiProviderGateway()
        val failure = runCatching { noUrl.fetchModels(AiProviders.CUSTOM, "k") }.exceptionOrNull()
        assertNotNull(failure)
        assertTrue(failure is ApiException)
    }

    @Test
    fun reasoningEffortIsSentPerProviderStyleAndOmittedByDefault() = runTest {
        val completion = """{"choices":[{"message":{"content":"ok"}}]}"""
        val custom = ProviderConfigs.custom("$base/v1")
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(completion))
        OpenAiCompatibleClient(custom, reasoningEffortProvider = { "high" })
            .complete("k", "m", listOf(ApiMessage.User("hi")), "")
        var body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("\"reasoning_effort\":\"high\""))
        assertTrue(!body.contains("\"reasoning\":"))

        val openRouter = ProviderConfig(
            id = AiProviders.OPENROUTER,
            displayName = "OpenRouter",
            chatBaseUrl = "$base/v1",
            models = ModelsRequest("$base/v1/models", ModelAuth.BEARER, ModelListKind.OPENROUTER),
        )
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(completion))
        OpenAiCompatibleClient(openRouter, reasoningEffortProvider = { "low" })
            .complete("k", "m", listOf(ApiMessage.User("hi")), "")
        body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("\"reasoning\":{\"effort\":\"low\"}"))
        assertTrue(!body.contains("reasoning_effort"))

        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(completion))
        OpenAiCompatibleClient(custom).complete("k", "m", listOf(ApiMessage.User("hi")), "")
        body = server.takeRequest().body.readUtf8()
        assertTrue(!body.contains("reasoning"))

        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(completion))
        OpenCodeGoClient(baseUrl = base, reasoningEffortProvider = { "medium" })
            .complete("k", "m", listOf(ApiMessage.User("hi")), "ses_1")
        val openCodeRequest = server.takeRequest()
        assertEquals("/openai/v1/chat/completions", openCodeRequest.path)
        assertTrue(openCodeRequest.body.readUtf8().contains("\"reasoning_effort\":\"medium\""))
    }
}
