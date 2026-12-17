package com.alishahabi.kokua.ui.memory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.alishahabi.kokua.data.MemoryEntity
import com.alishahabi.kokua.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MemoryViewModel(private val container: AppContainer) : ViewModel() {
    val memories: StateFlow<List<MemoryEntity>> = container.memoryRepository.memories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _category = MutableStateFlow<String?>(null)
    val category: StateFlow<String?> = _category.asStateFlow()

    val filtered: StateFlow<List<MemoryEntity>> = combine(memories, _query, _category) { list, q, cat ->
        val needle = q.trim().lowercase()
        list.filter { m ->
            (cat == null || m.category == cat) &&
                (needle.isEmpty() || m.text.lowercase().contains(needle) || m.entities.lowercase().contains(needle))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setQuery(value: String) { _query.value = value }

    fun setCategory(value: String?) { _category.value = value }

    fun add(text: String, category: String, importance: Int) {
        viewModelScope.launch {
            runCatching { container.memoryRepository.add(text, category, importance, source = "manual") }
            runCatching { container.memoryEngine.embedMissing() }
        }
    }

    fun update(id: Long, text: String, category: String, importance: Int) {
        viewModelScope.launch {
            runCatching { container.memoryRepository.update(id, text, category, importance) }
            runCatching { container.memoryEngine.embedMissing() }
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            runCatching { container.memoryRepository.delete(id) }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { MemoryViewModel(container) }
        }
    }
}
