package com.pulsetv.youtube.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulsetv.youtube.data.repository.YouTubeRepository
import com.pulsetv.youtube.domain.model.YtShelf
import com.pulsetv.youtube.domain.model.YtVideo
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val isLoading: Boolean = true,
    val shelves: List<YtShelf> = emptyList(),
    val stageVideo: YtVideo? = null,
    val error: String? = null,
) {
    val hasVideos: Boolean get() = shelves.any { it.videos.isNotEmpty() }
}

class HomeViewModel(
    private val repository: YouTubeRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var focusDebounceJob: Job? = null

    init {
        refresh()
    }

    fun refresh(silent: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isLoading = !it.hasVideos, error = null) }
            }
            try {
                val shelves = repository.loadHomeShelves()
                val all = shelves.flatMap { it.videos }
                _uiState.update { current ->
                    val preserved = current.stageVideo?.let { prev ->
                        all.firstOrNull { it.id == prev.id }
                    } ?: all.firstOrNull()
                    current.copy(
                        isLoading = false,
                        shelves = shelves,
                        stageVideo = preserved,
                        error = null,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = e.message ?: "Не удалось загрузить Главную YouTube",
                    )
                }
            }
        }
    }

    fun onVideoFocused(video: YtVideo) {
        if (_uiState.value.stageVideo?.id == video.id) return
        focusDebounceJob?.cancel()
        focusDebounceJob = viewModelScope.launch {
            delay(140L)
            _uiState.update { it.copy(stageVideo = video) }
        }
    }
}
