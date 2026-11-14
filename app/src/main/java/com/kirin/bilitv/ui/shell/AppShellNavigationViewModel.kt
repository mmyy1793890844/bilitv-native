package com.kirin.bilitv.ui.shell

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class AppShellNavigationState(
  val selectedDestination: AppDestination = AppDestination.Recommend,
  val accountSelected: Boolean = false,
)

internal data class PlaybackFocusOrigin(
  val destination: AppDestination,
  val index: Int,
  val key: String,
)

internal class AppShellNavigationViewModel : ViewModel() {
  private val _state = MutableStateFlow(AppShellNavigationState())
  val state: StateFlow<AppShellNavigationState> = _state.asStateFlow()
  private var playbackFocusOrigin: PlaybackFocusOrigin? = null

  fun selectDestination(destination: AppDestination) {
    val current = _state.value
    _state.value = current.copy(
      selectedDestination = destination,
      accountSelected = false,
    )
  }

  fun selectAccount() {
    _state.value = _state.value.copy(accountSelected = true)
  }

  fun rememberPlaybackFocusOrigin(origin: PlaybackFocusOrigin) {
    playbackFocusOrigin = origin
  }

  fun consumePlaybackFocusOrigin(): PlaybackFocusOrigin? {
    return playbackFocusOrigin.also {
      playbackFocusOrigin = null
    }
  }
}

// 是否"焦点落到侧栏项即自动确认"只取决于用户设置项（T-20261114-18 根因1）：
// 旧实现还看过"该项是否访问过"，导致首轮向下每项自动跳、回头向上必须按确认键，上下方向行为不对称。
internal fun shouldAutoConfirmDestinationOnFocus(
  autoConfirmOnFocus: Boolean,
  startupFocusPending: Boolean,
): Boolean {
  return !startupFocusPending && autoConfirmOnFocus
}
