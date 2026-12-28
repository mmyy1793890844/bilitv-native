package com.kirin.bilitv.ui.player

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
import com.kirin.bilitv.R
import com.kirin.bilitv.core.image.buildOwnerAvatarRequest
import com.kirin.bilitv.core.image.buildVideoThumbnailRequest
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.player.AirJumpSegment
import com.kirin.bilitv.core.player.DanmakuSettings
import com.kirin.bilitv.core.player.PlaybackInfo
import com.kirin.bilitv.core.player.PlaybackEpisode
import com.kirin.bilitv.core.player.PlaybackQuality
import com.kirin.bilitv.core.player.PlaybackRequest
import com.kirin.bilitv.core.player.PlaybackVideoMetadata
import com.kirin.bilitv.core.player.PlayerComment
import com.kirin.bilitv.core.player.VideoshotData
import com.kirin.bilitv.core.player.VideoshotFrame
import com.kirin.bilitv.ui.common.ClockOverlay
import com.kirin.bilitv.ui.glass.biliLiquidGlassSurface
import com.kirin.bilitv.ui.i18n.convertChineseText
import com.kirin.bilitv.ui.settings.LocalBiliPerformancePolicy
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliMotion
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.V3Colors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * UIUX-02 / Phase 2：两界面唯一的一套播放控件语义，顺序固定为
 * 左「播放/暂停」→「点赞」→「投币」→「收藏」→「弹幕开关」→「内容入口（选集 / UP主视频）」→ 右「设置」。
 * 三个互动动作全部单击直接执行；长按不再承载任何隐藏功能（旧「长按三连」已移除）。
 * 画质、倍速从控件行移除，仍在设置面板里调；内容入口是选集与 UP 主视频两行，复用原有数据，不新增数据源。
 */
internal enum class PlayerControl {
  PlayPause,
  Like,
  Coin,
  Favorite,
  Danmaku,
  Content,
  Settings,
  /** V3：TV 播放器新增「下一部」主控件，便于手动跳过当前内容。 */
  Next,
  ;

  companion object {
    /** 精选页/旧版保持原五项语义并扩展为点赞/投币/收藏三键。 */
    val LegacyControls = listOf(PlayPause, Like, Coin, Favorite, Danmaku, Content, Settings)
    /** TV 播放器：播放 / 点赞 / 投币 / 收藏 / 弹幕 / 版本·选集 / 播放设置 / 下一部。 */
    val TvControls = listOf(PlayPause, Like, Coin, Favorite, Danmaku, Content, Settings, Next)
  }
}

/** 设置面板一级列表的条目；设置入口只保留前三条播放设置，内容入口单独走 PlayerPanel.Content。 */
internal enum class PlayerMainRow(
  @param:DrawableRes val iconRes: Int,
  @param:StringRes val titleRes: Int,
) {
  Quality(R.drawable.ic_player_hd, R.string.player_settings_quality),
  Danmaku(R.drawable.ic_player_danmaku, R.string.player_settings_danmaku),
  Speed(R.drawable.ic_player_speed, R.string.player_settings_speed),
  Episodes(R.drawable.ic_player_playlist, R.string.player_control_episodes),
  UpVideos(R.drawable.ic_player_up, R.string.player_control_up),
  RelatedVideos(R.drawable.ic_player_related, R.string.player_control_related),
  ;

  companion object {
    val SettingsOnly = listOf(Quality, Danmaku, Speed)
    val Full = listOf(Quality, Danmaku, Speed, Episodes, UpVideos, RelatedVideos)
    /** UIUX-02：内容入口面板只放「选集 + UP主视频」，与设置面板分开。 */
    val Content = listOf(Episodes, UpVideos)
  }
}

internal enum class PlayerPanel {
  None,
  Main,
  /** UIUX-02：内容入口，绘制与 Main 同源，但只显示「选集 / UP主视频」，由调用方传 Content rows。 */
  Content,
  Quality,
  Danmaku,
  Speed,
  Episodes,
  UpVideos,
  RelatedVideos,
  Comments,
}

@Composable
internal fun BoxScope.PlayerTvChrome(
  request: PlaybackRequest,
  info: PlaybackInfo,
  onlineCountText: String,
  currentCodecText: String,
  controlsVisible: Boolean,
  playing: Boolean,
  playbackSpeed: Float,
  onControlActivated: (PlayerControl) -> Unit,
  focusedControl: PlayerControl,
  progressFocused: Boolean,
  danmakuSettings: DanmakuSettings,
  positionState: State<Long>,
  durationState: State<Long>,
  bufferedPercentageState: State<Long>,
  airJumpSegments: List<AirJumpSegment>,
  previewPositionMs: Long?,
  showClock: Boolean,
  clockText: String,
  showMiniProgressBar: Boolean,
  tripleActions: PlayerTripleActions,
  autoPlayLabel: String = "智能连播",
  qualityQuickLabel: String = "最高",
  completionCountdownSeconds: Int = 5,
) {
  // UIUX-01：控件层淡入淡出与精选同一条 OverlayMs 曲线，亮起/收起不再「瞬切」。
  AnimatedVisibility(
    visible = controlsVisible,
    enter = fadeIn(animationSpec = tween(durationMillis = BiliMotion.OverlayMs)),
    exit = fadeOut(animationSpec = tween(durationMillis = BiliMotion.OverlayMs)),
    modifier = Modifier.align(Alignment.TopCenter),
  ) {
    PlayerTopOverlay(
      request = request,
      title = info.title,
      showClock = showClock,
      clockText = clockText,
    )
  }
  AnimatedVisibility(
    visible = controlsVisible,
    enter = fadeIn(animationSpec = tween(durationMillis = BiliMotion.OverlayMs)),
    exit = fadeOut(animationSpec = tween(durationMillis = BiliMotion.OverlayMs)),
    modifier = Modifier.align(Alignment.BottomCenter),
  ) {
    PlayerBottomOverlay(
      request = request,
      info = info,
      playing = playing,
      playbackSpeed = playbackSpeed,
      onControlActivated = onControlActivated,
      focusedControl = focusedControl,
      progressFocused = progressFocused,
      positionState = positionState,
      durationState = durationState,
      bufferedPercentageState = bufferedPercentageState,
      airJumpSegments = airJumpSegments,
      previewPositionMs = previewPositionMs,
      danmakuSettings = danmakuSettings,
      onlineCountText = onlineCountText,
      currentCodecText = currentCodecText,
      tripleActions = tripleActions,
      autoPlayLabel = autoPlayLabel,
      qualityQuickLabel = qualityQuickLabel,
      completionCountdownSeconds = completionCountdownSeconds,
    )
  }
  if (!controlsVisible) {
    PlayerPassiveStatusChrome(
      positionState = positionState,
      durationState = durationState,
      airJumpSegments = airJumpSegments,
      showClock = showClock,
      clockText = clockText,
      showMiniProgressBar = showMiniProgressBar,
    )
  }
  // vc151：三连菜单不再挂在这里。它暂停时会被 PlayerSharedOverlay 的中央「暂停」图标盖住，
  // 必须由 PlayerScreen 在所有浮层之后单独挂载（见 PlayerScreen 的 PlayerTripleOverlay 调用）。
}

@Composable
internal fun BoxScope.PlayerPassiveStatusChrome(
  positionState: State<Long>,
  durationState: State<Long>,
  airJumpSegments: List<AirJumpSegment>,
  showClock: Boolean,
  clockText: String,
  showMiniProgressBar: Boolean,
) {
  if (showClock) {
    ClockOverlay(
      clockText = clockText,
      modifier = Modifier
        .align(Alignment.TopEnd)
        .padding(
          top = BiliSizing.ClockOverlayTopPadding,
          end = BiliSizing.ClockOverlayEndPadding,
        ),
    )
  }
  if (showMiniProgressBar) {
    MiniProgressBar(
      positionState = positionState,
      durationState = durationState,
      airJumpSegments = airJumpSegments,
      modifier = Modifier.align(Alignment.BottomCenter),
    )
  }
}

@Composable
internal fun BoxScope.PlayerSharedOverlay(
  request: PlaybackRequest,
  info: PlaybackInfo,
  metadata: PlaybackVideoMetadata?,
  sidePanelVideos: List<VideoSummary>,
  sidePanelLoading: Boolean,
  comments: List<PlayerComment>,
  commentsLoading: Boolean,
  upVideoOrder: String,
  upFollowed: Boolean,
  upFollowLoading: Boolean,
  playbackPaused: Boolean,
  seekPreviewSpritesEnabled: Boolean,
  videoshotData: VideoshotData?,
  videoshotSprites: Map<String, ImageBitmap>,
  currentCodecText: String,
  showUnfollowConfirm: Boolean,
  unfollowConfirmFocusedConfirm: Boolean,
  activePanel: PlayerPanel,
  focusedPanelIndex: Int,
  playbackSpeed: Float,
  danmakuSettings: DanmakuSettings,
  durationState: State<Long>,
  previewPositionMs: Long?,
  previewDeltaMs: Long? = null,
  onDismissPanel: (() -> Unit)? = null,
  onSettingsRowClick: ((Int) -> Unit)? = null,
  onSettingsRowAdjust: ((Int, Int) -> Unit)? = null,
  onEpisodeClick: ((Int) -> Unit)? = null,
  onVideoClick: ((Int) -> Unit)? = null,
  onUpSortClick: (() -> Unit)? = null,
  onUpFollowClick: (() -> Unit)? = null,
  onUnfollowCancel: (() -> Unit)? = null,
  onUnfollowConfirm: (() -> Unit)? = null,
) {
  if (previewPositionMs != null) {
    SeekPreviewOverlay(
      previewPositionMs = previewPositionMs,
      durationMs = durationState.value,
      deltaMs = previewDeltaMs,
      videoshotData = if (seekPreviewSpritesEnabled) videoshotData else null,
      videoshotSprites = videoshotSprites,
      modifier = Modifier.align(Alignment.Center),
    )
  } else if (playbackPaused) {
    PauseIndicatorOverlay(modifier = Modifier.align(Alignment.Center))
  }

  if (activePanel != PlayerPanel.None) {
    if (onDismissPanel != null) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onDismissPanel,
          ),
      )
    }
    when (activePanel) {
      PlayerPanel.Main,
      PlayerPanel.Quality,
      PlayerPanel.Danmaku,
      PlayerPanel.Speed -> PlayerSettingsPanel(
        activePanel = activePanel,
        focusedIndex = focusedPanelIndex,
        info = info,
        currentCodecText = currentCodecText,
        playbackSpeed = playbackSpeed,
        danmakuSettings = danmakuSettings,
        mainRows = PlayerMainRow.SettingsOnly,
        onRowClick = onSettingsRowClick,
        onRowAdjust = onSettingsRowAdjust,
        modifier = Modifier.align(Alignment.CenterEnd),
      )
      PlayerPanel.Content -> PlayerSettingsPanel(
        activePanel = activePanel,
        focusedIndex = focusedPanelIndex,
        info = info,
        currentCodecText = currentCodecText,
        playbackSpeed = playbackSpeed,
        danmakuSettings = danmakuSettings,
        mainRows = PlayerMainRow.Content,
        onRowClick = onSettingsRowClick,
        onRowAdjust = onSettingsRowAdjust,
        modifier = Modifier.align(Alignment.CenterEnd),
      )
      PlayerPanel.Episodes -> PlayerEpisodesPanel(
        episodes = metadata?.pages.orEmpty(),
        currentCid = request.cid,
        focusedIndex = focusedPanelIndex,
        onEpisodeClick = onEpisodeClick,
        modifier = Modifier.align(Alignment.CenterEnd),
      )
      PlayerPanel.UpVideos -> PlayerVideoListPanel(
        titleRes = R.string.player_panel_up_videos,
        request = request,
        videos = sidePanelVideos,
        loading = sidePanelLoading,
        focusedIndex = focusedPanelIndex,
        showUploaderHeader = true,
        upVideoOrder = upVideoOrder,
        upFollowed = upFollowed,
        upFollowLoading = upFollowLoading,
        onVideoClick = onVideoClick,
        onSortClick = onUpSortClick,
        onFollowClick = onUpFollowClick,
        modifier = Modifier.align(Alignment.CenterEnd),
      )
      PlayerPanel.RelatedVideos -> PlayerVideoListPanel(
        titleRes = R.string.player_panel_related_videos,
        request = request,
        videos = sidePanelVideos,
        loading = sidePanelLoading,
        focusedIndex = focusedPanelIndex,
        showUploaderHeader = false,
        upVideoOrder = upVideoOrder,
        upFollowed = upFollowed,
        upFollowLoading = upFollowLoading,
        onVideoClick = onVideoClick,
        modifier = Modifier.align(Alignment.CenterEnd),
      )
      PlayerPanel.Comments -> PlayerCommentsPanel(
        comments = comments,
        loading = commentsLoading,
        focusedIndex = focusedPanelIndex,
        modifier = Modifier.align(Alignment.CenterEnd),
      )
      PlayerPanel.None -> Unit
    }
  }

  if (showUnfollowConfirm) {
    UnfollowConfirmDialog(
      focusedConfirm = unfollowConfirmFocusedConfirm,
      onCancel = onUnfollowCancel,
      onConfirm = onUnfollowConfirm,
      modifier = Modifier.align(Alignment.Center),
    )
  }
}

@Composable
private fun PauseIndicatorOverlay(modifier: Modifier = Modifier) {
  val shape = CircleShape
  Box(
    modifier = modifier
      .size(BiliSizing.PlayerPauseIndicatorSize)
      .clip(shape)
      .playerLiquidGlassSurface(
        shape = shape,
        focused = true,
        surfaceColor = BiliColors.OverlayStrong,
      ),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      // V3：暂停时中央显示「播放」三角，与底部主按钮语义一致。
      val path = Path().apply {
        moveTo(size.width * 0.40f, size.height * 0.30f)
        lineTo(size.width * 0.70f, size.height * 0.50f)
        lineTo(size.width * 0.40f, size.height * 0.70f)
        close()
      }
      drawPath(path = path, color = BiliColors.TextPrimary)
    }
  }
}

@Composable
private fun PlayerTopOverlay(
  request: PlaybackRequest,
  title: String,
  showClock: Boolean,
  clockText: String,
  modifier: Modifier = Modifier,
) {
  val displayTitle = convertChineseText(title.ifBlank { request.title })
  // V3：标题里带「· 中文配音 / · 原版」这类版本后缀时，顶部显示可切换的版本胶囊。
  val versionLabel = displayTitle.substringAfter("·", "").trim()
    .takeIf { it.isNotEmpty() && it.length <= 10 }
  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(96.dp)
      .background(
        Brush.verticalGradient(
          colorStops = arrayOf(
            0.0f to Color(0xCC07050A),
            0.62f to Color(0x5507050A),
            1.0f to Color(0x0007050A),
          ),
        ),
      ),
  ) {
    Row(
      modifier = Modifier
        .align(Alignment.TopStart)
        .fillMaxWidth()
        .padding(start = 20.dp, top = 16.dp, end = 20.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier = Modifier
          .size(32.dp)
          .clip(CircleShape)
          .background(Color(0xB31A101C))
          .border(1.dp, Color(0x33FFFFFF), CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_player_chevron_left),
          contentDescription = null,
          tint = V3Colors.PinkSoft,
          modifier = Modifier.size(16.dp),
        )
      }
      Text(
        text = displayTitle,
        color = V3Colors.TextPrimary,
        fontSize = 15.sp,
        fontWeight = FontWeight.ExtraBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false),
      )
      if (versionLabel != null) {
        Row(
          modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0x9E140D18))
            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_player_playlist),
            contentDescription = null,
            tint = V3Colors.PinkSoft,
            modifier = Modifier.size(11.dp),
          )
          Text(
            text = "$versionLabel · 切换",
            color = V3Colors.TextPrimary,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
          )
        }
      }
      Spacer(modifier = Modifier.weight(1f))
      if (showClock) {
        Text(
          text = clockText,
          color = Color(0xB3FFFFFF),
          fontSize = 10.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
internal fun PlayerMetaItem(
  @DrawableRes iconRes: Int?,
  text: String,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (iconRes != null) {
      Icon(
        painter = painterResource(iconRes),
        contentDescription = null,
        tint = BiliColors.TextSecondary,
        modifier = Modifier.size(BiliSizing.VideoOverlayIconSize),
      )
      Spacer(modifier = Modifier.width(BiliSpacing.Xs))
    }
    Text(
      text = text,
      color = BiliColors.TextSecondary,
      fontSize = BiliTypography.PlayerMeta,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun PlayerBottomOverlay(
  request: PlaybackRequest,
  info: PlaybackInfo,
  playing: Boolean,
  playbackSpeed: Float,
  onControlActivated: (PlayerControl) -> Unit,
  focusedControl: PlayerControl,
  progressFocused: Boolean,
  positionState: State<Long>,
  durationState: State<Long>,
  bufferedPercentageState: State<Long>,
  airJumpSegments: List<AirJumpSegment>,
  previewPositionMs: Long?,
  danmakuSettings: DanmakuSettings,
  onlineCountText: String,
  currentCodecText: String,
  tripleActions: PlayerTripleActions,
  autoPlayLabel: String,
  qualityQuickLabel: String,
  completionCountdownSeconds: Int,
  modifier: Modifier = Modifier,
) {
  val currentPosition = previewPositionMs ?: positionState.value
  val speedLabel = if (abs(playbackSpeed - playbackSpeed.roundToInt()) < 0.001f) {
    String.format(Locale.US, "%.1fx", playbackSpeed)
  } else {
    "${playbackSpeed}x"
  }
  val statusMeta = listOf(autoPlayLabel, qualityQuickLabel)
    .filter { it.isNotBlank() }
    .joinToString(" · ")
  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(
        // V3：底部改为轻 scrim + 胶囊控件，不再使用大块纯黑遮罩。
        Brush.verticalGradient(
          colorStops = arrayOf(
            0.0f to Color(0x0007050A),
            0.36f to Color(0x6607050A),
            0.72f to Color(0xC407050A),
            1.0f to Color(0xEE07050A),
          ),
        ),
      )
      .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
    verticalArrangement = Arrangement.Bottom,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "${currentPosition.toPlayerTime()} / ${durationState.value.toPlayerTime()}",
        color = Color(0xCCF6F1F5),
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.weight(1f))
      if (statusMeta.isNotBlank()) {
        Text(
          text = statusMeta,
          color = Color(0xA6F6F1F5),
          fontSize = 8.sp,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x14FFFFFF))
            .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(5.dp))
    TvProgressBar(
      positionState = positionState,
      durationState = durationState,
      bufferedPercentageState = bufferedPercentageState,
      airJumpSegments = airJumpSegments,
      isFocused = progressFocused,
      previewPositionMs = previewPositionMs,
      modifier = Modifier.fillMaxWidth(),
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      PlayerControlRow(
        playing = playing,
        liked = tripleActions.liked,
        coinCount = tripleActions.coinCount,
        favorited = tripleActions.favorited,
        danmakuEnabled = danmakuSettings.enabled,
        focusedControl = if (progressFocused) null else focusedControl,
        onActivate = onControlActivated,
        controls = PlayerControl.TvControls,
      )
      Spacer(modifier = Modifier.weight(1f))
      PlayerQuickPill(text = autoPlayLabel)
      Spacer(modifier = Modifier.width(6.dp))
      PlayerQuickPill(text = qualityQuickLabel)
      Spacer(modifier = Modifier.width(6.dp))
      PlayerQuickPill(text = speedLabel)
    }
    Spacer(modifier = Modifier.height(8.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "确认 播放/暂停 · 方向键 移动焦点 · 返回 收起控件",
        color = Color(0x80FFFFFF),
        fontSize = 7.5.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
      )
      Spacer(modifier = Modifier.weight(1f))
      Text(
        text = "片尾提前 ${completionCountdownSeconds} 秒提示，可取消或自动播放",
        color = Color(0x80FFFFFF),
        fontSize = 7.5.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun PlayerQuickPill(
  text: String,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(8.dp)
  Text(
    text = text,
    color = Color(0xD1F6F1F5),
    fontSize = 8.sp,
    fontWeight = FontWeight.Bold,
    maxLines = 1,
    modifier = modifier
      .clip(shape)
      .background(Color(0x8C110B15))
      .border(1.dp, Color(0x29FFFFFF), shape)
      .padding(horizontal = 9.dp, vertical = 6.dp),
  )
}

/**
 * UIUX-01：精选与普通播放共用的控件行绘制件（项数、顺序、焦点态、充能圈完全同源）。
 * 调用方只决定把这一行放在哪里、右侧挂什么状态文本。
 */
@Composable
internal fun PlayerControlRow(
  playing: Boolean,
  liked: Boolean,
  coinCount: Int = 0,
  favorited: Boolean = false,
  danmakuEnabled: Boolean,
  focusedControl: PlayerControl?,
  @Suppress("UNUSED_PARAMETER") chargeProgress: Float = -1f,
  onActivate: (PlayerControl) -> Unit,
  modifier: Modifier = Modifier,
  // 精选页专用：控件行末尾追加一个「换一批」按钮。普通播放页没有这个概念，默认不显示。
  showRefresh: Boolean = false,
  refreshFocused: Boolean = false,
  onRefresh: () -> Unit = {},
  controls: List<PlayerControl> = PlayerControl.LegacyControls,
) {
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(7.dp),
  ) {
    controls.forEach { control ->
      val focused = focusedControl == control
      val primary = control == PlayerControl.PlayPause
      val active = when (control) {
        PlayerControl.Like -> liked
        PlayerControl.Coin -> coinCount > 0
        PlayerControl.Favorite -> favorited
        PlayerControl.Danmaku -> danmakuEnabled
        else -> false
      }
      val disabled = control == PlayerControl.Coin && coinCount >= 2
      val label = when (control) {
        PlayerControl.PlayPause -> if (playing) "暂停" else "播放"
        PlayerControl.Like -> if (liked) "已点赞" else "点赞"
        PlayerControl.Coin -> when {
          coinCount >= 2 -> "今日已投"
          coinCount > 0 -> "已投 $coinCount 币"
          else -> "投币"
        }
        PlayerControl.Favorite -> if (favorited) "已收藏" else "收藏"
        PlayerControl.Danmaku -> stringResource(control.labelRes) + " · " + stringResource(
          if (danmakuEnabled) R.string.player_value_on else R.string.player_value_off,
        )
        PlayerControl.Content -> "版本 · 选集"
        PlayerControl.Settings -> "播放设置"
        PlayerControl.Next -> stringResource(control.labelRes)
      }
      val iconRes = if (control == PlayerControl.PlayPause && playing) {
        R.drawable.ic_player_pause
      } else {
        control.iconRes
      }
      PlayerPillButton(
        iconRes = iconRes,
        label = label,
        primary = primary,
        active = active,
        disabled = disabled,
        focused = focused,
        onClick = { onActivate(control) },
      )
    }
    if (showRefresh) {
      PlayerPillButton(
        iconRes = R.drawable.ic_player_refresh,
        label = stringResource(R.string.player_control_refresh),
        primary = false,
        active = false,
        focused = refreshFocused,
        onClick = onRefresh,
      )
    }
  }
}

/** V3 播放器胶囊按钮：主按钮粉橙渐变，其余深色玻璃描边；满足焦点放大 + 粉色描边。 */
@Composable
private fun PlayerPillButton(
  @DrawableRes iconRes: Int,
  label: String,
  primary: Boolean,
  active: Boolean,
  focused: Boolean,
  disabled: Boolean = false,
  onClick: () -> Unit,
) {
  val iconPulse by animateFloatAsState(
    targetValue = if (active) ActiveIconPulseScale else 1f,
    animationSpec = tween(durationMillis = ActiveIconPulseMs, easing = BiliMotion.FocusEasing),
    label = "player-pill-icon-pulse",
  )
  val shape = RoundedCornerShape(9.dp)
  val scale by animateFloatAsState(
    targetValue = if (focused) 1.05f else 1f,
    animationSpec = tween(durationMillis = BiliMotion.FocusMs, easing = BiliMotion.FocusEasing),
    label = "player-pill-scale",
  )
  val idleBg by animateColorAsState(
    targetValue = when {
      active -> Color(0x3DFB7299)
      focused -> Color(0x73FB7299)
      else -> Color(0x99110B15)
    },
    animationSpec = tween(durationMillis = BiliMotion.FocusMs),
    label = "player-pill-bg",
  )
  val idleBorder by animateColorAsState(
    targetValue = when {
      focused -> V3Colors.Pink
      active -> Color(0x85FB7299)
      else -> Color(0x2EFFFFFF)
    },
    animationSpec = tween(durationMillis = BiliMotion.FocusMs),
    label = "player-pill-border",
  )
  val contentColor = when {
    disabled -> Color(0x99FFFFFF)
    primary -> Color(0xFF2A0B15)
    focused -> Color(0xFFFFFFFF)
    active -> Color(0xFFFFA8C4)
    else -> Color(0xFFF6F1F5)
  }
  Row(
    modifier = Modifier
      .height(32.dp)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (disabled) DisabledPillAlpha else 1f
      }
      .clip(shape)
      .then(
        if (primary) {
          Modifier.background(Brush.linearGradient(listOf(Color(0xFFFF8EB2), Color(0xFFFB7299))), shape)
        } else {
          Modifier.background(idleBg, shape).border(
            width = if (focused) 2.dp else 1.dp,
            color = idleBorder,
            shape = shape,
          )
        },
      )
      .then(
        if (primary && focused) {
          Modifier.border(2.dp, Color(0xE6FFFFFF), shape)
        } else {
          Modifier
        },
      )
      .optionalTouchClick(onClick)
      .padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = label,
      tint = contentColor,
      modifier = Modifier
        .size(14.dp)
        .graphicsLayer {
          scaleX = if (active) iconPulse else 1f
          scaleY = if (active) iconPulse else 1f
        },
    )
    Text(
      text = label,
      color = contentColor,
      fontSize = 9.5.sp,
      fontWeight = if (primary) FontWeight.ExtraBold else FontWeight.Bold,
      maxLines = 1,
    )
  }
}

@Composable
internal fun PlayerIconButton(
  @DrawableRes iconRes: Int,
  contentDescription: String,
  focused: Boolean,
  tint: Color = BiliColors.TextPrimary,
  onClick: (() -> Unit)? = null,
) {
  val shape = RoundedCornerShape(BiliRadius.Card)
  // UIUX-01：焦点底板颜色走 FocusMs 补间，四向移动时不再硬切底色。
  val surfaceColor by animateColorAsState(
    targetValue = if (focused) BiliColors.PlayerControlFocused else BiliColors.PlayerControlIdle,
    animationSpec = tween(durationMillis = BiliMotion.FocusMs, easing = BiliMotion.FocusEasing),
    label = "player-control-surface",
  )
  Box(
    modifier = Modifier
      .size(BiliSizing.PlayerControlIconButtonSize)
      .clip(shape)
      .playerLiquidGlassSurface(
        shape = shape,
        focused = focused,
        surfaceColor = surfaceColor,
      )
      .optionalTouchClick(onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = contentDescription,
      tint = tint,
      modifier = Modifier.size(BiliSizing.PlayerControlIconSize),
    )
  }
}

@Composable
internal fun Modifier.playerLiquidGlassSurface(
  shape: Shape,
  focused: Boolean,
  surfaceColor: Color,
): Modifier {
  val performancePolicy = LocalBiliPerformancePolicy.current
  val liquidGlassEnabled = performancePolicy.cinematicVisualEffectsEnabled && performancePolicy.liquidGlassCardsEnabled
  return biliLiquidGlassSurface(
    enabled = liquidGlassEnabled,
    shape = shape,
    surfaceColor = surfaceColor,
    borderColor = BiliColors.TextPrimary.copy(
      alpha = if (focused) {
        BiliFocus.LiquidGlassFocusedBorderAlpha
      } else {
        BiliFocus.LiquidGlassRestingBorderAlpha
      },
    ),
    borderWidth = BiliFocus.RestingBorderWidth,
  )
}

@Composable
internal fun Modifier.playerFocusedLiquidGlassSurface(
  shape: Shape,
  focused: Boolean,
  surfaceColor: Color = BiliColors.PlayerPanelFocused,
): Modifier {
  return if (focused) {
    clip(shape)
      .playerLiquidGlassSurface(
        shape = shape,
        focused = true,
        surfaceColor = surfaceColor,
      )
  } else {
    background(BiliColors.Transparent)
  }
}

@Composable
private fun PlayerStatusTexts(
  request: PlaybackRequest,
  info: PlaybackInfo,
  danmakuSettings: DanmakuSettings,
  onlineCountText: String,
  currentCodecText: String,
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Lg),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (onlineCountText.isNotBlank()) {
      Text(
        text = stringResource(R.string.player_online_status, onlineCountText),
        color = BiliColors.TextSecondary,
        fontSize = BiliTypography.PlayerStatus,
        maxLines = 1,
      )
    }
    val danmakuText = when {
      !danmakuSettings.enabled -> stringResource(R.string.player_danmaku_off)
      request.danmakuCount > 0 -> stringResource(
        R.string.player_danmaku_count_status,
        request.danmakuCount.formatCompactCountText(),
      )
      else -> stringResource(R.string.player_danmaku_on)
    }
    Text(
      text = danmakuText,
      color = if (danmakuSettings.enabled) BiliColors.TextSecondary else BiliColors.TextTertiary,
      fontSize = BiliTypography.PlayerStatus,
      maxLines = 1,
    )
    Text(
      text = info.selectedQuality.description.withCodecLabel(currentCodecText),
      color = BiliColors.TextSecondary,
      fontSize = BiliTypography.PlayerStatus,
      maxLines = 1,
    )
  }
}

/**
 * UIUX-01：两界面共用的进度行——左当前时间、中间进度条、右总时长。
 * 精选与普通播放共用同一排版后，「进度条下面是什么」在哪个界面都长一样。
 */
@Composable
internal fun PlayerProgressRow(
  positionState: State<Long>,
  durationState: State<Long>,
  bufferedPercentageState: State<Long>,
  airJumpSegments: List<AirJumpSegment>,
  isFocused: Boolean,
  previewPositionMs: Long?,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = (previewPositionMs ?: positionState.value).toPlayerTime(),
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerTime,
      fontWeight = FontWeight.Bold,
    )
    Spacer(modifier = Modifier.width(BiliSpacing.Sm))
    TvProgressBar(
      positionState = positionState,
      durationState = durationState,
      bufferedPercentageState = bufferedPercentageState,
      airJumpSegments = airJumpSegments,
      isFocused = isFocused,
      previewPositionMs = previewPositionMs,
      modifier = Modifier.weight(1f),
    )
    Spacer(modifier = Modifier.width(BiliSpacing.Sm))
    Text(
      text = durationState.value.toPlayerTime(),
      color = BiliColors.TextSecondary,
      fontSize = BiliTypography.PlayerTime,
      fontWeight = FontWeight.Medium,
    )
  }
}

@Composable
internal fun TvProgressBar(
  positionState: State<Long>,
  durationState: State<Long>,
  bufferedPercentageState: State<Long>,
  airJumpSegments: List<AirJumpSegment>,
  isFocused: Boolean,
  previewPositionMs: Long?,
  modifier: Modifier = Modifier,
) {
  Canvas(
    modifier = modifier
      .fillMaxWidth()
      .height(BiliSizing.PlayerProgressTouchHeight),
  ) {
    val positionMs = positionState.value
    val durationMs = durationState.value
    val bufferedPercentage = bufferedPercentageState.value
    val progress = progressFraction(positionMs, durationMs)
    val buffered = (bufferedPercentage / 100f).coerceIn(0f, 1f)
    val preview = previewPositionMs?.let { progressFraction(it, durationMs) }
    val barHeight = if (isFocused) {
      BiliSizing.PlayerProgressFocusedHeight.toPx()
    } else {
      BiliSizing.PlayerProgressHeight.toPx()
    }
    val centerY = size.height / 2f
    val radius = barHeight / 2f
    val knobSize = if (isFocused) {
      BiliSizing.PlayerProgressFocusedKnobSize.toPx()
    } else {
      BiliSizing.PlayerProgressKnobSize.toPx()
    }

    drawRoundBar(1f, centerY, barHeight, radius, BiliColors.ProgressTrack)
    drawRoundBar(buffered, centerY, barHeight, radius, BiliColors.ProgressBuffered)
    drawRoundBar(progress, centerY, barHeight, radius, BiliColors.BiliPink)
    drawAirJumpSegments(airJumpSegments, durationMs, centerY, barHeight, radius)

    if (preview != null) {
      val previewX = preview * size.width
      val previewKnobRadius = knobSize * 0.95f
      val previewKnobCenterX = previewX.coerceIn(previewKnobRadius, size.width - previewKnobRadius)
      drawCircle(
        color = BiliColors.PlayerFocusGlow,
        radius = previewKnobRadius,
        center = Offset(previewKnobCenterX, centerY),
      )
      drawCircle(
        color = BiliColors.TextPrimary,
        radius = knobSize * 0.48f,
        center = Offset(previewKnobCenterX, centerY),
      )
      drawCircle(
        color = BiliColors.BiliPink,
        radius = knobSize * 0.22f,
        center = Offset(previewKnobCenterX, centerY),
      )
    } else {
      val x = progress * size.width
      val knobRadius = if (isFocused) knobSize * 0.62f else knobSize * 0.5f
      val knobCenterX = x.coerceIn(knobRadius, size.width - knobRadius)
      drawCircle(
        color = if (isFocused) BiliColors.PlayerFocusGlow else BiliColors.BiliPink,
        radius = knobRadius,
        center = Offset(knobCenterX, centerY),
      )
      drawCircle(
        color = BiliColors.BiliPink,
        radius = knobSize * 0.38f,
        center = Offset(knobCenterX, centerY),
      )
    }
  }
}

@Composable
internal fun MiniProgressBar(
  positionState: State<Long>,
  durationState: State<Long>,
  airJumpSegments: List<AirJumpSegment>,
  modifier: Modifier = Modifier,
) {
  Canvas(
    modifier = modifier
      .fillMaxWidth()
      .height(BiliSizing.PlayerMiniProgressHeight),
  ) {
    val positionMs = positionState.value
    val durationMs = durationState.value
    val centerY = size.height / 2f
    val barHeight = size.height
    val radius = barHeight / 2f
    drawRoundBar(1f, centerY, barHeight, radius, BiliColors.ProgressTrack)
    drawRoundBar(progressFraction(positionMs, durationMs), centerY, barHeight, radius, BiliColors.BiliPink)
    drawAirJumpSegments(airJumpSegments, durationMs, centerY, barHeight, radius)
  }
}

@Composable
private fun SeekPreviewOverlay(
  previewPositionMs: Long,
  durationMs: Long,
  deltaMs: Long?,
  videoshotData: VideoshotData?,
  videoshotSprites: Map<String, ImageBitmap>,
  modifier: Modifier = Modifier,
) {
  val frame = videoshotData?.frameAt(previewPositionMs, durationMs)
  val spriteBitmap = frame?.let { videoshotSprites[it.imageUrl] }
  if (frame != null && spriteBitmap != null) {
    Column(
      modifier = modifier,
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      VideoshotFramePreview(
        image = spriteBitmap,
        frame = frame,
      )
      Spacer(modifier = Modifier.height(BiliSpacing.Md))
      Text(
        text = "${previewPositionMs.toPlayerTime()} / ${durationMs.toPlayerTime()}",
        color = BiliColors.TextPrimary,
        fontSize = BiliTypography.PlayerStatus,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = Modifier
          .clip(RoundedCornerShape(BiliRadius.Pill))
          .background(BiliColors.OverlayStrong)
          .padding(horizontal = BiliSpacing.Lg, vertical = BiliSpacing.Sm),
      )
      SeekPreviewDeltaText(deltaMs = deltaMs)
    }
    return
  }

  val shape = RoundedCornerShape(BiliRadius.Panel)
  Column(
    modifier = modifier
      .width(BiliSizing.PlayerSeekPreviewWidth)
      .height(BiliSizing.PlayerSeekPreviewHeight)
      .clip(shape)
      .playerLiquidGlassSurface(
        shape = shape,
        focused = true,
        surfaceColor = BiliColors.OverlayStrong,
      )
      .padding(BiliSpacing.Lg),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Text(
      text = stringResource(R.string.player_seek_preview),
      color = BiliColors.TextSecondary,
      fontSize = BiliTypography.PlayerStatus,
      maxLines = 1,
    )
    Text(
      text = "${previewPositionMs.toPlayerTime()} / ${durationMs.toPlayerTime()}",
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerSeekPreview,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
    )
    SeekPreviewDeltaText(deltaMs = deltaMs)
  }
}

@Composable
private fun SeekPreviewDeltaText(deltaMs: Long?) {
  val deltaSeconds = ((deltaMs ?: 0L) / 1000L).toInt()
  if (deltaSeconds == 0) return
  Text(
    text = stringResource(
      if (deltaSeconds > 0) {
        R.string.player_touch_seek_delta_forward
      } else {
        R.string.player_touch_seek_delta_backward
      },
      abs(deltaSeconds),
    ),
    color = if (deltaSeconds > 0) BiliColors.AirJumpGreen else BiliColors.BiliPink,
    fontSize = BiliTypography.PlayerStatus,
    fontWeight = FontWeight.Bold,
    maxLines = 1,
    modifier = Modifier
      .clip(RoundedCornerShape(BiliRadius.Pill))
      .background(BiliColors.OverlayStrong)
      .padding(horizontal = BiliSpacing.Md, vertical = BiliSpacing.Xs),
  )
}

@Composable
private fun VideoshotFramePreview(
  image: ImageBitmap,
  frame: VideoshotFrame,
) {
  val rawDisplayWidth = frame.width * SeekPreviewSpriteScale
  val rawDisplayHeight = frame.height * SeekPreviewSpriteScale
  val fitRatio = min(
    1f,
    min(
      SeekPreviewSpriteMaxWidth / rawDisplayWidth,
      SeekPreviewSpriteMaxHeight / rawDisplayHeight,
    ),
  )
  val renderScale = SeekPreviewSpriteScale * fitRatio
  val displayWidth = (frame.width * renderScale).dp
  val displayHeight = (frame.height * renderScale).dp

  Box(
    modifier = Modifier
      .width(displayWidth)
      .height(displayHeight)
      .clip(RoundedCornerShape(BiliRadius.Card))
      .background(BiliColors.SurfaceElevated),
    contentAlignment = Alignment.Center,
  ) {
    VideoshotCroppedCanvas(
      image = image,
      frame = frame,
      modifier = Modifier.fillMaxSize(),
    )
  }
}

@Composable
private fun VideoshotCroppedCanvas(
  image: ImageBitmap,
  frame: VideoshotFrame,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val metadataSpriteWidth = frame.spriteWidth.coerceAtLeast(frame.width).coerceAtLeast(1)
    val metadataSpriteHeight = frame.spriteHeight.coerceAtLeast(frame.height).coerceAtLeast(1)
    val sourceScaleX = image.width.toFloat() / metadataSpriteWidth.toFloat()
    val sourceScaleY = image.height.toFloat() / metadataSpriteHeight.toFloat()
    val srcX = (frame.x * sourceScaleX).roundToInt().coerceIn(0, (image.width - 1).coerceAtLeast(0))
    val srcY = (frame.y * sourceScaleY).roundToInt().coerceIn(0, (image.height - 1).coerceAtLeast(0))
    val srcRight = ((frame.x + frame.width) * sourceScaleX).roundToInt().coerceIn(srcX + 1, image.width)
    val srcBottom = ((frame.y + frame.height) * sourceScaleY).roundToInt().coerceIn(srcY + 1, image.height)
    drawImage(
      image = image,
      srcOffset = IntOffset(srcX, srcY),
      srcSize = IntSize(srcRight - srcX, srcBottom - srcY),
      dstOffset = IntOffset.Zero,
      dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
    )
  }
}
