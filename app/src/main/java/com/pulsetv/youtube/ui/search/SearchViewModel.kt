package com.pulsetv.youtube.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulsetv.youtube.data.repository.YouTubeRepository
import com.pulsetv.youtube.domain.model.YtVideo
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val results: List<YtVideo> = emptyList(),
    val focusedVideo: YtVideo? = null,
    val error: String? = null,
)

class SearchViewModel(
    private val repository: YouTubeRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChanged(newQuery: String) {
        _uiState.update { it.copy(query = newQuery, error = null) }
        searchJob?.cancel()

        val trimmed = newQuery.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(isSearching = false, results = emptyList(), focusedVideo = null) }
            return
        }

        searchJob = viewModelScope.launch {
            delay(360L)
            _uiState.update { it.copy(isSearching = true, error = null) }
            try {
                val found = repository.searchVideos(trimmed)
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        results = found,
                        focusedVideo = found.firstOrNull(),
                        error = null,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        error = e.message ?: "Ошибка поиска YouTube",
                    )
                }
            }
        }
    }

    fun onVideoFocused(video: YtVideo) {
        _uiState.update { it.copy(focusedVideo = video) }
    }

    fun clearQuery() {
        searchJob?.cancel()
        _uiState.value = SearchUiState()
    }
}
