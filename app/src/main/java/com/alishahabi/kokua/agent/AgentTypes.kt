package com.alishahabi.kokua.agent

import com.alishahabi.kokua.data.ChatMessageEntity

data class ToolTrace(
    val id: String,
    val name: String,
    val title: String,
    val summary: String = "",
    val detail: String = "",
    val running: Boolean = true,
    val ok: Boolean = true,
)

sealed interface AgentEvent {
    /** Transient line shown under the avatar while working. */
    data class Status(val text: String) : AgentEvent
    data class TextDelta(val text: String) : AgentEvent
    data class ToolStarted(val trace: ToolTrace) : AgentEvent
    data class ToolFinished(val trace: ToolTrace) : AgentEvent
}

data class AgentResult(
    val text: String,
    val traces: List<ToolTrace>,
)

/** Common interface for the real OpenCode Go agent and the debug-only demo responder. */
interface AgentEngine {
    /**
     * @param history full stored transcript in chronological order, ending with the newest user message.
     */
    suspend fun respond(history: List<ChatMessageEntity>, onEvent: suspend (AgentEvent) -> Unit): AgentResult
}
