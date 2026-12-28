package com.kirin.bilitv.ui.featured

import com.kirin.bilitv.core.logging.BiliLog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.network.VideoRepository
import com.kirin.bilitv.core.storage.FeaturedInterestStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class FeaturedViewModel(
  private val videoRepository: VideoRepository,
  private val interestStore: FeaturedInterestStore?,
) : ViewModel() {
  private val _viewState = MutableStateFlow(FeaturedViewState())
  val viewState: StateFlow<FeaturedViewState> = _viewState.asStateFlow()

  private var firstPageJob: Job? = null
  private var nextPageJob: Job? = null
  private var firstPageRequestId = 0
  private var firstPageRequested = false
  private var lastFirstPageLoadedAtMs = 0L
  private var handledManualRefreshKey = 0
  private var batchIdx = FirstIdx

  fun loadFirstPageIfEmpty() {
    if (firstPageRequested) {
      return
    }
    requestFirstPage()
  }

  /**
   * 进入精选页时调用：首屏为空就拉；已有数据但已经放了太久（默认 5 分钟）就静默换一批。
   * 此前 ViewModel 一旦拉过一次就永久复用同一批 20 条，主人看到的就是「每次点开都是这 20 条」。
   */
  fun refreshIfStale(staleAfterMs: Long) {
    val hasData = _viewState.value.videos.isNotEmpty()
    if (!hasData) {
      if (!firstPageRequested) {
        requestFirstPage()
      }
      return
    }
    if (android.os.SystemClock.elapsedRealtime() - lastFirstPageLoadedAtMs < staleAfterMs) {
      return
    }
    requestFirstPage(silent = true)
  }

  fun refreshForManualKey(manualRefreshKey: Int): Boolean {
    if (manualRefreshKey <= 0 || manualRefreshKey == handledManualRefreshKey) {
      return false
    }
    handledManualRefreshKey = manualRefreshKey
    refreshBatch()
    return true
  }

  /** 「换一批」：推进 fresh_idx 拿下一批 20 条，不再总是重复请求 idx=0 的同一批。 */
  fun refreshBatch() {
    // 从已加载到的下一页开始取新一批，避免和已经铺开的第二页重复。
    batchIdx = maxOf(batchIdx + 1, _viewState.value.nextIdx)
    requestFirstPage()
  }

  fun retry() {
    requestFirstPage()
  }

  /**
   * 播放器侧回传一条观看行为（看了多久 / 有没有看完），用来更新本地口味档案。
   * 一条一写，DataStore 的 edit 是原子的，不会和取流并发读冲突。
   */
  fun onWatchFeedback(
    bvid: String,
    ownerMid: Long,
    title: String,
    watchedMs: Long,
    durationMs: Long,
  ) {
    val store = interestStore ?: return
    viewModelScope.launch {
      runCatching { store.recordWatch(bvid, ownerMid, title, watchedMs, durationMs) }
    }
  }

  /**
   * 本地重排（FIX-FEATURED-PERSONALIZE）：常看的 UP 主与口味词往前提，看过的、同 UP 主连排的往下压。
   * 档案读失败就按服务端原顺序返回，绝不因为口味层把首屏搞空。
   */
  private suspend fun personalize(videos: List<VideoSummary>): List<VideoSummary> {
    if (videos.size <= 1) return videos
    val store = interestStore ?: return videos
    val profile = runCatching { store.profile() }.getOrNull() ?: return videos
    val ranked = runCatching { FeaturedRanker.rank(videos, profile) }.getOrDefault(videos)
    // 诊断：服务端原第一位 vs 重排后第一位，以及口味档案规模，用来确认这套逻辑真的在改顺序。
    if (rankLogCount++ < RankLogLimit) {
      BiliLog.i(
        RankLogTag,
        "featured_rank items=${videos.size} owners=${profile.owners.size} " +
          "keywords=${profile.keywords.size} watched=${profile.watched.size} " +
          "serverFirst=${videos.first().ownerMid}/${videos.first().bvid} " +
          "rankedFirst=${ranked.first().ownerMid}/${ranked.first().bvid}",
      )
    }
    return ranked
  }

  private var rankLogCount = 0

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
        val nextVideos = personalize(videoRepository.getRecommendVideos(idx = idxToLoad))
        val latest = _viewState.value
        val mergedVideos = latest.videos.appendUniqueByBvid(nextVideos)
        latest.copy(
          videos = mergedVideos,
          nextIdx = idxToLoad + 1,
          loadingMore = false,
          endReached = nextVideos.isEmpty() || mergedVideos.size == latest.videos.size,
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

  private fun requestFirstPage(silent: Boolean = false) {
    firstPageRequested = true
    val requestId = ++firstPageRequestId
    firstPageJob?.cancel()
    nextPageJob?.cancel()
    val previous = _viewState.value
    if (!silent) {
      // 换一批时保留旧卡片撑住界面与焦点，避免短暂空白导致焦点掉回侧栏。
      _viewState.value = if (previous.videos.isNotEmpty()) {
        previous.copy(loading = true, loadingMore = false, failedMessage = "")
      } else {
        FeaturedViewState(loading = true)
      }
    }

    firstPageJob = viewModelScope.launch {
      val nextState = try {
        val videos = personalize(videoRepository.getRecommendVideos(idx = batchIdx))
        if (videos.isEmpty()) {
          FeaturedViewState(loading = false, endReached = true)
        } else {
          FeaturedViewState(
            videos = videos,
            // fresh_idx 按批次递增，与推荐页 RecommendViewModel 的 idx 计算口径一致。
            nextIdx = batchIdx + 1,
            loading = false,
            // 服务端推荐偶尔返回 19 条（过滤/去重后少 1 条），不能因此判定到达末尾，否则不会自动续到 40 条。
            endReached = videos.isEmpty(),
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
      // 刷新失败时保留旧列表；只有本来就没有内容时才展示错误页。
      if (nextState.failedMessage.isNotBlank() && previous.videos.isNotEmpty()) {
        _viewState.value = previous.copy(loading = false, loadingMore = false)
        return@launch
      }
      if (silent && nextState.videos.isEmpty()) {
        return@launch
      }
      lastFirstPageLoadedAtMs = android.os.SystemClock.elapsedRealtime()
      _viewState.value = nextState
    }
  }

  companion object {
    fun factory(
      videoRepository: VideoRepository,
      interestStore: FeaturedInterestStore? = null,
    ): ViewModelProvider.Factory {
      return viewModelFactory {
        initializer {
          FeaturedViewModel(
            videoRepository = videoRepository,
            interestStore = interestStore,
          )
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

/** 重排诊断日志：只在每次启动后的前几次取流打，用于确认口味档案真的改了顺序。 */
private const val RankLogTag = "BiliTVNative:Interest"
private const val RankLogLimit = 6
