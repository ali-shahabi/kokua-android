package com.alishahabi.kokua.api

import com.alishahabi.kokua.data.ModelInfo

/**
 * A model provider Kōkua can talk to with the user's own API key.
 * Each provider stores its key separately (encrypted) so several can be connected at once.
 */
data class AiProvider(
    val id: String,
    /** Full display name, e.g. "ChatGPT (OpenAI)". */
    val name: String,
    val shortName: String,
    val tagline: String,
    /** Placeholder shown in the key field. */
    val keyHint: String,
    val consoleUrl: String,
    val consoleLabel: String,
    val notice: String,
    /** True only for OpenCode Go, which exposes usage meters. */
    val usageSupported: Boolean,
    /** True when the provider has an OpenAI-compatible embeddings endpoint. */
    val embeddingsSupported: Boolean,
    /** Preferred model ids in priority order (exact match first, then substring). */
    val preferredModelIds: List<String>,
    /** Two-letter badge for the provider tile. */
    val badge: String,
    /** ARGB color for the provider tile. */
    val brandColor: Long,
)

object AiProviders {
    const val OPENCODE = "opencode"
    const val OPENROUTER = "openrouter"
    const val OPENAI = "openai"
    const val GEMINI = "gemini"
    const val CUSTOM = "custom"

    val all: List<AiProvider> = listOf(
        AiProvider(
            id = OPENCODE,
            name = "OpenCode Go",
            shortName = "OpenCode",
            tagline = "Models included with your OpenCode Go plan.",
            keyHint = "oc_sk_…",
            consoleUrl = "https://opencode.ai/console",
            consoleLabel = "Get a key at opencode.ai/console",
            notice = "An active OpenCode Go subscription is required. OpenCode Go is tuned for coding-agent traffic; use it within its terms.",
            usageSupported = true,
            embeddingsSupported = true,
            preferredModelIds = listOf("deepseek-v4.1-flash"),
            badge = "OC",
            brandColor = 0xFF0A7CFF,
        ),
        AiProvider(
            id = OPENROUTER,
            name = "OpenRouter",
            shortName = "OpenRouter",
            tagline = "One key for GPT, Claude, Gemini, DeepSeek and more.",
            keyHint = "sk-or-v1-…",
            consoleUrl = "https://openrouter.ai/keys",
            consoleLabel = "Get a key at openrouter.ai/keys",
            notice = "Your key is billed by OpenRouter. Many models have a free variant (rate-limited); paid models use your OpenRouter credits.",
            usageSupported = false,
            embeddingsSupported = false,
            preferredModelIds = listOf(
                "deepseek/deepseek-chat",
                "openai/gpt-4o-mini",
                "google/gemini-2.0-flash",
                "anthropic/claude-3.5",
            ),
            badge = "OR",
            brandColor = 0xFF6467F2,
        ),
        AiProvider(
            id = OPENAI,
            name = "ChatGPT (OpenAI)",
            shortName = "ChatGPT",
            tagline = "Use your OpenAI API key for GPT models.",
            keyHint = "sk-…",
            consoleUrl = "https://platform.openai.com/api-keys",
            consoleLabel = "Get a key at platform.openai.com",
            notice = "Uses your OpenAI API key and is billed by OpenAI. Set a spending limit in your OpenAI dashboard if you want a cap.",
            usageSupported = false,
            embeddingsSupported = true,
            preferredModelIds = listOf(
                "gpt-4.1-mini",
                "gpt-4o-mini",
                "gpt-5-mini",
                "gpt-4.1",
                "gpt-5",
                "gpt-4o",
                "o4-mini",
                "o3-mini",
            ),
            badge = "AI",
            brandColor = 0xFF10A37F,
        ),
        AiProvider(
            id = GEMINI,
            name = "Google Gemini",
            shortName = "Gemini",
            tagline = "Use a Gemini API key from Google AI Studio.",
            keyHint = "AIza…",
            consoleUrl = "https://aistudio.google.com/app/apikey",
            consoleLabel = "Get a key at aistudio.google.com",
            notice = "Uses your Google AI Studio (Gemini API) key. The free tier has rate limits; paid keys have higher quotas.",
            usageSupported = false,
            embeddingsSupported = false,
            preferredModelIds = listOf(
                "gemini-2.5-flash",
                "gemini-flash",
                "gemini-2.0-flash",
                "gemini-1.5-flash",
                "gemini-2.5-pro",
                "gemini-pro",
            ),
            badge = "G",
            brandColor = 0xFF4285F4,
        ),
        AiProvider(
            id = CUSTOM,
            name = "Custom (OpenAI-compatible)",
            shortName = "Custom",
            tagline = "Any OpenAI-compatible endpoint — enter its base URL, API key and model.",
            keyHint = "sk-… (leave empty if your server needs no key)",
            consoleUrl = "",
            consoleLabel = "",
            notice = "Requests go directly to the base URL you enter. Only OpenAI-compatible /chat/completions and /models endpoints are supported; a model id is optional when /models lists models.",
            usageSupported = false,
            embeddingsSupported = false,
            preferredModelIds = emptyList(),
            badge = "CX",
            brandColor = 0xFF5E5CE6,
        ),
    )

    fun byId(id: String?): AiProvider = all.firstOrNull { it.id == id } ?: all.first()

    fun exists(id: String?): Boolean = all.any { it.id == id }

    /**
     * Picks the best default model for a provider: exact preferred ids first, then preferred
     * substrings (so newer dated variants still match), then a featured model, then the first one.
     */
    fun pickPreferred(providerId: String, models: List<ModelInfo>): ModelInfo? {
        if (models.isEmpty()) return null
        val preferred = byId(providerId).preferredModelIds
        for (token in preferred) {
            models.firstOrNull { it.id.equals(token, ignoreCase = true) }?.let { return it }
        }
        for (token in preferred) {
            models.firstOrNull { it.id.contains(token, ignoreCase = true) }?.let { return it }
        }
        return models.firstOrNull { it.featured } ?: models.first()
    }
}
