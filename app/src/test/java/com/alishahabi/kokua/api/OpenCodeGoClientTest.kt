package com.alishahabi.kokua.api

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenCodeGoClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OpenCodeGoClient
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OpenCodeGoClient(baseUrl = server.url("").toString().trimEnd('/'))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun error(type: String, message: String): String =
        """{"error":{"type":"$type","message":"$message"}}"""

    @Test
    fun fetchModelsFiltersToChatToolsAndSortsFeaturedFirst() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """
                {"object":"list","data":[
                  {"id":"plain-model","object":"model","name":"Plain Model","type":"chat",
                   "capabilities":{"tools":{"supported":true}},
                   "limit":{"context":128000},"description":"A normal model",
                   "go":{"featured":false,"training":false,"zdr":true,"monthly_usage":{"go":15}}},
                  {"id":"deepseek-v4.1-flash","object":"model","name":"DeepSeek V4.1 Flash","type":"chat",
                   "capabilities":{"tools":{"supported":true}},
                   "limit":{"context":1000000},"description":"Fast model",
                   "go":{"featured":true,"training":false,"zdr":false,"monthly_usage":{"go":100}}},
                  {"id":"decision-model","object":"model","name":"Decision","type":"decision","go":{}},
                  {"id":"embed-model","object":"model","name":"Embed","type":"embedding","go":{}},
                  {"id":"no-tools","object":"model","name":"No Tools","type":"chat",
                   "capabilities":{"tools":{"supported":false}}},
                  {"id":"free-contributor","object":"model","name":"Free Contributor","type":"chat",
                   "capabilities":{"tools":{"supported":true}},
                   "limit":{"context":262144},
                   "go":{"featured":false,"training":true,"zdr":false,"monthly_usage":null}}
                ]}
                """.trimIndent()
            )
        )

        val models = client.fetchModels("oc_sk_test_123")

        val request = server.takeRequest()
        assertEquals("/v1/models", request.path)
        assertEquals("Bearer oc_sk_test_123", request.getHeader("Authorization"))
        assertTrue(request.getHeader("User-Agent")!!.startsWith("kokua-android/"))

        assertEquals(listOf("deepseek-v4.1-flash", "plain-model", "free-contributor"), models.map { it.id })
        val deepseek = models.first()
        assertEquals("DeepSeek V4.1 Flash", deepseek.name)
        assertTrue(deepseek.featured)
        assertEquals(1_000_000, deepseek.context)
        assertEquals(100, deepseek.monthlyUsage)
        assertFalse(deepseek.free)
        assertFalse(deepseek.training)

        val free = models[2]
        assertTrue(free.training)
        assertTrue(free.free)
        assertEquals(262144, free.context)
    }

    @Test
    fun fetchModelsMaps401ToAuthError() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody(error("authentication_error", "Invalid credential")))
        val error = runCatching { client.fetchModels("bad") }.exceptionOrNull() as ApiException
        assertEquals(401, error.code)
        assertEquals(ApiException.Kind.AUTH, error.kind)
        assertTrue(error.message.contains("Invalid API key"))
    }

    @Test
    fun fetchModelsMaps403ServerMessage() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody(error("EntitlementError", "OpenCode Go subscription required.")))
        val error = runCatching { client.fetchModels("key") }.exceptionOrNull() as ApiException
        assertEquals(ApiException.Kind.FORBIDDEN, error.kind)
        assertTrue(error.message.contains("OpenCode Go subscription required."))
    }

    @Test
    fun streamChatAccumulatesTextAndToolCallDeltas() = runTest {
        val sse = buildString {
            appendLine(": keep-alive")
            appendLine("""data: {"choices":[{"delta":{"role":"assistant","content":"Hel"},"finish_reason":null}]}""")
            appendLine()
            appendLine("""data: {"choices":[{"delta":{"content":"lo"},"finish_reason":null}]}""")
            appendLine()
            appendLine("""data: {"choices":[{"delta":{"reasoning_content":"checking messages"},"finish_reason":null}]}""")
            appendLine()
            appendLine("""data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_abc","type":"function","function":{"name":"search_messages","arguments":"{\"query\":"}}]},"finish_reason":null}]}""")
            appendLine()
            appendLine("""data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"dentist\"}"}}]},"finish_reason":null}]}""")
            appendLine()
            appendLine("""data: {"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""")
            appendLine()
            appendLine("data: [DONE]")
        }
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "text/event-stream").setBody(sse))

        val events = mutableListOf<StreamEvent>()
        val tool = buildJsonObject {
            put("type", "function")
            put("function", buildJsonObject { put("name", "search_messages") })
        }
        client.streamChat(
            apiKey = "oc_sk_key",
            model = "deepseek-v4.1-flash",
            messages = listOf(ApiMessage.System("be helpful"), ApiMessage.User("any dentist texts?")),
            tools = listOf(tool),
            sessionId = "ses_abc123",
        ) { events.add(it) }

        assertEquals(listOf("Hel", "lo"), events.filterIsInstance<StreamEvent.Text>().map { it.delta })
        assertEquals(listOf("checking messages"), events.filterIsInstance<StreamEvent.Reasoning>().map { it.delta })
        assertEquals("tool_calls", events.filterIsInstance<StreamEvent.Done>().last().finishReason)
        val collector = ToolCallCollector()
        events.filterIsInstance<StreamEvent.ToolCallDelta>().forEach { collector.add(it) }
        val calls = collector.build()
        assertEquals(1, calls.size)
        assertEquals("call_abc", calls[0].id)
        assertEquals("search_messages", calls[0].name)
        assertEquals("""{"query":"dentist"}""", calls[0].arguments)

        val request = server.takeRequest()
        assertEquals("/openai/v1/chat/completions", request.path)
        assertEquals("Bearer oc_sk_key", request.getHeader("Authorization"))
        assertEquals("ses_abc123", request.getHeader("x-opencode-session"))
        assertTrue(request.getHeader("User-Agent")!!.startsWith("kokua-android/"))
        val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("deepseek-v4.1-flash", body["model"]!!.jsonPrimitive.content)
        assertEquals("true", body["stream"]!!.jsonPrimitive.content)
        assertEquals("auto", body["tool_choice"]!!.jsonPrimitive.content)
        assertEquals(1, body["tools"]!!.jsonArray.size)
        val messages = body["messages"]!!.jsonArray
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("user", messages[1].jsonObject["role"]!!.jsonPrimitive.content)
    }

    @Test
    fun streamChatAcceptsPlainJsonResponseAndToolCalls() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """
                {"choices":[{"message":{"role":"assistant","content":"Plain answer",
                  "tool_calls":[{"id":"call_1","type":"function","function":{"name":"save_memory","arguments":"{\"text\":\"x\"}"}}]},
                  "finish_reason":"tool_calls"}]}
                """.trimIndent()
            )
        )
        val events = mutableListOf<StreamEvent>()
        client.streamChat("key", "m", listOf(ApiMessage.User("hi")), emptyList(), "ses_x") { events.add(it) }
        assertEquals(listOf("Plain answer"), events.filterIsInstance<StreamEvent.Text>().map { it.delta })
        val call = events.filterIsInstance<StreamEvent.ToolCallDelta>().single()
        assertEquals("call_1", call.id)
        assertEquals("save_memory", call.name)
        assertEquals("tool_calls", events.filterIsInstance<StreamEvent.Done>().single().finishReason)
        val body = json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertFalse(body.containsKey("tools"))
    }

    @Test
    fun streamChatSurfacesErrorsFromStatusAndStream() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).setBody(error("rate_limit", "Too many requests")))
        val limited = runCatching {
            client.streamChat("key", "m", listOf(ApiMessage.User("hi")), emptyList(), "ses_x") {}
        }.exceptionOrNull() as ApiException
        assertEquals(ApiException.Kind.RATE_LIMIT, limited.kind)
        assertTrue(limited.message.contains("Usage limit reached"))
        assertTrue(limited.message.contains("Too many requests"))

        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"type":"error","error":{"type":"MissingSessionID","message":"Request is missing x-opencode-session"}}"""))
        val bad = runCatching {
            client.streamChat("key", "m", listOf(ApiMessage.User("hi")), emptyList(), "ses_x") {}
        }.exceptionOrNull() as ApiException
        assertEquals(ApiException.Kind.BAD_REQUEST, bad.kind)
        assertTrue(bad.message.contains("x-opencode-session"))

        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"error\":{\"message\":\"model unavailable\"}}\n\n")
        )
        val streamError = runCatching {
            client.streamChat("key", "m", listOf(ApiMessage.User("hi")), emptyList(), "ses_x") {}
        }.exceptionOrNull() as ApiException
        assertTrue(streamError.message.contains("model unavailable"))
    }

    @Test
    fun completeReturnsAssistantContentForNonStreamingCalls() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """{"choices":[{"message":{"role":"assistant","content":"{\"facts\":[]}"},"finish_reason":"stop"}]}"""
            )
        )
        val text = client.complete("key", "deepseek-v4.1-flash", listOf(ApiMessage.System("s"), ApiMessage.User("u")), "ses_1")
        assertEquals("""{"facts":[]}""", text)
        val request = server.takeRequest()
        assertEquals("/openai/v1/chat/completions", request.path)
        assertEquals("ses_1", request.getHeader("x-opencode-session"))
        val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("false", body["stream"]!!.jsonPrimitive.content)
        assertFalse(body.containsKey("tools"))
    }

    @Test
    fun embedPostsInputsAndReturnsVectorsInOrder() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """{"object":"list","data":[{"object":"embedding","index":0,"embedding":[0.5,-0.25,0.125]},{"object":"embedding","index":1,"embedding":[1,0,0]}],"model":"text-embedding-3-small"}"""
            )
        )
        val vectors = client.embed("key", "text-embedding-3-small", listOf("coffee", "tea"))
        assertEquals(2, vectors.size)
        assertEquals(3, vectors[0].size)
        assertEquals(0.5f, vectors[0][0], 0.0001f)
        assertEquals(-0.25f, vectors[0][1], 0.0001f)
        assertEquals(1f, vectors[1][0], 0.0001f)
        val request = server.takeRequest()
        assertEquals("/openai/v1/embeddings", request.path)
        assertEquals("Bearer key", request.getHeader("Authorization"))
        val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("text-embedding-3-small", body["model"]!!.jsonPrimitive.content)
        assertEquals(listOf("coffee", "tea"), body["input"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun fetchUsageParsesThreeMeters() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"usage":{"rolling":{"status":"ok","percent":30,"resetsAt":"2026-11-21T15:00:00.000Z"},"weekly":{"status":"rate-limited","percent":100,"resetsAt":"2026-11-23T00:00:00.000Z"},"monthly":{"status":"ok","percent":50,"resetsAt":"2026-12-01T00:00:00.000Z"}}}"""
            )
        )
        val usage = client.fetchUsage("key")
        assertNotNull(usage)
        assertEquals(30, usage!!.rolling.percent)
        assertEquals("rate-limited", usage.weekly.status)
        assertEquals(100, usage.weekly.percent)
        assertEquals(50, usage.monthly.percent)
        assertEquals("/v1/usage", server.takeRequest().path)
    }

    @Test
    fun parseModelsHandlesMissingCapabilitiesAsToolCapableChat() {
        val root = json.parseToJsonElement(
            """{"data":[{"id":"x","name":"X","type":"chat"}]}"""
        ).jsonObject
        val models = OpenCodeGoClient.parseModels(root)
        assertEquals(1, models.size)
        assertTrue(models[0].hasTools)
        assertEquals("X", models[0].name)
    }
}
