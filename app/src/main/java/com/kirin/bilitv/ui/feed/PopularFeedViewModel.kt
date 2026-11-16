package com.kirin.bilitv.ui.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.network.VideoRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * vc149：历史板块里的「热门」页——直接复用首页热门分区的分页接口（ps=20），
 * 不新开一套数据源，保证热门榜单口径和首页完全一致。
 */
internal class PopularFeedViewModel(
  private val videoRepository: VideoRepository,
) : ViewModel(), PagedFeedController {
  private val _viewState = MutableStateFlow(UserFeedViewState())
  override val viewState: StateFlow<UserFeedViewState> = _viewState.asStateFlow()

  private var loadedPage = 0
  private var loadedOnce = false
  private var handledManualRefreshKey = 0
  private var firstPageRequestId = 0
  private var firstPageJob: Job? = null
  private var nextPageJob: Job? = null

  override fun loadFirstPage(forceRefresh: Boolean) {
    if (!forceRefresh && loadedOnce) {
      return
    }
    val requestId = ++firstPageRequestId
    loadedPage = 0
    firstPageJob?.cancel()
    nextPageJob?.cancel()
    _viewState.value = UserFeedViewState(UserFeedState.Loading)

    firstPageJob = viewModelScope.launch {
      val nextState = try {
        val videos = videoRepository.getHomeSectionVideos(section = HomeSection.Popular, page = 1)
        loadedPage = 1
        if (videos.isEmpty()) {
          UserFeedState.Empty
        } else {
          UserFeedState.Success(
            videos = videos,
            loadingMore = false,
            endReached = false,
            loadMoreError = "",
          )
        }
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        UserFeedState.Failed(error.message.orEmpty())
      }
      if (firstPageRequestId != requestId) {
        return@launch
      }
      loadedOnce = true
      _viewState.value = UserFeedViewState(nextState)
    }
  }

  override fun refreshForManualKey(manualRefreshKey: Int): Boolean {
    if (manualRefreshKey <= 0 || manualRefreshKey == handledManualRefreshKey) {
      return false
    }
    handledManualRefreshKey = manualRefreshKey
    loadFirstPage(forceRefresh = true)
    return true
  }

  override fun retry() {
    loadFirstPage(forceRefresh = true)
  }

  override fun loadNextPage() {
    val currentState = _viewState.value.state as? UserFeedState.Success ?: return
    if (currentState.loadingMore || currentState.endReached) {
      return
    }
    val nextPage = loadedPage + 1
    _viewState.value = UserFeedViewState(currentState.copy(loadingMore = true, loadMoreError = ""))

    nextPageJob?.cancel()
    nextPageJob = viewModelScope.launch {
      try {
        val videos = videoRepository.getHomeSectionVideos(section = HomeSection.Popular, page = nextPage)
        val latestState = _viewState.value.state as? UserFeedState.Success ?: return@launch
        val merged = latestState.videos.appendUniqueFeedVideos(nextVideos = videos)
        loadedPage = nextPage
        _viewState.value = UserFeedViewState(
          latestState.copy(
            videos = merged,
            loadingMore = false,
            endReached = videos.isEmpty() || merged.size == latestState.videos.size,
            loadMoreError = "",
          ),
        )
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        val latestState = _viewState.value.state as? UserFeedState.Success ?: return@launch
        _viewState.value = UserFeedViewState(
          latestState.copy(loadingMore = false, loadMoreError = error.message.orEmpty()),
        )
      }
    }
  }

  companion object {
    fun factory(videoRepository: VideoRepository): ViewModelProvider.Factory {
      return viewModelFactory {
        initializer {
          PopularFeedViewModel(videoRepository = videoRepository)
        }
      }
    }
  }
}
