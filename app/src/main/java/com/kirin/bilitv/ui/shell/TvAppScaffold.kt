package com.kirin.bilitv.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kirin.bilitv.core.storage.UserSession
import com.kirin.bilitv.ui.home.V3ClockLabel
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliMotion
import com.kirin.bilitv.ui.theme.V3Colors

/**
 * UI v3 外壳内容区内边距：侧栏右侧留 14dp、顶部留 18dp 作为统一呼吸区，
 * 右侧 20dp、底部 8dp。所有普通页面共用同一套安全边距，搜索页也不再贴边。
 */
internal val V3ContentPadding = PaddingValues(start = 14.dp, top = 18.dp, end = 20.dp, bottom = 8.dp)

/** 全局固定时钟槽高度：所有页面顶部标题/标签/空占位都按这个高度对齐。 */
internal val V3HeaderBandHeight = 34.dp

@Composable
private fun V3ScaffoldBackground(content: @Composable () -> Unit) {
  val lowSpec = LocalBiliPerformancePolicy.current.lowSpecMode
  val backgroundModifier = if (lowSpec) {
    Modifier.background(Color(0xFF0B0810))
  } else {
    Modifier.background(Brush.verticalGradient(listOf(V3Colors.BgTop, V3Colors.BgBottom)))
  }
  Box(modifier = Modifier.fillMaxSize()) {
    // 1.3.21：背景独立成一个图层，不随内容焦点变化反复重录；
    // 流畅档去掉两层全屏渐变（vertical + radial），用纯色背景，减少每帧 2 次全屏着色填充。
    Box(
      modifier = Modifier
        .fillMaxSize()
        .graphicsLayer()
        .then(backgroundModifier),
    ) {
      if (!lowSpec) {
        // 左上粉紫氛围光 + 右上粉光，对齐原型的暗场氛围
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.radialGradient(
                colors = listOf(Color(0x26FB7299), Color(0x00000000)),
                radius = 620f,
              ),
            ),
        )
      }
    }
    content()
  }
}

/**
 * 应用外壳布局。
 *
 * 常规：左侧 V3 玻璃侧栏 + 右侧内容区；
 * 沉浸（精选页）：内容铺满整屏，侧栏改为浮层，由 [sidebarVisible] 控制显隐。
 */
@Composable
internal fun TvAppScaffold(
  selectedDestination: AppDestination,
  accountSelected: Boolean,
  userSession: UserSession,
  accountFocusRequester: FocusRequester,
  navFocusRequesters: Map<AppDestination, FocusRequester>,
  contentPaddingEnabled: Boolean,
  onAccountSelected: () -> Unit,
  onDestinationSelected: (AppDestination) -> Unit,
  onMoveRight: (AppDestination) -> Boolean,
  immersiveContent: Boolean = false,
  sidebarVisible: Boolean = true,
  onSidebarKeyEvent: () -> Unit = {},
  content: @Composable () -> Unit,
) {
  if (immersiveContent) {
    V3ScaffoldBackground {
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
          Box(
            modifier = Modifier.onPreviewKeyEvent { event ->
              if (event.type == KeyEventType.KeyDown) {
                onSidebarKeyEvent()
              }
              false
            },
          ) {
            AppSidebar(
              selectedDestination = selectedDestination,
              accountSelected = accountSelected,
              userSession = userSession,
              accountFocusRequester = accountFocusRequester,
              navFocusRequesters = navFocusRequesters,
              onAccountSelected = onAccountSelected,
              onDestinationSelected = onDestinationSelected,
              onMoveRight = onMoveRight,
            )
          }
        }
      }
    }
    return
  }
  V3ScaffoldBackground {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .testTag(AdaptiveAppScaffoldSideNavigationTestTag),
    ) {
      AppSidebar(
        selectedDestination = selectedDestination,
        accountSelected = accountSelected,
        userSession = userSession,
        accountFocusRequester = accountFocusRequester,
        navFocusRequesters = navFocusRequesters,
        onAccountSelected = onAccountSelected,
        onDestinationSelected = onDestinationSelected,
        onMoveRight = onMoveRight,
      )
      Box(
        modifier = if (contentPaddingEnabled) {
          Modifier
            .fillMaxSize()
            .padding(V3ContentPadding)
        } else {
          Modifier.fillMaxSize()
        },
      ) {
        content()
        // 右上角时间由外壳统一绘制：固定右侧 20dp、固定 34dp 顶栏槽居中，不随各页标题长度/页边距变化。
        if (!accountSelected) {
          Box(
            modifier = Modifier
              .align(Alignment.TopEnd)
              .height(V3HeaderBandHeight)
              .then(
                if (contentPaddingEnabled) {
                  Modifier
                } else {
                  Modifier.padding(top = 18.dp, end = 20.dp)
                },
              ),
            contentAlignment = Alignment.CenterEnd,
          ) {
            V3ClockLabel()
          }
        }
      }
    }
  }
}