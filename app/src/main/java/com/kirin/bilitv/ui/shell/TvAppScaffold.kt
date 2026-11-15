package com.kirin.bilitv.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import com.kirin.bilitv.core.storage.UserSession
import com.kirin.bilitv.ui.theme.BiliMotion
import com.kirin.bilitv.ui.theme.BiliSizing

/**
 * 应用外壳布局。
 *
 * 两种承载方式：
 * - 常规：左侧 [AppSidebar] 占位 + 右侧内容区（可带内容内边距）；
 * - 沉浸（[immersiveContent] = true，F4 起精选页使用）：内容铺满整屏，侧栏改为浮层，
 *   由 [sidebarVisible] 控制显隐。这样视频能真正贴到屏幕四边，不再被侧栏和内容内边距挤出一圈留白。
 */
@Composable
internal fun TvAppScaffold(
  selectedDestination: AppDestination,
  accountSelected: Boolean,
  userSession: UserSession,
  autoConfirmOnFocus: Boolean,
  accountFocusRequester: FocusRequester,
  navFocusRequesters: Map<AppDestination, FocusRequester>,
  contentPaddingEnabled: Boolean,
  onAccountSelected: () -> Unit,
  onDestinationSelected: (AppDestination) -> Unit,
  shouldAutoConfirmDestination: (AppDestination) -> Boolean,
  onMoveRight: (AppDestination) -> Boolean,
  immersiveContent: Boolean = false,
  sidebarVisible: Boolean = true,
  content: @Composable () -> Unit,
) {
  if (immersiveContent) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .testTag(AdaptiveAppScaffoldSideNavigationTestTag),
    ) {
      Box(modifier = Modifier.fillMaxSize()) {
        content()
      }
      AnimatedVisibility(
        visible = sidebarVisible,
        enter = fadeIn(animationSpec = tween(durationMillis = BiliMotion.OverlayMs)),
        exit = fadeOut(animationSpec = tween(durationMillis = BiliMotion.OverlayMs)),
        modifier = Modifier.align(Alignment.TopStart),
      ) {
        AppSidebar(
          selectedDestination = selectedDestination,
          accountSelected = accountSelected,
          userSession = userSession,
          autoConfirmOnFocus = autoConfirmOnFocus,
          accountFocusRequester = accountFocusRequester,
          navFocusRequesters = navFocusRequesters,
          onAccountSelected = onAccountSelected,
          onDestinationSelected = onDestinationSelected,
          shouldAutoConfirmDestination = shouldAutoConfirmDestination,
          onMoveRight = onMoveRight,
        )
      }
    }
    return
  }
  Row(
    modifier = Modifier
      .fillMaxSize()
      .testTag(AdaptiveAppScaffoldSideNavigationTestTag),
  ) {
    AppSidebar(
      selectedDestination = selectedDestination,
      accountSelected = accountSelected,
      userSession = userSession,
      autoConfirmOnFocus = autoConfirmOnFocus,
      accountFocusRequester = accountFocusRequester,
      navFocusRequesters = navFocusRequesters,
      onAccountSelected = onAccountSelected,
      onDestinationSelected = onDestinationSelected,
      shouldAutoConfirmDestination = shouldAutoConfirmDestination,
      onMoveRight = onMoveRight,
    )
    Box(
      modifier = if (contentPaddingEnabled) {
        Modifier
          .fillMaxSize()
          .padding(BiliSizing.ContentPadding)
      } else {
        Modifier.fillMaxSize()
      },
    ) {
      content()
    }
  }
}
