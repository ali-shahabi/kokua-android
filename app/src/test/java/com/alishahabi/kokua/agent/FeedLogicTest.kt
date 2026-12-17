package com.alishahabi.kokua.agent

import com.alishahabi.kokua.data.AvatarAppearance
import com.alishahabi.kokua.data.ChatThemes
import com.alishahabi.kokua.data.FeedItem
import com.alishahabi.kokua.data.ThinkingEfforts
import com.alishahabi.kokua.data.VoiceLanguages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedLogicTest {

    @Test
    fun parseFeedItemsReadsBareJsonArrayAndSanitizesLinks() {
        val now = 1_000_000L
        val raw = """
            [
              {"emoji":"☕","title":"Morning idea","body":"A short useful post.","linkLabel":"Read more","linkUrl":"https://example.com/a"},
              {"title":"No emoji or link","body":"Second post.","linkUrl":"javascript:alert(1)","linkLabel":"Bad"},
              {"emoji":"🧪","title":"","body":"Dropped because title is blank."},
              {"emoji":"🧪","title":"Dropped too","body":""}
            ]
        """.trimIndent()
        val items = parseFeedItems(raw, now)
        assertEquals(2, items.size)
        assertEquals("☕", items[0].emoji)
        assertEquals("Morning idea", items[0].title)
        assertEquals("https://example.com/a", items[0].linkUrl)
        assertEquals("Read more", items[0].linkLabel)
        assertEquals(now, items[0].createdAt)
        assertEquals("feed_1000000_0", items[0].id)
        assertEquals("✨", items[1].emoji)
        assertEquals("", items[1].linkUrl)
        assertEquals("", items[1].linkLabel)
        assertEquals("feed_1000000_1", items[1].id)
    }

    @Test
    fun parseFeedItemsAcceptsCodeFencesAndWrapperObject() {
        val fenced = "```json\n[{\"emoji\":\"📬\",\"title\":\"Fenced\",\"body\":\"Body text.\"}]\n```"
        val fromFence = parseFeedItems(fenced, 42L)
        assertEquals(listOf("Fenced"), fromFence.map { it.title })

        val wrapped = """{"items":[{"emoji":"🎯","title":"Wrapped","body":"Wrapped body."}]}"""
        val fromWrapper = parseFeedItems(wrapped, 43L)
        assertEquals(listOf("Wrapped"), fromWrapper.map { it.title })
    }

    @Test
    fun parseFeedItemsReturnsEmptyForGarbageOrTooManyItems() {
        assertTrue(parseFeedItems("not json at all", 1L).isEmpty())
        assertTrue(parseFeedItems("", 1L).isEmpty())
        val many = (1..9).joinToString(prefix = "[", postfix = "]") { i ->
            """{"emoji":"📰","title":"Post $i","body":"Body $i."}"""
        }
        assertEquals(6, parseFeedItems(many, 1L).size)
    }

    @Test
    fun feedNeedsRefreshOnlyWhenEmptyOrOlderThanSixHours() {
        val now = 10_000_000L
        assertTrue(feedNeedsRefresh(emptyList(), now))
        val fresh = listOf(FeedItem(id = "a", title = "T", body = "B", createdAt = now - 60_000L))
        assertFalse(feedNeedsRefresh(fresh, now))
        val stale = listOf(FeedItem(id = "a", title = "T", body = "B", createdAt = now - 7 * 3_600_000L))
        assertTrue(feedNeedsRefresh(stale, now))
    }

    @Test
    fun chatThemesAndAvatarAppearanceExposeExpectedOptions() {
        assertEquals(listOf("blue", "pearl", "sand", "indigo", "violet", "rose", "amber"), ChatThemes.all.map { it.id })
        assertEquals("blue", ChatThemes.byId("unknown").id)
        assertEquals(0xFF3B82F6, ChatThemes.byId("blue").color)
        assertEquals(0xFF111111, ChatThemes.byId("pearl").onColor)

        assertEquals(listOf("system", "light", "dark"), AvatarAppearance.backgrounds)
        assertEquals("System", AvatarAppearance.backgroundLabel("system"))
        assertEquals("Dark", AvatarAppearance.backgroundLabel("dark"))
    }

    @Test
    fun voiceLanguagesDefaultToPersianAndTolerateUnknownValues() {
        assertEquals("fa-IR", VoiceLanguages.DEFAULT_ID)
        assertEquals("fa-IR", VoiceLanguages.all.first().id)
        assertEquals("fa-IR", VoiceLanguages.byId(null).id)
        assertEquals("fa-IR", VoiceLanguages.byId("unknown").id)
        assertEquals("fa-IR", VoiceLanguages.byId("FA-ir").id)
        assertEquals("en-US", VoiceLanguages.byId("en-US").id)
        assertEquals("en-GB", VoiceLanguages.byId("en-gb").id)
        assertEquals("Persian (فارسی)", VoiceLanguages.label("fa-IR"))
        assertEquals("English (United States) (English)", VoiceLanguages.label("en-US"))
        assertTrue(VoiceLanguages.exists("en-US"))
        assertTrue(VoiceLanguages.exists("ru-ru"))
        assertFalse(VoiceLanguages.exists("xx-YY"))
        assertFalse(VoiceLanguages.exists(null))
    }

    @Test
    fun thinkingEffortsDefaultToDefaultAndValidate() {
        assertEquals("default", ThinkingEfforts.DEFAULT)
        assertEquals(listOf("default", "low", "medium", "high"), ThinkingEfforts.all.map { it.id })
        assertEquals("default", ThinkingEfforts.byId(null).id)
        assertEquals("default", ThinkingEfforts.byId("unknown").id)
        assertEquals("high", ThinkingEfforts.byId("high").id)
        assertEquals("High", ThinkingEfforts.byId("high").label)
        assertTrue(ThinkingEfforts.exists("medium"))
        assertFalse(ThinkingEfforts.exists("ultra"))
    }

}
