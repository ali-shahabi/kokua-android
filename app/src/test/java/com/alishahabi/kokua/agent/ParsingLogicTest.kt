package com.alishahabi.kokua.agent

import com.alishahabi.kokua.api.ApiMessage
import com.alishahabi.kokua.api.ApiToolCall
import com.alishahabi.kokua.api.StreamEvent
import com.alishahabi.kokua.api.ToolCallCollector
import com.alishahabi.kokua.api.toJson
import com.alishahabi.kokua.memory.MemoryEngine
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsingLogicTest {
    @Test
    fun parseExtractionHandlesFencedJsonAndUnknownModelNoise() {
        val raw = """
            Sure, here is what I found:
            ```json
            {"facts":[
              {"text":"The user's sister Sara lives in Berlin","category":"people","importance":4,"entities":["sara","berlin"],"replaces":[]},
              {"text":"Dentist appointment on Dec 18 at 15:00","category":"routines","importance":6,"entities":"dentist, appointment","replaces":[3, "7", "x"]},
              {"text":"   ","category":"notes","importance":3},
              {"text":"Prefers aisle seats","importance":2}
            ]}
            ```
        """.trimIndent()
        val facts = MemoryEngine.parseExtraction(raw)
        assertEquals(3, facts.size)
        assertEquals("The user's sister Sara lives in Berlin", facts[0].text)
        assertEquals("people", facts[0].category)
        assertEquals(4, facts[0].importance)
        assertEquals(listOf("sara", "berlin"), facts[0].entities)

        // importance is clamped to 1..5, comma-separated entities and replaces are supported
        assertEquals(5, facts[1].importance)
        assertEquals(listOf("dentist", "appointment"), facts[1].entities)
        assertEquals(listOf(3L, 7L), facts[1].replaces)

        assertEquals(2, facts[2].importance)
        assertEquals("notes", facts[2].category)
        assertTrue(facts[2].entities.isEmpty())
    }

    @Test
    fun parseExtractionReturnsEmptyForInvalidOrMissingFacts() {
        assertTrue(MemoryEngine.parseExtraction("I could not find anything.").isEmpty())
        assertTrue(MemoryEngine.parseExtraction("""{"facts":[]}""").isEmpty())
        assertTrue(MemoryEngine.parseExtraction("""{"facts":"nope"}""").isEmpty())
        assertTrue(MemoryEngine.parseExtraction("""{bad json""").isEmpty())
    }

    @Test
    fun parseDecisionReadsNotifyAndSilentAnswers() {
        assertEquals(true to "Sara asked if you can pick up the kids at 5 today.", ProactiveEngine.parseDecision("""{"action":"notify","message":"Sara asked if you can pick up the kids at 5 today.","ref":"msg"}"""))
        assertEquals(true to "Sara asked if you can pick up the kids at 5 today.", ProactiveEngine.parseDecision("```json\n{\"action\":\"NOTIFY\",\"message\":\"Sara asked if you can pick up the kids at 5 today.\"}\n```"))
        val silent = ProactiveEngine.parseDecision("""{"action":"silent","message":""}""")
        assertEquals(false, silent!!.first)
        assertNull(silent.second)
        // "notify" without a usable message must not be treated as a message
        assertEquals(false to null, ProactiveEngine.parseDecision("""{"action":"notify","message":""}"""))
        assertNull(ProactiveEngine.parseDecision("no json here"))
        assertNull(ProactiveEngine.parseDecision("""{"message":"missing action"}"""))
    }

    @Test
    fun parseDecisionToleratesAlternateModelSchemas() {
        val msg = "Sara asked if you can pick up the kids at 5 today."
        assertEquals(true to msg, ProactiveEngine.parseDecision("""{"decision":"speak","text":"$msg"}"""))
        assertEquals(true to msg, ProactiveEngine.parseDecision("""{"should_notify":true,"reply":"$msg"}"""))
        assertEquals(true to msg, ProactiveEngine.parseDecision("""{"notify":"true","message":"$msg"}"""))
        assertEquals(true to msg, ProactiveEngine.parseDecision("""{"action":"yes","message":"$msg"}"""))
        val silent = ProactiveEngine.parseDecision("""{"decision":"skip","message":""}""")
        assertEquals(false, silent!!.first)
        assertNull(silent.second)
        assertEquals(false to null, ProactiveEngine.parseDecision("""{"should_notify":false,"message":"$msg"}"""))
        assertNull(ProactiveEngine.parseDecision("""{"action":"maybe","message":"$msg"}"""))
    }

    @Test
    fun toolCallCollectorMergesFragmentsByIndex() {
        val collector = ToolCallCollector()
        collector.add(StreamEvent.ToolCallDelta(0, "call_1", "search_", "{\"query\":"))
        collector.add(StreamEvent.ToolCallDelta(0, null, "messages", "\"sara\"}"))
        collector.add(StreamEvent.ToolCallDelta(1, null, "list_memories", null))
        val calls = collector.build("fallback")
        assertEquals(2, calls.size)
        assertEquals("call_1", calls[0].id)
        assertEquals("search_messages", calls[0].name)
        assertEquals("{\"query\":\"sara\"}", calls[0].arguments)
        assertEquals("fallback_1", calls[1].id)
        assertEquals("{}", calls[1].arguments)
        assertTrue(ToolCallCollector().isEmpty())
    }

    @Test
    fun apiMessageSerializationMatchesOpenAiChatShape() {
        val system = ApiMessage.System("you are helpful").toJson()
        assertEquals("system", system["role"]!!.jsonPrimitive.content)
        assertEquals("you are helpful", system["content"]!!.jsonPrimitive.content)

        val assistant = ApiMessage.Assistant(
            content = null,
            toolCalls = listOf(ApiToolCall("call_1", "search_messages", "{\"limit\":5}")),
        ).toJson()
        assertEquals("assistant", assistant["role"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, assistant["content"])
        val call = assistant["tool_calls"]!!.jsonArray[0].jsonObject
        assertEquals("function", call["type"]!!.jsonPrimitive.content)
        assertEquals("search_messages", call["function"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("{\"limit\":5}", call["function"]!!.jsonObject["arguments"]!!.jsonPrimitive.content)

        val plainAssistant = ApiMessage.Assistant(content = "Hello").toJson()
        assertEquals("Hello", plainAssistant["content"]!!.jsonPrimitive.content)
        assertTrue(!plainAssistant.containsKey("tool_calls"))

        val tool = ApiMessage.Tool("call_1", "search_messages", "{\"count\":0}").toJson()
        assertEquals("tool", tool["role"]!!.jsonPrimitive.content)
        assertEquals("call_1", tool["tool_call_id"]!!.jsonPrimitive.content)
        assertEquals("search_messages", tool["name"]!!.jsonPrimitive.content)
    }
}
