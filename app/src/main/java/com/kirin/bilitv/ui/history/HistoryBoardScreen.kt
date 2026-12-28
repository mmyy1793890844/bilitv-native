package com.kirin.bilitv.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.ui.feed.FavoritesFeedViewModel
import com.kirin.bilitv.ui.feed.HistoryFeedViewModel
import com.kirin.bilitv.ui.feed.UserFeedFocusState
import com.kirin.bilitv.ui.feed.UserFeedState
import com.kirin.bilitv.ui.home.V3BadgePill
import com.kirin.bilitv.ui.home.V3Cover
import com.kirin.bilitv.ui.home.V3FocusSurface
import com.kirin.bilitv.ui.home.V3PillButton
import com.kirin.bilitv.ui.home.v3FormatDuration
import com.kirin.bilitv.ui.theme.V3Colors

internal enum class HistoryBoardTab(val label: String) {
  History("全部历史"),
  Favorites("收藏"),
}

/**
 * UI v3 片单页：全部历史 / 收藏两页签，4 列 16:9 横卡。
 * 去掉与「全部历史」重复的「继续观看」页签；卡片上仍会显示观看进度。
 */
@Composable
internal fun HistoryBoardScreen(
  historyViewModel: HistoryFeedViewModel,
  favoritesViewModel: FavoritesFeedViewModel,
  isLoggedIn: Boolean,
  historyFocusState: UserFeedFocusState,
  contentFocusRequester: FocusRequester,
  manualRefreshKey: Int,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
) {
  val historyViewState by historyViewModel.viewState.collectAsStateWithLifecycle()
  val favoritesViewState by favoritesViewModel.viewState.collectAsStateWithLifecycle()
  var selectedTabName by rememberSaveable { mutableStateOf(HistoryBoardTab.History.name) }
  val activeTab = HistoryBoardTab.entries.firstOrNull { it.name == selectedTabName } ?: HistoryBoardTab.History
  val tabRequesters = remember { HistoryBoardTab.entries.associateWith { FocusRequester() } }
  val favoritesFocusState = remember { UserFeedFocusState() }
  val loadMoreFocusRequester = remember { FocusRequester() }
  val focusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
  fun requesterFor(key: String): FocusRequester = focusRequesters.getOrPut(key) { FocusRequester() }
  var handledRestoreKey by remember { mutableIntStateOf(0) }
  var placeholderHadFocus by remember { mutableStateOf(false) }
  var awaitingLoadMoreFocus by remember { mutableStateOf(false) }
  var loadMoreBaseSize by remember { mutableIntStateOf(0) }
  var loadMoreBaseTab by remember { mutableStateOf(HistoryBoardTab.History.name) }

  val historyVideos = (historyViewState.state as? UserFeedState.Success)?.videos.orEmpty()
  val favoritesVideos = (favoritesViewState.state as? UserFeedState.Success)?.videos.orEmpty()

  LaunchedEffect(historyViewModel) {
    historyViewModel.loadFirstPage(forceRefresh = false)
  }
  LaunchedEffect(activeTab) {
    if (activeTab == HistoryBoardTab.Favorites && isLoggedIn) {
      favoritesViewModel.loadFirstPage(forceRefresh = false)
    }
  }
  LaunchedEffect(manualRefreshKey) {
    if (historyViewModel.refreshForManualKey(manualRefreshKey)) {
      historyFocusState.clear()
    }
    if (activeTab == HistoryBoardTab.Favorites && isLoggedIn) {
      favoritesViewModel.refreshForManualKey(manualRefreshKey)
    }
  }

  val activeState: UserFeedState = when (activeTab) {
    HistoryBoardTab.History -> historyViewState.state
    HistoryBoardTab.Favorites -> if (!isLoggedIn) UserFeedState.Empty else favoritesViewState.state
  }
  val activeFocusState = if (activeTab == HistoryBoardTab.Favorites) favoritesFocusState else historyFocusState
  val activeSuccess = activeState as? UserFeedState.Success
  val activeVideos = activeSuccess?.videos.orEmpty()
  val activeLoadingMore = activeSuccess?.loadingMore ?: false
  val activeEndReached = activeSuccess?.endReached ?: true

  // 1.3.33：加载更多后卡片插入，底部按钮被推到屏幕外导致焦点"消失"；加载完成后把焦点
  // 交到第一张新卡片（没有新增则回到加载/已显示全部按钮），让焦点始终可见可操作。
  LaunchedEffect(activeTab, activeVideos.size, activeLoadingMore, activeEndReached) {
    if (!awaitingLoadMoreFocus || activeTab.name != loadMoreBaseTab || activeLoadingMore) {
      return@LaunchedEffect
    }
    awaitingLoadMoreFocus = false
    withFrameNanos { }
    withFrameNanos { }
    val firstNew = activeVideos.getOrNull(loadMoreBaseSize)
    val target = firstNew
      ?.let { video -> focusRequesters[libraryFocusKey(video)] }
      ?: loadMoreFocusRequester
    runCatching { target.requestFocus() }
  }

  LaunchedEffect(restoreFocusRequestKey, activeTab, activeVideos.size) {
    if (restoreFocusRequestKey > handledRestoreKey && activeVideos.isNotEmpty()) {
      withFrameNanos { }
      val target = focusRequesters[activeFocusState.focusedVideoKey] ?: contentFocusRequester
      if (runCatching { target.requestFocus() }.isSuccess) {
        handledRestoreKey = restoreFocusRequestKey
        onRestoreFocusHandled(restoreFocusRequestKey)
      }
    }
  }
  // 进入片单时列表还在加载：焦点先落在占位面板上，数据到达后自动转交给第一张卡片。
  LaunchedEffect(activeTab, activeState) {
    if (activeState is UserFeedState.Success && placeholderHadFocus) {
      placeholderHadFocus = false
      withFrameNanos { }
      runCatching { contentFocusRequester.requestFocus() }
    }
  }

  fun requestTab(tab: HistoryBoardTab): Boolean =
    runCatching { tabRequesters.getValue(tab).requestFocus() }.isSuccess
  fun requestFirstCard(): Boolean =
    runCatching { contentFocusRequester.requestFocus() }.isSuccess

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState()),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(34.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "片单",
        color = Color(0xFFFF9FBE),
        fontSize = 12.sp,
        fontWeight = FontWeight.ExtraBold,
      )
      Text(
        text = "· 只放你真正看过、想看和收好的",
        color = V3Colors.TextTertiary,
        fontSize = 8.5.sp,
        modifier = Modifier.padding(start = 5.dp),
      )
    }
    Spacer(Modifier.height(4.dp))

    Row(verticalAlignment = Alignment.CenterVertically) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        HistoryBoardTab.entries.forEachIndexed { tabIndex, tab ->
          val count = when (tab) {
            HistoryBoardTab.History -> historyVideos.size
            HistoryBoardTab.Favorites -> favoritesVideos.size
          }
          val selected = activeTab == tab
          V3FocusSurface(
            modifier = Modifier
              .height(29.dp)
              .focusRequester(tabRequesters.getValue(tab))
              .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                  when (event.key) {
                    // 页签行是页面最顶部可聚焦区，UP 固定停在原地，禁止跳到侧栏。
                    Key.DirectionUp -> true
                    Key.DirectionDown -> requestFirstCard()
                    Key.DirectionLeft -> if (tabIndex == 0) onMoveLeftToNav() else requestTab(HistoryBoardTab.entries[tabIndex - 1])
                    Key.DirectionRight -> if (tabIndex >= HistoryBoardTab.entries.lastIndex) true else requestTab(HistoryBoardTab.entries[tabIndex + 1])
                    else -> false
                  }
                } else {
                  false
                }
              },
            shape = RoundedCornerShape(9.dp),
            restingBg = if (selected) Color(0x2EFB7299) else Color(0x0AFFFFFF),
            focusedBg = Color(0x38FB7299),
            restingBorderColor = if (selected) Color(0xB8FB7299) else Color(0x22FFFFFF),
            focusedBorderColor = V3Colors.Pink,
            restingBorderWidth = 1f,
            focusedBorderWidth = 2f,
            focusedScale = 1.04f,
            onClick = { selectedTabName = tab.name },
          ) {
            Row(
              modifier = Modifier
                .height(29.dp)
                .padding(horizontal = 11.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Text(
                text = tab.label,
                color = if (selected) Color(0xFFFFB0CA) else V3Colors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
              )
              if (count > 0) {
                Box(
                  modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (selected) Color(0x40FB7299) else Color(0x14FFFFFF))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                  Text(
                    text = count.toString(),
                    color = if (selected) Color(0xFFFFC0D5) else V3Colors.TextTertiary,
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Bold,
                  )
                }
              }
            }
          }
        }
      }
      if (activeTab == HistoryBoardTab.History && historyVideos.isNotEmpty()) {
        Text(
          text = "卡片上会显示上次看到的位置",
          color = V3Colors.TextTertiary,
          fontSize = 8.sp,
        )
      }
    }
    Spacer(Modifier.height(10.dp))

    when {
      activeTab == HistoryBoardTab.Favorites && !isLoggedIn -> {
        V3LibraryPlaceholderFocus(
          modifier = Modifier
            .focusRequester(contentFocusRequester)
            .onFocusChanged { if (it.isFocused) placeholderHadFocus = true },
          onLeft = onMoveLeftToNav,
        ) {
          V3LibraryEmpty(
            title = "登录后同步你的收藏",
            description = "在电视端扫码登录同一个 B 站账号，默认收藏夹就会出现在这里，换电视也不丢。",
          )
        }
      }
      activeState is UserFeedState.Loading -> {
        V3LibraryPlaceholderFocus(
          modifier = Modifier
            .focusRequester(contentFocusRequester)
            .onFocusChanged { if (it.isFocused) placeholderHadFocus = true },
          onLeft = onMoveLeftToNav,
        ) {
          V3LibraryStatus("正在加载片单…")
        }
      }
      activeState is UserFeedState.Failed -> {
        V3LibraryPlaceholderFocus(
          modifier = Modifier
            .focusRequester(contentFocusRequester)
            .onFocusChanged { if (it.isFocused) placeholderHadFocus = true },
          onLeft = onMoveLeftToNav,
        ) {
          V3LibraryStatus(
            message = activeState.message.ifBlank { "加载失败，请稍后重试" },
            actionText = "重试",
            onAction = {
              if (activeTab == HistoryBoardTab.Favorites) favoritesViewModel.retry() else historyViewModel.retry()
            },
          )
        }
      }
      activeState is UserFeedState.Empty -> {
        V3LibraryPlaceholderFocus(
          modifier = Modifier
            .focusRequester(contentFocusRequester)
            .onFocusChanged { if (it.isFocused) placeholderHadFocus = true },
          onLeft = onMoveLeftToNav,
        ) {
          when (activeTab) {
            HistoryBoardTab.History -> V3LibraryEmpty(
              title = if (isLoggedIn) "还没有播放历史" else "登录后同步观看历史",
              description = if (isLoggedIn) {
                "在电视上播放过的动画、电影和 UP 主视频会自动排在这里。"
              } else {
                "扫码登录后，其他设备看过的内容会同步到电视，随时接着看。"
              },
            )
            HistoryBoardTab.Favorites -> V3LibraryEmpty(
              title = "收藏夹还是空的",
              description = "在手机或电视上收藏的视频会出现在这里。",
            )
          }
        }
      }
      activeState is UserFeedState.Success -> {
        val videos = activeState.videos
        val rows = videos.chunked(4)
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
          rows.forEachIndexed { rowIndex, rowItems ->
            val isLastRow = rowIndex == rows.lastIndex
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              rowItems.forEachIndexed { col, video ->
                val key = libraryFocusKey(video)
                val isFirst = rowIndex == 0 && col == 0
                val progressFraction = if (video.duration > 0 && video.progress > 0) {
                  (video.progress.toFloat() / video.duration.toFloat()).coerceIn(0f, 1f)
                } else {
                  0f
                }
                V3LibraryCard(
                  video = video,
                  tab = activeTab,
                  progressFraction = progressFraction,
                  modifier = Modifier
                    .weight(1f)
                    .focusRequester(if (isFirst) contentFocusRequester else requesterFor(key))
                    .onFocusChanged {
                      if (it.isFocused) {
                        activeFocusState.focusedVideoKey = key
                        activeFocusState.focusedVideoIndex = rowIndex * 4 + col
                      }
                    },
                  onLeftEdge = if (col == 0) onMoveLeftToNav else null,
                  onMoveUp = if (rowIndex == 0) {
                    { requestTab(activeTab) }
                  } else {
                    null
                  },
                  onMoveDown = if (isLastRow) {
                    {
                      if (!activeState.endReached) {
                        runCatching { loadMoreFocusRequester.requestFocus() }.isSuccess
                      } else {
                        true
                      }
                    }
                  } else {
                    null
                  },
                  onClick = { onVideoSelected(video) },
                )
              }
              repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
          }
          if (!activeState.endReached) {
            V3PillButton(
              text = if (activeState.loadingMore) "正在加载更多…" else "加载更多",
              onClick = {
                if (!activeState.loadingMore) {
                  awaitingLoadMoreFocus = true
                  loadMoreBaseSize = activeVideos.size
                  loadMoreBaseTab = activeTab.name
                  if (activeTab == HistoryBoardTab.Favorites) favoritesViewModel.loadNextPage() else historyViewModel.loadNextPage()
                }
              },
              modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .focusRequester(loadMoreFocusRequester)
                .onPreviewKeyEvent { event ->
                  if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) true else false
                },
              small = true,
            )
          } else {
            V3PillButton(
              text = if (videos.isEmpty()) "" else "已显示全部 ${videos.size} 条",
              onClick = {},
              modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .focusRequester(loadMoreFocusRequester)
                .onPreviewKeyEvent { event ->
                  if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) true else false
                },
              small = true,
            )
          }
          if (activeState.loadMoreError.isNotBlank()) {
            Text(
              text = activeState.loadMoreError,
              color = Color(0xFFFF9DAD),
              fontSize = 8.sp,
              modifier = Modifier.align(Alignment.CenterHorizontally),
            )
          }
        }
      }
    }
    Spacer(Modifier.height(10.dp))
  }
}

private fun libraryFocusKey(video: VideoSummary): String {
  return "lib-${video.bvid.ifBlank { video.cid.toString() + video.title }}"
}

@Composable
private fun V3LibraryCard(
  video: VideoSummary,
  tab: HistoryBoardTab,
  progressFraction: Float,
  modifier: Modifier = Modifier,
  onLeftEdge: (() -> Boolean)?,
  onMoveUp: (() -> Boolean)?,
  onMoveDown: (() -> Boolean)? = null,
  onClick: () -> Unit,
) {
  V3FocusSurface(
    modifier = modifier
      .then(
        if (onLeftEdge != null || onMoveUp != null || onMoveDown != null) {
          Modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) {
              when (event.key) {
                Key.DirectionLeft -> onLeftEdge?.invoke() ?: false
                Key.DirectionUp -> onMoveUp?.invoke() ?: false
                Key.DirectionDown -> onMoveDown?.invoke() ?: false
                else -> false
              }
            } else {
              false
            }
          }
        } else {
          Modifier
        },
      ),
    shape = RoundedCornerShape(11.dp),
    restingBg = Color.Transparent,
    focusedBg = Color(0x14FB7299),
    restingBorderColor = Color.Transparent,
    focusedBorderColor = V3Colors.Pink,
    focusedScale = 1.03f,
    onClick = onClick,
  ) {
    Column(modifier = Modifier.padding(3.dp)) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(16f / 9f)
          .clip(RoundedCornerShape(10.dp)),
      ) {
        V3Cover(
          url = video.pic,
          modifier = Modifier.fillMaxSize(),
          widthPx = 480,
          heightPx = 270,
        )
        Box(
          modifier = Modifier
            .fillMaxSize()
            .background(
              Brush.verticalGradient(
                0f to Color(0x22000000),
                0.55f to Color(0x00000000),
                1f to Color(0xB8000000),
              ),
            ),
        )
        V3BadgePill(
          text = videoLibraryBadge(video),
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(5.dp),
        )
        if (video.duration > 0) {
          V3BadgePill(
            text = v3FormatDuration(video.duration),
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(5.dp),
            background = Color(0xCC000000),
          )
        }
        if (progressFraction > 0f) {
          Box(
            modifier = Modifier
              .align(Alignment.BottomStart)
              .fillMaxWidth()
              .height(3.dp)
              .background(Color(0x59FFFFFF)),
          ) {
            Box(
              modifier = Modifier
                .fillMaxWidth(progressFraction)
                .height(3.dp)
                .background(V3Colors.Pink),
            )
          }
        }
      }
      Spacer(Modifier.height(4.dp))
      Text(
        text = video.title,
        color = V3Colors.TextPrimary,
        fontSize = 9.5.sp,
        lineHeight = 12.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 2.dp),
      )
      Spacer(Modifier.height(2.dp))
      Text(
        text = videoLibraryMeta(video, tab, progressFraction),
        color = V3Colors.TextTertiary,
        fontSize = 7.5.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 2.dp),
      )
    }
  }
}

@Composable
private fun V3LibraryPlaceholderFocus(
  modifier: Modifier = Modifier,
  onLeft: () -> Boolean,
  content: @Composable () -> Unit,
) {
  V3FocusSurface(
    modifier = modifier
      .fillMaxWidth()
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
          onLeft()
        } else {
          false
        }
      },
    shape = RoundedCornerShape(14.dp),
    restingBg = Color.Transparent,
    focusedBg = Color(0x0DFB7299),
    restingBorderColor = Color.Transparent,
    focusedBorderColor = Color(0x99FB7299),
    focusedScale = 1f,
    onClick = {},
  ) {
    Box(modifier = Modifier.padding(2.dp)) {
      content()
    }
  }
}

@Composable
private fun V3LibraryEmpty(title: String, description: String) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(Color(0x08FFFFFF))
      .border(1.dp, Color(0x2BFFFFFF), RoundedCornerShape(14.dp))
      .padding(horizontal = 16.dp, vertical = 18.dp),
    verticalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Text(
      text = title,
      color = V3Colors.TextPrimary,
      fontSize = 12.sp,
      fontWeight = FontWeight.ExtraBold,
    )
    Text(
      text = description,
      color = V3Colors.TextTertiary,
      fontSize = 9.sp,
      lineHeight = 13.sp,
    )
  }
}

@Composable
private fun V3LibraryStatus(
  message: String,
  actionText: String? = null,
  onAction: (() -> Unit)? = null,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(14.dp))
      .background(Color(0x08FFFFFF))
      .padding(horizontal = 16.dp, vertical = 18.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = message,
      color = V3Colors.TextTertiary,
      fontSize = 9.5.sp,
    )
    if (actionText != null && onAction != null) {
      V3PillButton(text = actionText, onClick = onAction, primary = true, small = true)
    }
  }
}

private fun videoLibraryBadge(video: VideoSummary): String {
  val badge = video.badge.trim()
  if (badge.isNotEmpty()) {
    return when {
      badge.contains("番剧") || badge.contains("动画") || badge.contains("国创") -> "番剧"
      badge.contains("电影") || badge.contains("影视") || badge.contains("剧") -> "影视"
      else -> badge.take(6)
    }
  }
  return if (video.pgcSeasonId > 0L) "影视" else "UP主视频"
}

private fun videoLibraryMeta(video: VideoSummary, tab: HistoryBoardTab, fraction: Float): String {
  if (video.progress > 0 && video.duration > 0) {
    val percent = (fraction * 100).toInt().coerceIn(1, 100)
    if (video.progress < video.duration - 3) {
      val remain = (video.duration - video.progress).coerceAtLeast(0)
      return "看到 ${v3FormatDuration(video.progress)} · 还剩 ${v3FormatDuration(remain)} · $percent%"
    }
  }
  return when {
    tab == HistoryBoardTab.History && video.progress > 0 -> "看到 ${v3FormatDuration(video.progress)}"
    video.ownerName.isNotBlank() -> "UP ${video.ownerName} · ${v3FormatDuration(video.duration)}"
    else -> "时长 ${v3FormatDuration(video.duration)}"
  }
}