package com.kirin.bilitv.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kirin.bilitv.core.live.IllegalLiveStateException
import com.kirin.bilitv.core.live.LiveArea
import com.kirin.bilitv.core.live.LiveRepository
import com.kirin.bilitv.core.live.LiveRoomInfo
import com.kirin.bilitv.core.live.LiveRoomSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 直播页单块（关注/推荐/分区）的加载态。 */
internal sealed interface LiveRowState {
  data object Loading : LiveRowState
  data object NeedLogin : LiveRowState
  data object Empty : LiveRowState
  data class Ready(val rooms: List<LiveRoomSummary>) : LiveRowState
  data class Failed(val message: String) : LiveRowState
}

internal sealed interface LiveAreasState {
  data object Loading : LiveAreasState
  data object Empty : LiveAreasState
  data class Ready(val areas: List<LiveArea>) : LiveAreasState
  data class Failed(val message: String) : LiveAreasState
}

internal data class LiveHomeState(
  val following: LiveRowState = LiveRowState.Loading,
  val recommend: LiveRowState = LiveRowState.Loading,
  val areas: LiveAreasState = LiveAreasState.Loading,
  val selectedArea: LiveArea? = null,
  val areaRooms: LiveRowState = LiveRowState.Loading,
)

/**
 * 直播页三块（关注主播 / 推荐主播 / 分区）的数据源。
 * 三块并行加载、互不阻塞：关注块失败不影响推荐块，分区块失败也可由「输入房间号」兜底。
 */
internal class LiveHomeViewModel(
  private val liveRepository: LiveRepository,
) : ViewModel() {
  private val _viewState = MutableStateFlow(LiveHomeState())
  val viewState: StateFlow<LiveHomeState> = _viewState.asStateFlow()

  private var loadedOnce = false
  private val jobs = mutableMapOf<String, Job>()

  fun load(forceRefresh: Boolean = false) {
    if (!forceRefresh && loadedOnce) return
    loadedOnce = true
    loadFollowing()
    loadRecommend()
    loadAreas()
  }

  fun refresh() {
    load(forceRefresh = true)
  }

  fun openArea(area: LiveArea) {
    _viewState.value = _viewState.value.copy(
      selectedArea = area,
      areaRooms = LiveRowState.Loading,
    )
    jobs[AreeRoomsJob]?.cancel()
    jobs[AreeRoomsJob] = viewModelScope.launch {
      val next = try {
        val rooms = retryOnce { liveRepository.loadAreaRooms(parentAreaId = area.id) }
        if (rooms.isEmpty()) LiveRowState.Empty else LiveRowState.Ready(rooms)
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        LiveRowState.Failed(error.message.orEmpty())
      }
      _viewState.value = _viewState.value.copy(areaRooms = next)
    }
  }

  fun closeArea() {
    jobs[AreeRoomsJob]?.cancel()
    _viewState.value = _viewState.value.copy(
      selectedArea = null,
      areaRooms = LiveRowState.Loading,
    )
  }

  /** 房间号校验：get_info 判 live_status==1，未开播/不存在抛异常由页面提示。 */
  suspend fun validateRoom(roomId: Long): LiveRoomInfo {
    val info = liveRepository.getRoomInfo(roomId)
    if (info.liveStatus != 1) {
      throw IllegalLiveStateException("room $roomId is not live (live_status=${info.liveStatus})")
    }
    return info
  }

  /** 直播接口偶发 -352/超时：列表块只重试一次，避免单次抖动直接显示「直播加载失败」。 */
  private suspend fun <T> retryOnce(block: suspend () -> T): T {
    var last: Exception? = null
    repeat(2) { attempt ->
      try {
        return block()
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        last = error
        if (attempt == 0) delay(800L)
      }
    }
    throw last ?: IllegalStateException("live load failed")
  }

  private fun loadFollowing() {
    jobs[FollowingJob]?.cancel()
    _viewState.value = _viewState.value.copy(following = LiveRowState.Loading)
    jobs[FollowingJob] = viewModelScope.launch {
      val next = try {
        if (!retryOnce { liveRepository.fetchNavLogin() }) {
          LiveRowState.NeedLogin
        } else {
          val rooms = retryOnce { liveRepository.loadFollowingLive() }
          if (rooms.isEmpty()) LiveRowState.Empty else LiveRowState.Ready(rooms)
        }
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        LiveRowState.Failed(error.message.orEmpty())
      }
      _viewState.value = _viewState.value.copy(following = next)
    }
  }

  private fun loadRecommend() {
    jobs[RecommendJob]?.cancel()
    _viewState.value = _viewState.value.copy(recommend = LiveRowState.Loading)
    jobs[RecommendJob] = viewModelScope.launch {
      val next = try {
        val rooms = retryOnce { liveRepository.loadRecommendLive() }
        if (rooms.isEmpty()) LiveRowState.Empty else LiveRowState.Ready(rooms)
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        LiveRowState.Failed(error.message.orEmpty())
      }
      _viewState.value = _viewState.value.copy(recommend = next)
    }
  }

  private fun loadAreas() {
    jobs[AreasJob]?.cancel()
    _viewState.value = _viewState.value.copy(areas = LiveAreasState.Loading)
    jobs[AreasJob] = viewModelScope.launch {
      val next = try {
        val areas = retryOnce { liveRepository.loadLiveAreas() }
        if (areas.isEmpty()) LiveAreasState.Empty else LiveAreasState.Ready(areas)
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        LiveAreasState.Failed(error.message.orEmpty())
      }
      _viewState.value = _viewState.value.copy(areas = next)
    }
  }

  companion object {
    private const val FollowingJob = "following"
    private const val RecommendJob = "recommend"
    private const val AreasJob = "areas"
    private const val AreeRoomsJob = "area-rooms"

    fun factory(liveRepository: LiveRepository): ViewModelProvider.Factory {
      return viewModelFactory {
        initializer {
          LiveHomeViewModel(liveRepository = liveRepository)
        }
      }
    }
  }
}
