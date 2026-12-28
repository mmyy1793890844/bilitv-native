package com.kirin.bilitv.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.network.VideoRepository
import com.kirin.bilitv.core.pgc.PgcRepository
import com.kirin.bilitv.core.pgc.PgcSeasonCard
import com.kirin.bilitv.core.storage.SearchHistoryStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class SearchViewModel(
  private val videoRepository: VideoRepository,
  private val searchHistoryStore: SearchHistoryStore,
  private val pgcRepository: PgcRepository,
) : ViewModel() {
  private val _viewState = MutableStateFlow(SearchViewState())
  val viewState: StateFlow<SearchViewState> = _viewState.asStateFlow()

  private var suggestionsJob: Job? = null
  private var firstPageJob: Job? = null
  private var nextPageJob: Job? = null
  private var pgcSearchJob: Job? = null
  private var firstPageRequestId = 0

  init {
    viewModelScope.launch {
      searchHistoryStore.history.collect { history ->
        _viewState.value = _viewState.value.copy(searchHistory = history)
      }
    }
    // V3 搜索首页右侧「热门影视 · 官方正片」：取电影 PGC 索引前 4 部，真实海报/评分。
    viewModelScope.launch {
      val movies = runCatching { pgcRepository.getIndex(2) }.getOrNull().orEmpty()
      if (movies.isNotEmpty()) {
        _viewState.value = _viewState.value.copy(hotMovies = movies.take(4))
      }
    }
    // 真实热门搜索：B 站搜索发现 / 热搜接口动态拉取。
    viewModelScope.launch {
      val hot = runCatching { videoRepository.getHotSearchKeywords(12) }.getOrNull().orEmpty()
      if (hot.isNotEmpty()) {
        _viewState.value = _viewState.value.copy(hotSearchTerms = hot)
      }
    }
  }

  fun updateSearchText(nextText: String) {
    _viewState.value = _viewState.value.copy(searchText = nextText)
    requestSuggestions(nextText)
  }

  fun startSearch(rawQuery: String) {
    val query = rawQuery.trim()
    if (query.isBlank()) return

    viewModelScope.launch {
      searchHistoryStore.add(query)
    }

    val current = _viewState.value
    val queryChanged = current.activeQuery != query
    val nextOrderKey = if (queryChanged) SearchSortOptions.first().key else current.selectedOrderKey
    _viewState.value = current.copy(
      searchText = query,
      activeQuery = query,
      selectedOrderKey = nextOrderKey,
      pgcResults = if (queryChanged) emptyList() else current.pgcResults,
      pgcResultsLoading = true,
      resultState = SearchResultState.Loading,
    )
    loadPgcResults(query)
    loadFirstPage(query = query, orderKey = nextOrderKey)
  }

  fun backToKeyboard() {
    _viewState.value = _viewState.value.copy(activeQuery = null)
  }

  fun clear() {
    suggestionsJob?.cancel()
    firstPageJob?.cancel()
    nextPageJob?.cancel()
    pgcSearchJob?.cancel()
    _viewState.value = _viewState.value.copy(
      searchText = "",
      activeQuery = null,
      suggestions = emptyList(),
      selectedOrderKey = SearchSortOptions.first().key,
      resultState = SearchResultState.Loading,
      pgcResults = emptyList(),
      pgcResultsLoading = false,
    )
  }

  fun clearSearchHistory() {
    viewModelScope.launch {
      searchHistoryStore.clear()
    }
  }

  fun removeSearchHistory(query: String) {
    viewModelScope.launch {
      searchHistoryStore.remove(query)
    }
  }

  fun selectOrder(orderKey: String) {
    if (SearchSortOptions.none { option -> option.key == orderKey }) return

    val current = _viewState.value
    if (current.selectedOrderKey == orderKey) return

    val query = current.activeQuery ?: return
    _viewState.value = current.copy(
      selectedOrderKey = orderKey,
      resultState = SearchResultState.Loading,
    )
    loadFirstPage(query = query, orderKey = orderKey)
  }

  fun retry() {
    val current = _viewState.value
    val query = current.activeQuery ?: return
    _viewState.value = current.copy(resultState = SearchResultState.Loading, pgcResultsLoading = true)
    loadPgcResults(query)
    loadFirstPage(query = query, orderKey = current.selectedOrderKey)
  }

  private fun loadPgcResults(query: String) {
    pgcSearchJob?.cancel()
    pgcSearchJob = viewModelScope.launch {
      val result = runCatching { pgcRepository.searchBangumi(query) }.getOrNull()
      val latest = _viewState.value
      if (latest.activeQuery != query) return@launch
      _viewState.value = latest.copy(
        pgcResults = result?.seasons.orEmpty(),
        pgcResultsLoading = false,
      )
    }
  }

  fun loadNextPage() {
    val current = _viewState.value
    val query = current.activeQuery ?: return
    val currentState = current.resultState as? SearchResultState.Success ?: return
    if (currentState.loadingMore || currentState.endReached) return

    val pageToLoad = currentState.nextPage
    val orderToLoad = current.selectedOrderKey
    _viewState.value = current.copy(
      resultState = currentState.copy(
        loadingMore = true,
        loadMoreError = "",
      ),
    )

    nextPageJob?.cancel()
    nextPageJob = viewModelScope.launch {
      val nextState = try {
        val nextPageResult = videoRepository.searchVideos(
          keyword = query,
          page = pageToLoad,
          order = orderToLoad,
        )
        val latest = _viewState.value
        val latestState = latest.resultState as? SearchResultState.Success ?: return@launch
        if (
          latest.activeQuery != query ||
          latest.selectedOrderKey != orderToLoad ||
          latestState.nextPage != pageToLoad
        ) {
          return@launch
        }
        val mergedVideos = latestState.videos.appendUniqueByBvid(nextPageResult.videos)
        latestState.copy(
          videos = mergedVideos,
          nextPage = pageToLoad + 1,
          loadingMore = false,
          endReached = !nextPageResult.hasMore ||
            mergedVideos.size == latestState.videos.size,
          loadMoreError = "",
        )
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        val latestState = _viewState.value.resultState as? SearchResultState.Success
          ?: return@launch
        latestState.copy(
          loadingMore = false,
          loadMoreError = error.message.orEmpty(),
        )
      }
      val latest = _viewState.value
      _viewState.value = latest.copy(resultState = nextState)
    }
  }

  private fun requestSuggestions(searchText: String) {
    suggestionsJob?.cancel()
    if (searchText.isBlank()) {
      _viewState.value = _viewState.value.copy(suggestions = emptyList())
      return
    }

    suggestionsJob = viewModelScope.launch {
      delay(SearchSuggestionDebounceMs)
      val suggestions = runCatching {
        videoRepository.getSearchSuggestions(searchText.trim())
      }.getOrElse {
        emptyList()
      }
      if (_viewState.value.searchText == searchText) {
        _viewState.value = _viewState.value.copy(suggestions = suggestions)
      }
    }
  }

  private fun loadFirstPage(query: String, orderKey: String) {
    val requestId = ++firstPageRequestId
    firstPageJob?.cancel()
    nextPageJob?.cancel()
    firstPageJob = viewModelScope.launch {
      val nextState = try {
        val firstPageResult = videoRepository.searchVideos(
          keyword = query,
          page = FirstPage,
          order = orderKey,
        )
        if (firstPageResult.videos.isEmpty()) {
          SearchResultState.Empty
        } else {
          SearchResultState.Success(
            videos = firstPageResult.videos,
            nextPage = FirstPage + 1,
            loadingMore = false,
            endReached = !firstPageResult.hasMore,
            loadMoreError = "",
          )
        }
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        SearchResultState.Failed(error.message.orEmpty())
      }

      val latest = _viewState.value
      if (
        firstPageRequestId != requestId ||
        latest.activeQuery != query ||
        latest.selectedOrderKey != orderKey
      ) {
        return@launch
      }
      _viewState.value = latest.copy(resultState = nextState)
    }
  }

  companion object {
    fun factory(
      videoRepository: VideoRepository,
      searchHistoryStore: SearchHistoryStore,
      pgcRepository: PgcRepository,
    ): ViewModelProvider.Factory {
      return viewModelFactory {
        initializer {
          SearchViewModel(
            videoRepository = videoRepository,
            searchHistoryStore = searchHistoryStore,
            pgcRepository = pgcRepository,
          )
        }
      }
    }
  }
}

internal data class SearchViewState(
  val searchText: String = "",
  val activeQuery: String? = null,
  val suggestions: List<String> = emptyList(),
  val searchHistory: List<String> = emptyList(),
  val hotSearchTerms: List<String> = emptyList(),
  val selectedOrderKey: String = SearchSortOptions.first().key,
  val resultState: SearchResultState = SearchResultState.Loading,
  /** V3：官方影视（PGC）搜索结果置顶，与 UP 主视频分栏。 */
  val pgcResults: List<PgcSeasonCard> = emptyList(),
  val pgcResultsLoading: Boolean = false,
  /** V3 搜索首页：热门影视（官方正片）。 */
  val hotMovies: List<PgcSeasonCard> = emptyList(),
)

internal sealed interface SearchResultState {
  data object Loading : SearchResultState
  data object Empty : SearchResultState
  data class Failed(val message: String) : SearchResultState
  data class Success(
    val videos: List<VideoSummary>,
    val nextPage: Int,
    val loadingMore: Boolean,
    val endReached: Boolean,
    val loadMoreError: String,
  ) : SearchResultState
}

internal data class SearchSortOption(
  val key: String,
  val titleRes: Int,
)

internal val SearchSortOptions = listOf(
  SearchSortOption("totalrank", R.string.search_sort_totalrank),
  SearchSortOption("click", R.string.search_sort_click),
  SearchSortOption("pubdate", R.string.search_sort_pubdate),
  SearchSortOption("dm", R.string.search_sort_dm),
)

private fun List<VideoSummary>.appendUniqueByBvid(nextVideos: List<VideoSummary>): List<VideoSummary> {
  if (nextVideos.isEmpty()) {
    return this
  }
  val knownBvids = mapTo(mutableSetOf()) { video -> video.bvid }
  return this + nextVideos.filter { video -> knownBvids.add(video.bvid) }
}

private const val SearchSuggestionDebounceMs = 250L
private const val FirstPage = 1
