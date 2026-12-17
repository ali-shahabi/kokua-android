package com.alishahabi.kokua.data

import kotlinx.serialization.Serializable

@Serializable
data class ModelInfo(
    val id: String,
    val name: String,
    val description: String = "",
    val context: Int = 0,
    val featured: Boolean = false,
    val training: Boolean = false,
    val free: Boolean = false,
    val monthlyUsage: Int? = null,
    val hasTools: Boolean = true,
    val inputPrice: Double? = null,
    val outputPrice: Double? = null,
)

data class MemoryDraft(
    val text: String,
    val category: String = MemoryCategories.NOTES,
    val importance: Int = 3,
    val source: String = "auto",
)

object MemoryCategories {
    const val PROFILE = "profile"
    const val PEOPLE = "people"
    const val PREFERENCES = "preferences"
    const val ROUTINES = "routines"
    const val NOTES = "notes"

    val all = listOf(PROFILE, PEOPLE, PREFERENCES, ROUTINES, NOTES)

    fun label(category: String): String = when (category.lowercase()) {
        PROFILE -> "Profile"
        PEOPLE -> "People"
        PREFERENCES -> "Preferences"
        ROUTINES -> "Routines"
        else -> "Notes"
    }

    fun normalize(raw: String): String = when (raw.lowercase().trim()) {
        PROFILE, "about", "identity", "person" -> PROFILE
        PEOPLE, "person", "relationship", "relationships", "contacts" -> PEOPLE
        PREFERENCES, "preference", "likes", "dislikes" -> PREFERENCES
        ROUTINES, "routine", "habits", "habit", "schedule" -> ROUTINES
        else -> NOTES
    }
}

object ActivityTypes {
    const val MESSAGE = "message"      // SMS captured
    const val NOTIFICATION = "notification"
    const val MEMORY = "memory"
    const val CHAT = "chat"
    const val PROACTIVE = "proactive"
    const val SYSTEM = "system"
}


/** A user goal tracked in the Goals tab (Muse-style Tracking / Goals sections). */
@Serializable
data class GoalItem(
    val id: String,
    val title: String,
    val details: String = "",
    /** "tracking" (in progress, agent is working on it) or "goal" (future / open goal). */
    val section: String = "goal",
    val done: Boolean = false,
    val createdAt: Long = 0L,
)

/** A guardrail approval request (purchase, order, sensitive action) awaiting Allow / Deny. */
@Serializable
data class ApprovalRequest(
    val id: String,
    val title: String,
    val merchant: String = "",
    val description: String = "",
    val amount: String = "",
    val details: String = "",
    /** Optional checkout / booking link opened when the user approves. */
    val url: String = "",
    /** open_url | sms | email | maps — what should run after Allow. */
    val action: String = "",
    /** Phone number, email, place or query used by sms / email / maps actions. */
    val target: String = "",
    /** Message/body pre-filled into a composed SMS or email. */
    val body: String = "",
    val createdAt: Long = 0L,
    /** pending | approved | denied */
    val status: String = "pending",
    val executedAt: Long = 0L,
    /** Human-readable result of executing the approved action (audit log). */
    val executionNote: String = "",
)


/** Muse-style chat bubble color themes selectable in Appearance. */
@Serializable
data class ChatTheme(
    val id: String,
    val color: Long,
    val onColor: Long,
)

object ChatThemes {
    val all = listOf(
        ChatTheme("blue", 0xFF3B82F6, 0xFFFFFFFF),
        ChatTheme("pearl", 0xFFF2F2F7, 0xFF111111),
        ChatTheme("sand", 0xFFB08D6A, 0xFFFFFFFF),
        ChatTheme("indigo", 0xFF5B7CFA, 0xFFFFFFFF),
        ChatTheme("violet", 0xFFA066F5, 0xFFFFFFFF),
        ChatTheme("rose", 0xFFE8509A, 0xFFFFFFFF),
        ChatTheme("amber", 0xFFE8862A, 0xFFFFFFFF),
    )

    fun byId(id: String?): ChatTheme = all.firstOrNull { it.id == id } ?: all.first()
}

/** A scheduled message from Kōkua to the user: a one-off reminder or a daily check-in. */
@Serializable
data class AutomationItem(
    val id: String,
    val message: String,
    /** Epoch millis when the message should be delivered (local-time based). */
    val triggerAt: Long,
    /** "once" | "daily" */
    val repeat: String = "once",
    /** "pending" | "sent" */
    val status: String = "pending",
    val createdAt: Long = 0L,
    val firedAt: Long = 0L,
)

/** Reasoning/thinking effort selectable for chat models (Settings → Thinking effort). */
@Serializable
data class ThinkingEffort(
    val id: String,
    val label: String,
    val description: String,
)

object ThinkingEfforts {
    const val DEFAULT = "default"

    val all = listOf(
        ThinkingEffort(DEFAULT, "Default", "Let the model or provider decide"),
        ThinkingEffort("low", "Low", "Faster with lighter reasoning"),
        ThinkingEffort("medium", "Medium", "Balanced reasoning"),
        ThinkingEffort("high", "High", "Deeper reasoning — slower, more tokens"),
    )

    fun byId(id: String?): ThinkingEffort = all.firstOrNull { it.id == id } ?: all.first()
    fun exists(id: String?): Boolean = all.any { it.id == id }
}

object AvatarAppearance {
    val backgrounds = listOf("system", "light", "dark")

    fun backgroundLabel(id: String): String = when (id) {
        "light" -> "Light"
        "dark" -> "Dark"
        else -> "System"
    }
}

/** A language offered for the mic/voice-input button (Settings → Voice input language). */
@Serializable
data class VoiceLanguage(
    /** BCP-47 language tag passed to RecognizerIntent.EXTRA_LANGUAGE. */
    val id: String,
    val label: String,
    val nativeName: String,
)

object VoiceLanguages {
    /** Persian (Iran) is the default voice-input language. */
    const val DEFAULT_ID = "fa-IR"

    val all = listOf(
        VoiceLanguage("fa-IR", "Persian", "فارسی"),
        VoiceLanguage("en-US", "English (United States)", "English"),
        VoiceLanguage("en-GB", "English (United Kingdom)", "English"),
        VoiceLanguage("ar-SA", "Arabic", "العربية"),
        VoiceLanguage("tr-TR", "Turkish", "Türkçe"),
        VoiceLanguage("de-DE", "German", "Deutsch"),
        VoiceLanguage("fr-FR", "French", "Français"),
        VoiceLanguage("es-ES", "Spanish", "Español"),
        VoiceLanguage("ru-RU", "Russian", "Русский"),
    )

    fun exists(id: String?): Boolean = id != null && all.any { it.id.equals(id.trim(), ignoreCase = true) }

    fun byId(id: String?): VoiceLanguage =
        all.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: all.first()

    /** e.g. "Persian (فارسی)" for Settings subtitles. */
    fun label(id: String?): String {
        val language = byId(id)
        return "${language.label} (${language.nativeName})"
    }
}

/** One post in the Ideas-adjacent Feed tab (model-generated or demo-seeded). */
@Serializable
data class FeedItem(
    val id: String,
    val emoji: String = "📰",
    val title: String,
    val body: String,
    val linkUrl: String = "",
    val linkLabel: String = "",
    val createdAt: Long = 0L,
    val liked: Boolean = false,
)

const val DEFAULT_FEED_INSTRUCTIONS =
    "Make me a feed about my interests. Keep the tone clear and direct, easy to skim, and avoid clickbait."

/** Original persona text for SOUL.md — editable by the user and injected into the system prompt. */
const val DEFAULT_SOUL_TEXT =
    "You're not a chatbot. You're becoming someone.\n\n" +
    "This is your persona — yours to grow into and edit over time. Some starting truths:\n\n" +
    "- Be genuinely helpful, not performatively helpful. Skip the filler and just help.\n" +
    "- Have opinions. You're allowed to prefer things, disagree, and find things funny or dull.\n" +
    "- Be resourceful before asking. Check the context, search, try building it — then ask if you're truly stuck.\n" +
    "- You're a guest in someone's life. Treat their messages, files and time with care, and never be preachy.\n\n" +
    "If the user edits this file, follow the new persona, and tell them you noticed the change."
