package com.kirin.bilitv.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kirin.bilitv.core.live.IllegalLiveStateException
import com.kirin.bilitv.core.live.LiveRepository
import com.kirin.bilitv.core.live.LiveRoomInfo
import com.kirin.bilitv.core.live.LiveRoomSummary
import com.kirin.bilitv.core.live.LiveTier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface LiveListState {
  data object Loading : LiveListState
  data class Success(val rooms: List<LiveRoomSummary>, val tier: LiveTier) : LiveListState
  data class Empty(val tier: LiveTier) : LiveListState
  data class Failed(val message: String, val tier: LiveTier) : LiveListState
}

internal class LiveListViewModel(
  private val liveRepository: LiveRepository,
) : ViewModel() {
  private val _viewState = MutableStateFlow<LiveListState>(LiveListState.Loading)
  val viewState: StateFlow<LiveListState> = _viewState.asStateFlow()

  private var loadedOnce = false
  private var handledManualRefreshKey = 0
  private var firstPageRequestId = 0
  private var firstPageJob: Job? = null

  fun loadFirstPage(forceRefresh: Boolean) {
    if (!forceRefresh && loadedOnce) {
      return
    }

    val requestId = ++firstPageRequestId
    firstPageJob?.cancel()
    _viewState.value = LiveListState.Loading

    firstPageJob = viewModelScope.launch {
      val nextState = try {
        resolveTier()
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        LiveListState.Failed(error.message.orEmpty(), LiveTier.Recommend)
      }
      if (firstPageRequestId != requestId) {
        return@launch
      }
      loadedOnce = true
      _viewState.value = nextState
    }
  }

  fun refreshForManualKey(manualRefreshKey: Int): Boolean {
    if (manualRefreshKey <= 0 || manualRefreshKey == handledManualRefreshKey) {
      return false
    }
    handledManualRefreshKey = manualRefreshKey
    loadFirstPage(forceRefresh = true)
    return true
  }

  fun retry() {
    loadFirstPage(forceRefresh = true)
  }

  /** L2 房间号校验：get_info 判 live_status==1，未开播/不存在抛异常由页面提示。 */
  suspend fun validateRoom(roomId: Long): LiveRoomInfo {
    val info = liveRepository.getRoomInfo(roomId)
    if (info.liveStatus != 1) {
      throw IllegalLiveStateException("room $roomId is not live (live_status=${info.liveStatus})")
    }
    return info
  }

  private suspend fun resolveTier(): LiveListState {
    // L1 关注开播：未登录整条跳过；主端点失败/空再交叉校验 w_live_users；仍空/失败进 L3。
    val loggedIn = liveRepository.fetchNavLogin()
    if (loggedIn) {
      val following = runCatching { liveRepository.loadFollowingLive() }.getOrDefault(emptyList())
      if (following.isNotEmpty()) {
        return LiveListState.Success(following, LiveTier.Following)
      }
    }

    // L3 推荐兜底：主 getMoreRecList（10s 超时 + 1 次重试），失败回退 get_user_recommend。
    val recommend = runCatching { liveRepository.loadRecommendLive() }
    return recommend.fold(
      onSuccess = { rooms ->
        if (rooms.isNotEmpty()) {
          LiveListState.Success(rooms, LiveTier.Recommend)
        } else {
          LiveListState.Empty(LiveTier.Recommend)
        }
      },
      onFailure = { error ->
        if (error is CancellationException) throw error
        LiveListState.Failed(error.message.orEmpty(), LiveTier.Recommend)
      },
    )
  }

  companion object {
    fun factory(liveRepository: LiveRepository): ViewModelProvider.Factory {
      return viewModelFactory {
        initializer {
          LiveListViewModel(liveRepository = liveRepository)
        }
      }
    }
  }
}
