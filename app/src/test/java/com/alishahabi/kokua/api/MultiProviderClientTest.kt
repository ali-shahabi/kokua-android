package com.alishahabi.kokua.api

import com.alishahabi.kokua.data.ModelInfo
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MultiProviderClientTest {
    private lateinit var server: MockWebServer
    private lateinit var base: String
    private val json = Json { ignoreUnknownKeys = true }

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

    private fun openRouterConfig() = ProviderConfig(
        id = AiProviders.OPENROUTER,
        displayName = "OpenRouter",
        chatBaseUrl = "$base/api/v1",
        models = ModelsRequest("$base/api/v1/models", ModelAuth.BEARER, ModelListKind.OPENROUTER),
        keyCheckUrl = "$base/api/v1/key",
        extraHeaders = mapOf("X-Title" to "Kokua"),
    )

    private fun openAiConfig() = ProviderConfig(
        id = AiProviders.OPENAI,
        displayName = "OpenAI",
        chatBaseUrl = "$base/v1",
        models = ModelsRequest("$base/v1/models", ModelAuth.BEARER, ModelListKind.OPENAI),
        embeddingsSupported = true,
    )

    private fun geminiConfig() = ProviderConfig(
        id = AiProviders.GEMINI,
        displayName = "Gemini",
        chatBaseUrl = "$base/v1beta/openai",
        models = ModelsRequest("$base/v1beta/models", ModelAuth.QUERY_KEY, ModelListKind.GEMINI),
    )

    private fun gateway(vararg configs: ProviderConfig) = MultiProviderGateway(
        openCode = OpenCodeGoClient(baseUrl = "$base/opencode"),
        configs = configs.associateBy { it.id },
    )

    @Test
    fun providerRegistryDescribesBuiltInProvidersPlusCustomEndpoint() {
        assertEquals(listOf("opencode", "openrouter", "openai", "gemini", "custom"), AiProviders.all.map { it.id })
        assertEquals("OpenCode Go", AiProviders.byId("opencode").name)
        assertEquals("OpenRouter", AiProviders.byId("openrouter").name)
        assertEquals("ChatGPT (OpenAI)", AiProviders.byId("openai").name)
        assertEquals("Google Gemini", AiProviders.byId("gemini").name)
        assertEquals("Custom (OpenAI-compatible)", AiProviders.byId("custom").name)
        assertTrue(AiProviders.byId("custom").consoleUrl.isBlank())
        assertFalse(AiProviders.byId("custom").usageSupported)
        assertFalse(AiProviders.byId("custom").embeddingsSupported)
        assertTrue(AiProviders.byId("opencode").usageSupported)
        assertFalse(AiProviders.byId("openrouter").usageSupported)
        assertTrue(AiProviders.byId("openai").embeddingsSupported)
        assertFalse(AiProviders.byId("gemini").embeddingsSupported)
        assertTrue(AiProviders.exists("custom"))
        // Unknown ids fall back to the first provider instead of crashing.
        assertEquals("opencode", AiProviders.byId("nope").id)
        assertFalse(AiProviders.exists("nope"))
    }

    @Test
    fun preferredModelPicksExactThenSubstringThenFeaturedThenFirst() {
        val models = listOf(
            ModelInfo("other/model", "Other"),
            ModelInfo("openai/gpt-4o-mini-2024-07-18", "GPT-4o mini"),
            ModelInfo("deepseek/deepseek-chat-v3:free", "DeepSeek", featured = true),
        )
        assertEquals("deepseek/deepseek-chat-v3:free", AiProviders.pickPreferred("openrouter", models)?.id)
        assertEquals(
            "openai/gpt-4o-mini-2024-07-18",
            AiProviders.pickPreferred("openrouter", listOf(models[0], models[1]))?.id,
        )
        assertEquals(
            "gemini-2.5-pro",
            AiProviders.pickPreferred("gemini", listOf(ModelInfo("gemini-2.5-pro", "Gemini 2.5 Pro")))?.id,
        )
        assertEquals("y", AiProviders.pickPreferred("openai", listOf(ModelInfo("x", "X"), ModelInfo("y", "Y", featured = true)))?.id)
        assertEquals("x", AiProviders.pickPreferred("openai", listOf(ModelInfo("x", "X"), ModelInfo("y", "Y")))?.id)
        assertNull(AiProviders.pickPreferred("openai", emptyList()))
    }

    @Test
    fun openRouterChecksKeyThenListsToolCapableTextModels() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":{"label":"sk-or-test","usage":0.5}}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """
                {"data":[
                  {"id":"openai/gpt-4o-mini","name":"OpenAI: GPT-4o mini","description":"Small fast model.\nMore text.","context_length":128000,
                   "architecture":{"output_modalities":["text"],"input_modalities":["text","image"]},
                   "supported_parameters":["tools","temperature"],"pricing":{"prompt":"0.00000015","completion":"0.0000006"}},
                  {"id":"deepseek/deepseek-chat-v3:free","name":"DeepSeek V3 (free)","description":"Free chat model.","context_length":64000,
                   "architecture":{"output_modalities":["text"]},"supported_parameters":["tools"],
                   "pricing":{"prompt":"0","completion":"0"}},
                  {"id":"google/imagen-x","name":"Image maker","context_length":1000,
                   "architecture":{"output_modalities":["image"]},"supported_parameters":["tools"],"pricing":{"prompt":"0.01","completion":"0"}},
                  {"id":"no/tools-model","name":"No tools","context_length":1000,
                   "architecture":{"output_modalities":["text"]},"supported_parameters":["temperature"],"pricing":{"prompt":"0.001","completion":"0.002"}}
                ]}
                """.trimIndent()
            )
        )
        val models = gateway(openRouterConfig()).fetchModels(AiProviders.OPENROUTER, "sk-or-test")
        assertEquals(2, models.size)

        val keyRequest = server.takeRequest()
        assertEquals("/api/v1/key", keyRequest.path)
        assertEquals("Bearer sk-or-test", keyRequest.getHeader("Authorization"))
        val modelsRequest = server.takeRequest()
        assertEquals("/api/v1/models", modelsRequest.path)
        assertEquals("Bearer sk-or-test", modelsRequest.getHeader("Authorization"))

        val gpt = models.first { it.id == "openai/gpt-4o-mini" }
        assertEquals("OpenAI: GPT-4o mini", gpt.name)
        assertEquals("Small fast model.", gpt.description)
        assertEquals(128000, gpt.context)
        assertTrue(gpt.featured)
        assertFalse(gpt.free)
        assertEquals(0.15, gpt.inputPrice ?: 0.0, 0.0001)
        assertEquals(0.6, gpt.outputPrice ?: 0.0, 0.0001)

        val deepseek = models.first { it.id == "deepseek/deepseek-chat-v3:free" }
        assertTrue(deepseek.free)
        assertTrue(deepseek.featured)
        assertTrue(models.none { it.id == "google/imagen-x" || it.id == "no/tools-model" })
    }

    @Test
    fun openRouterInvalidKeyMapsToAuthErrorBeforeListingModels() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"No auth credentials found"}}"""))
        val error = runCatching { gateway(openRouterConfig()).fetchModels(AiProviders.OPENROUTER, "bad") }
            .exceptionOrNull() as ApiException
        assertEquals(401, error.code)
        assertEquals(ApiException.Kind.AUTH, error.kind)
        assertTrue(error.message.contains("Invalid API key"))
        assertTrue(error.message.contains("OpenRouter"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun openAiModelListFiltersNonChatModelsAndMapsContext() {
        val root = json.parseToJsonElement(
            """
            {"object":"list","data":[
              {"id":"gpt-4o-mini","object":"model"},
              {"id":"gpt-4.1","object":"model"},
              {"id":"gpt-4.1-mini","object":"model"},
              {"id":"o3-mini","object":"model"},
              {"id":"text-embedding-3-small","object":"model"},
              {"id":"whisper-1","object":"model"},
              {"id":"dall-e-3","object":"model"},
              {"id":"gpt-4o-realtime-preview","object":"model"},
              {"id":"gpt-5-codex","object":"model"},
              {"id":"tts-1","object":"model"},
              {"id":"omni-moderation-latest","object":"model"}
            ]}
            """.trimIndent()
        ).jsonObject
        val models = parseOpenAiModels(root)
        assertEquals(listOf("gpt-4.1", "gpt-4.1-mini", "o3-mini", "gpt-4o-mini"), models.map { it.id })
        assertTrue(models.first { it.id == "gpt-4.1-mini" }.featured)
        assertEquals(1_000_000, models.first { it.id == "gpt-4.1" }.context)
        assertEquals(128_000, models.first { it.id == "gpt-4o-mini" }.context)
        assertEquals(200_000, models.first { it.id == "o3-mini" }.context)
        assertTrue(isOpenAiChatModel("o1"))
        assertFalse(isOpenAiChatModel("text-embedding-3-large"))
    }

    @Test
    fun openAiStreamsSseWithBearerAuthAndCollectsToolCalls() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "text/event-stream").setBody(
                """
                data: {"choices":[{"delta":{"content":"Hel"}}]}

                data: {"choices":[{"delta":{"content":"lo"}}]}

                data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"save_memory","arguments":"{\"text\":"}}]}}]}

                data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"tea\"}"}}]}}]}

                data: [DONE]

                """.trimIndent()
            )
        )
        val events = mutableListOf<StreamEvent>()
        val gw = gateway(openAiConfig())
        gw.streamChat(
            provider = AiProviders.OPENAI,
            apiKey = "sk-test",
            model = "gpt-4o-mini",
            messages = listOf(ApiMessage.User("hi")),
            tools = emptyList(),
            sessionId = "ses_1",
        ) { events.add(it) }

        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer sk-test", request.getHeader("Authorization"))
        assertTrue(request.getHeader("User-Agent")!!.startsWith("kokua-android/"))
        val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("gpt-4o-mini", body["model"]!!.jsonPrimitive.content)
        assertEquals("true", body["stream"]!!.jsonPrimitive.content)
        assertFalse(body.containsKey("tools"))

        assertEquals("Hello", events.filterIsInstance<StreamEvent.Text>().joinToString("") { it.delta })
        val collector = ToolCallCollector()
        events.filterIsInstance<StreamEvent.ToolCallDelta>().forEach { collector.add(it) }
        val call = collector.build().single()
        assertEquals("call_1", call.id)
        assertEquals("save_memory", call.name)
        assertEquals("""{"text":"tea"}""", call.arguments)
    }

    @Test
    fun completeAndEmbeddingsWorkForOpenAiCompatibleProviders() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"plain reply"},"finish_reason":"stop"}]}""")
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
                .setBody("""{"data":[{"embedding":[0.5,0.25]},{"embedding":[0.125,0.0]}]}""")
        )
        val gw = gateway(openAiConfig(), openRouterConfig())
        val text = gw.complete(AiProviders.OPENAI, "sk-test", "gpt-4o-mini", listOf(ApiMessage.User("hi")), "ses_1")
        assertEquals("plain reply", text)
        val chatRequest = server.takeRequest()
        assertEquals("/v1/chat/completions", chatRequest.path)
        assertEquals("false", json.parseToJsonElement(chatRequest.body.readUtf8()).jsonObject["stream"]!!.jsonPrimitive.content)

        val vectors = gw.embed(AiProviders.OPENAI, "sk-test", "text-embedding-3-small", listOf("a", "b"))
        assertEquals(2, vectors.size)
        assertEquals(listOf(0.5f, 0.25f), vectors[0].toList())
        val embedRequest = server.takeRequest()
        assertEquals("/v1/embeddings", embedRequest.path)
        val embedBody = json.parseToJsonElement(embedRequest.body.readUtf8()).jsonObject
        assertEquals("text-embedding-3-small", embedBody["model"]!!.jsonPrimitive.content)
        assertEquals(2, embedBody["input"]!!.jsonArray.size)

        // OpenRouter has no embeddings endpoint: no request is made and an empty list is returned.
        val before = server.requestCount
        assertTrue(gw.embed(AiProviders.OPENROUTER, "sk-or", "text-embedding-3-small", listOf("a")).isEmpty())
        assertEquals(before, server.requestCount)
    }

    @Test
    fun errorsMapToFriendlyProviderMessages() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Incorrect API key provided"}}"""))
        val auth = runCatching {
            gateway(openAiConfig()).complete(AiProviders.OPENAI, "bad", "gpt-4o-mini", listOf(ApiMessage.User("hi")), "ses")
        }.exceptionOrNull() as ApiException
        assertEquals(ApiException.Kind.AUTH, auth.kind)
        assertTrue(auth.message.contains("Invalid API key"))
        assertTrue(auth.message.contains("OpenAI"))

        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"Rate limit exceeded"}}"""))
        val limited = runCatching {
            gateway(openAiConfig()).complete(AiProviders.OPENAI, "key", "gpt-4o-mini", listOf(ApiMessage.User("hi")), "ses")
        }.exceptionOrNull() as ApiException
        assertEquals(ApiException.Kind.RATE_LIMIT, limited.kind)
        assertTrue(limited.message.contains("Usage limit reached"))
        assertTrue(limited.message.contains("Rate limit exceeded"))

        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
            .setBody("""{"error":{"message":"model not found"}}"""))
        val streamErr = runCatching {
            gateway(openAiConfig()).complete(AiProviders.OPENAI, "key", "nope", listOf(ApiMessage.User("hi")), "ses")
        }.exceptionOrNull() as ApiException
        assertTrue(streamErr.message.contains("model not found"))
    }

    @Test
    fun geminiListsModelsFromNativeEndpointAndChatsViaOpenAiCompatibility() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """
                {"models":[
                  {"name":"models/gemini-2.5-flash","displayName":"Gemini 2.5 Flash","description":"Fast multimodal.\nSecond line.","inputTokenLimit":1048576,"supportedGenerationMethods":["generateContent","countTokens"]},
                  {"name":"models/gemini-2.5-pro","displayName":"Gemini 2.5 Pro","description":"Reasoning model.","inputTokenLimit":1048576,"supportedGenerationMethods":["generateContent"]},
                  {"name":"models/gemma-3-27b-it","displayName":"Gemma 3 27B","inputTokenLimit":131072,"supportedGenerationMethods":["generateContent"]},
                  {"name":"models/text-embedding-004","displayName":"Text Embedding 004","supportedGenerationMethods":["embedContent"]},
                  {"name":"models/gemini-embedding-001","displayName":"Gemini Embedding","supportedGenerationMethods":["generateContent"]},
                  {"name":"models/veo-3.0-generate","displayName":"Veo","supportedGenerationMethods":["generateContent"]}
                ]}
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "text/event-stream").setBody(
                "data: {\"choices\":[{\"delta\":{\"content\":\"Gemini hi\"}}]}\n\ndata: [DONE]\n\n"
            )
        )
        val gw = gateway(geminiConfig())
        val models = gw.fetchModels(AiProviders.GEMINI, "AIzaTestKey")
        val listRequest = server.takeRequest()
        assertTrue(listRequest.path!!.startsWith("/v1beta/models?key=AIzaTestKey"))
        assertNull(listRequest.getHeader("Authorization"))
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemma-3-27b-it"), models.map { it.id })
        val flash = models.first()
        assertEquals("Gemini 2.5 Flash", flash.name)
        assertEquals("Fast multimodal.", flash.description)
        assertEquals(1048576, flash.context)
        assertTrue(flash.featured)
        assertTrue(models.first { it.id == "gemini-2.5-pro" }.featured)
        assertFalse(models.first { it.id == "gemma-3-27b-it" }.featured)

        val events = mutableListOf<StreamEvent>()
        gw.streamChat(
            provider = AiProviders.GEMINI,
            apiKey = "AIzaTestKey",
            model = "gemini-2.5-flash",
            messages = listOf(ApiMessage.User("hi")),
            tools = emptyList(),
            sessionId = "ses",
        ) { events.add(it) }
        val chatRequest = server.takeRequest()
        assertEquals("/v1beta/openai/chat/completions", chatRequest.path)
        assertEquals("Bearer AIzaTestKey", chatRequest.getHeader("Authorization"))
        assertEquals("Gemini hi", events.filterIsInstance<StreamEvent.Text>().joinToString("") { it.delta })
        assertEquals("Gemini 2.5 Flash", prettifyGeminiId("gemini-2.5-flash"))
    }
}
