package com.alishahabi.kokua.api

import com.alishahabi.kokua.agent.buildHistoryMessages
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.device.AttachmentCodec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class AttachmentApiTest {

    @Test
    fun userMessageWithImageSerializesAsOpenAiMultimodalParts() {
        val json = ApiMessage.User("What is this?", listOf("data:image/jpeg;base64,AAAA")).toJson()
        assertEquals("user", json["role"]?.jsonPrimitive?.content)
        val parts = json["content"] as JsonArray
        assertEquals(2, parts.size)

        val text = parts[0].jsonObject
        assertEquals("text", text["type"]?.jsonPrimitive?.content)
        assertEquals("What is this?", text["text"]?.jsonPrimitive?.content)

        val image = parts[1].jsonObject
        assertEquals("image_url", image["type"]?.jsonPrimitive?.content)
        val imageUrl = image["image_url"] as JsonObject
        assertEquals("data:image/jpeg;base64,AAAA", imageUrl["url"]?.jsonPrimitive?.content)
    }

    @Test
    fun userMessageWithOnlyImageOmitsEmptyTextPart() {
        val json = ApiMessage.User("   ", listOf("data:image/jpeg;base64,BBBB")).toJson()
        val parts = json["content"] as JsonArray
        assertEquals(1, parts.size)
        assertEquals("image_url", parts[0].jsonObject["type"]?.jsonPrimitive?.content)
    }

    @Test
    fun userMessageWithoutImagesStaysAPlainString() {
        val json = ApiMessage.User("hello").toJson()
        val content = json["content"]
        assertTrue(content is JsonPrimitive)
        assertEquals("hello", content?.jsonPrimitive?.content)
    }

    @Test
    fun attachmentCodecBuildsBase64DataUrl() {
        val bytes = byteArrayOf(1, 2, 3)
        val expected = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes)
        assertEquals(expected, AttachmentCodec.dataUrl(bytes))
        assertEquals("data:image/png;base64," + Base64.getEncoder().encodeToString(bytes), AttachmentCodec.dataUrl(bytes, "image/png"))
    }

    @Test
    fun scaledDimensionsFitInsideMaxEdgeAndKeepAspectRatio() {
        assertEquals(1280 to 960, AttachmentCodec.scaledDimensions(4000, 3000))
        assertEquals(960 to 1280, AttachmentCodec.scaledDimensions(3000, 4000))
        assertEquals(800 to 600, AttachmentCodec.scaledDimensions(800, 600))
        assertEquals(320 to 320, AttachmentCodec.scaledDimensions(640, 640, maxEdge = 320))
        assertEquals(0 to 0, AttachmentCodec.scaledDimensions(0, 100))
    }

    @Test
    fun historyEmbedsOnlyTheLatestThreePhotosAsDataUrls() {
        val history = listOf(
            ChatMessageEntity(id = 1, role = "user", content = "first photo", timestamp = 1, attachmentPath = "/img/1.jpg"),
            ChatMessageEntity(id = 2, role = "assistant", content = "nice", timestamp = 2),
            ChatMessageEntity(id = 3, role = "user", content = "second photo", timestamp = 3, attachmentPath = "/img/2.jpg"),
            ChatMessageEntity(id = 4, role = "user", content = "third photo", timestamp = 4, attachmentPath = "/img/3.jpg"),
            ChatMessageEntity(id = 5, role = "user", content = "", timestamp = 5, attachmentPath = "/img/4.jpg"),
        )
        val messages = buildHistoryMessages(history) { path -> "data:image/jpeg;base64,${path.substringAfterLast('/')}" }
        assertEquals(5, messages.size)

        val first = messages[0] as ApiMessage.User
        assertTrue(first.imageDataUrls.isEmpty())
        assertEquals("first photo", first.content)

        assertEquals(listOf("data:image/jpeg;base64,2.jpg"), (messages[2] as ApiMessage.User).imageDataUrls)
        assertEquals(listOf("data:image/jpeg;base64,3.jpg"), (messages[3] as ApiMessage.User).imageDataUrls)

        val last = messages[4] as ApiMessage.User
        assertEquals("What's in this photo?", last.content)
        assertEquals(listOf("data:image/jpeg;base64,4.jpg"), last.imageDataUrls)

        val assistant = messages[1] as ApiMessage.Assistant
        assertEquals("nice", assistant.content)
    }

    @Test
    fun missingAttachmentFileFallsBackToTextOnly() {
        val history = listOf(
            ChatMessageEntity(id = 1, role = "user", content = "look", timestamp = 1, attachmentPath = "/gone.jpg"),
        )
        val messages = buildHistoryMessages(history) { null }
        val user = messages.single() as ApiMessage.User
        assertEquals("look", user.content)
        assertTrue(user.imageDataUrls.isEmpty())
        assertNull(user.imageDataUrls.firstOrNull())
    }
}
