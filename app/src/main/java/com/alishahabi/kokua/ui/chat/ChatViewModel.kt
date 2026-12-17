package com.alishahabi.kokua.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.alishahabi.kokua.agent.AgentEvent
import com.alishahabi.kokua.agent.ToolTrace
import com.alishahabi.kokua.data.ChatMessageEntity
import com.alishahabi.kokua.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatUiState(
    val messages: List<ChatMessageEntity> = emptyList(),
    val streamingText: String = "",
    val streamingTraces: List<ToolTrace> = emptyList(),
    val isGenerating: Boolean = false,
    val statusText: String = "",
    val error: String? = null,
)

class ChatViewModel(private val container: AppContainer) : ViewModel() {
    private val _ui = MutableStateFlow(ChatUiState())
    val ui: StateFlow<ChatUiState> = _ui.asStateFlow()

    private var generateJob: Job? = null

    init {
        // One continuous chat: observe the main conversation for the lifetime of the ViewModel.
        viewModelScope.launch {
            container.db.chatDao().observeMain().collect { all ->
                _ui.update { it.copy(messages = all.takeLast(400)) }
            }
        }
    }

    fun sendMessage(raw: String, attachmentPath: String? = null) {
        val text = raw.trim()
        if ((text.isEmpty() && attachmentPath == null) || _ui.value.isGenerating) return
        viewModelScope.launch {
            container.db.chatDao().insert(
                ChatMessageEntity(
                    role = "user",
                    content = text,
                    timestamp = System.currentTimeMillis(),
                    attachmentPath = attachmentPath,
                )
            )
            startGeneration()
        }
    }

    fun retry() {
        if (_ui.value.isGenerating) return
        startGeneration()
    }

    fun stop() {
        generateJob?.cancel()
    }

    fun dismissError() {
        _ui.update { it.copy(error = null) }
    }

    fun clearConversation() {
        generateJob?.cancel()
        generateJob = null
        viewModelScope.launch {
            container.db.chatDao().clear()
            container.attachments.clearAll()
            container.settings.setSummary("", 0L)
            _ui.update {
                it.copy(streamingText = "", streamingTraces = emptyList(), isGenerating = false, statusText = "", error = null)
            }
        }
    }

    private fun startGeneration() {
        _ui.update {
            it.copy(
                isGenerating = true,
                streamingText = "",
                streamingTraces = emptyList(),
                statusText = "Thinking…",
                error = null,
            )
        }
        generateJob = viewModelScope.launch {
            try {
                val history = loadHistory()
                val result = container.agent.respond(history) { event -> handleEvent(event) }
                val state = container.settings.state.value
                val modelLabel = if (state.demoMode) "demo" else state.modelId
                container.db.chatDao().insert(
                    ChatMessageEntity(
                        role = "assistant",
                        content = result.text,
                        timestamp = System.currentTimeMillis(),
                        model = modelLabel,
                    )
                )
                _ui.update {
                    it.copy(
                        isGenerating = false,
                        streamingText = "",
                        streamingTraces = emptyList(),
                        statusText = "",
                        error = null,
                    )
                }
                // Post-turn housekeeping off the UI path: embed new memories + compact if needed.
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { container.memoryEngine.embedMissing() }
                    runCatching { container.memoryEngine.maybeCompact() }
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) {
                    val partial = _ui.value.streamingText.trim()
                    if (partial.isNotEmpty()) {
                        val state = container.settings.state.value
                        runCatching {
                            container.db.chatDao().insert(
                                ChatMessageEntity(
                                    role = "assistant",
                                    content = partial,
                                    timestamp = System.currentTimeMillis(),
                                    model = if (state.demoMode) "demo" else state.modelId,
                                )
                            )
                        }
                    }
                    _ui.update {
                        it.copy(
                            isGenerating = false,
                            streamingText = "",
                            streamingTraces = emptyList(),
                            statusText = "",
                        )
                    }
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        isGenerating = false,
                        streamingText = "",
                        streamingTraces = emptyList(),
                        statusText = "",
                        error = e.message ?: "Something went wrong. Please try again.",
                    )
                }
            } finally {
                generateJob = null
            }
        }
    }

    private suspend fun handleEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.Status -> {
                val status = event.text
                _ui.update { it.copy(statusText = status) }
            }
            is AgentEvent.TextDelta -> {
                val delta = event.text
                _ui.update { it.copy(streamingText = it.streamingText + delta) }
            }
            is AgentEvent.ToolStarted -> {
                val trace = event.trace
                _ui.update { state -> state.copy(streamingTraces = state.streamingTraces + trace) }
            }
            is AgentEvent.ToolFinished -> {
                val trace = event.trace
                _ui.update { state ->
                    state.copy(streamingTraces = state.streamingTraces.map { if (it.id == trace.id) trace else it })
                }
            }
        }
    }

    /** Recent turns within a character budget; older context comes from the rolling summary. */
    private suspend fun loadHistory(): List<ChatMessageEntity> {
        val state = container.settings.state.value
        val latest = container.db.chatDao().latest(60).sortedBy { it.id }
        val pool = if (state.summarizedUpToId > 0) {
            latest.filter { it.id > state.summarizedUpToId }
        } else latest
        val picked = ArrayDeque<ChatMessageEntity>()
        var chars = 0
        for (message in pool.asReversed()) {
            val cost = message.content.length + 32
            if (picked.size >= 8 && chars + cost > HISTORY_CHAR_BUDGET) break
            picked.addFirst(message)
            chars += cost
        }
        return picked.toList()
    }

    companion object {
        private const val HISTORY_CHAR_BUDGET = 56_000

        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { ChatViewModel(container) }
        }
    }


}
