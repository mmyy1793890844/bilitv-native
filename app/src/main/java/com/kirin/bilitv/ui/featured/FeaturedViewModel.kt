package com.kirin.bilitv.ui.featured

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.network.VideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class FeaturedViewModel(
  private val videoRepository: VideoRepository,
) : ViewModel() {
  private val _viewState = MutableStateFlow(FeaturedViewState())
  val viewState: StateFlow<FeaturedViewState> = _viewState.asStateFlow()

  private var firstPageJob: Job? = null
  private var nextPageJob: Job? = null
  private var firstPageRequestId = 0
  private var firstPageRequested = false
  private var handledManualRefreshKey = 0

  fun loadFirstPageIfEmpty() {
    if (firstPageRequested) {
      return
    }
    requestFirstPage()
  }

  fun refreshForManualKey(manualRefreshKey: Int): Boolean {
    if (manualRefreshKey <= 0 || manualRefreshKey == handledManualRefreshKey) {
      return false
    }
    handledManualRefreshKey = manualRefreshKey
    requestFirstPage()
    return true
  }

  fun retry() {
    requestFirstPage()
  }

  fun loadNextPage() {
    val current = _viewState.value
    if (current.loading || current.loadingMore || current.endReached || current.failedMessage.isNotEmpty()) {
      return
    }
    if (current.videos.isEmpty()) {
      requestFirstPage()
      return
    }

    val idxToLoad = current.nextIdx
    _viewState.value = current.copy(loadingMore = true)

    nextPageJob?.cancel()
    nextPageJob = viewModelScope.launch {
      val nextState = try {
        val nextVideos = videoRepository.getRecommendVideos(idx = idxToLoad)
        val latest = _viewState.value
        val mergedVideos = latest.videos.appendUniqueByBvid(nextVideos)
        latest.copy(
          videos = mergedVideos,
          nextIdx = idxToLoad + 1,
          loadingMore = false,
          endReached = nextVideos.size < FeaturedPageSize ||
            mergedVideos.size == latest.videos.size,
        )
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        _viewState.value.copy(
          loadingMore = false,
          failedMessage = error.message.orEmpty(),
        )
      }
      _viewState.value = nextState
    }
  }

  private fun requestFirstPage() {
    firstPageRequested = true
    val requestId = ++firstPageRequestId
    firstPageJob?.cancel()
    nextPageJob?.cancel()
    _viewState.value = FeaturedViewState(loading = true)

    firstPageJob = viewModelScope.launch {
      val nextState = try {
        val videos = videoRepository.getRecommendVideos(idx = FirstIdx)
        if (videos.isEmpty()) {
          FeaturedViewState(loading = false, endReached = true)
        } else {
          FeaturedViewState(
            videos = videos,
            // fresh_idx 按页递增，与推荐页 RecommendViewModel 的 idx 计算口径一致。
            nextIdx = FirstIdx + 1,
            loading = false,
            endReached = videos.size < FeaturedPageSize,
          )
        }
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        FeaturedViewState(loading = false, failedMessage = error.message.orEmpty())
      }

      if (firstPageRequestId != requestId) {
        return@launch
      }
      _viewState.value = nextState
    }
  }

  companion object {
    fun factory(videoRepository: VideoRepository): ViewModelProvider.Factory {
      return viewModelFactory {
        initializer {
          FeaturedViewModel(videoRepository = videoRepository)
        }
      }
    }
  }
}

internal data class FeaturedViewState(
  val videos: List<VideoSummary> = emptyList(),
  val nextIdx: Int = FirstIdx,
  val loading: Boolean = true,
  val loadingMore: Boolean = false,
  val endReached: Boolean = false,
  val failedMessage: String = "",
)

private fun List<VideoSummary>.appendUniqueByBvid(nextVideos: List<VideoSummary>): List<VideoSummary> {
  if (nextVideos.isEmpty()) {
    return this
  }
  val knownBvids = mapTo(mutableSetOf()) { video -> video.bvid }
  return this + nextVideos.filter { video -> knownBvids.add(video.bvid) }
}

private const val FirstIdx = 0
private const val FeaturedPageSize = 20
