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

@Composable
internal fun PlayerEpisodesPanel(
  episodes: List<PlaybackEpisode>,
  currentCid: Long,
  focusedIndex: Int,
  onEpisodeClick: ((Int) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  val performancePolicy = LocalBiliPerformancePolicy.current
  val shape = RoundedCornerShape(topStart = BiliRadius.Panel, bottomStart = BiliRadius.Panel)
  LaunchedEffect(focusedIndex, episodes.size) {
    if (episodes.isNotEmpty()) {
      val target = focusedIndex.coerceIn(0, episodes.lastIndex)
      if (performancePolicy.smoothScrollingEnabled) {
        listState.animateScrollToItem(target)
      } else {
        listState.scrollToItem(target)
      }
    }
  }

  Column(
    modifier = modifier
      .width(BiliSizing.PlayerSettingsPanelWidth)
      .fillMaxHeight()
      .clip(shape)
      .playerLiquidGlassSurface(
        shape = shape,
        focused = false,
        surfaceColor = BiliColors.PlayerPanel,
      ),
  ) {
    PlayerPanelTitleRow(titleRes = R.string.player_panel_episodes)
    PlayerPanelDivider()
    if (episodes.isEmpty()) {
      PlayerPanelLoadingOrEmpty(loading = false)
    } else {
      LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
      ) {
        itemsIndexed(episodes) { index, episode ->
          EpisodeRow(
            title = convertChineseText(episode.panelTitle(index)),
            focused = focusedIndex == index,
            selected = episode.cid == currentCid,
            onClick = onEpisodeClick?.let { click -> { click(index) } },
          )
        }
      }
    }
  }
}

@Composable
internal fun PlayerVideoListPanel(
  titleRes: Int,
  request: PlaybackRequest,
  videos: List<VideoSummary>,
  loading: Boolean,
  focusedIndex: Int,
  showUploaderHeader: Boolean,
  upVideoOrder: String,
  upFollowed: Boolean,
  upFollowLoading: Boolean,
  onVideoClick: ((Int) -> Unit)? = null,
  onSortClick: (() -> Unit)? = null,
  onFollowClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val listState = rememberLazyListState()
  val performancePolicy = LocalBiliPerformancePolicy.current
  val shape = RoundedCornerShape(topStart = BiliRadius.Panel, bottomStart = BiliRadius.Panel)
  val focusedVideoIndex = if (showUploaderHeader) focusedIndex - UpPanelHeaderItemCount else focusedIndex
  val scrollRevealPaddingPx = with(LocalDensity.current) { BiliSpacing.Sm.roundToPx() }
  LaunchedEffect(focusedVideoIndex, videos.size, scrollRevealPaddingPx) {
    if (videos.isNotEmpty() && focusedVideoIndex >= 0) {
      val target = focusedVideoIndex.coerceIn(0, videos.lastIndex)
      val layoutInfo = listState.layoutInfo
      val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { item -> item.index == target }
      if (targetItem == null) {
        if (performancePolicy.smoothScrollingEnabled) {
          listState.animateScrollToItem(target)
        } else {
          listState.scrollToItem(target)
        }
      } else {
        val viewportStart = layoutInfo.viewportStartOffset + scrollRevealPaddingPx
        val viewportEnd = layoutInfo.viewportEndOffset - scrollRevealPaddingPx
        val itemStart = targetItem.offset
        val itemEnd = targetItem.offset + targetItem.size
        val scrollDelta = when {
          itemStart < viewportStart -> itemStart - viewportStart
          itemEnd > viewportEnd -> itemEnd - viewportEnd
          else -> 0
        }
        if (scrollDelta != 0) {
          if (performancePolicy.smoothScrollingEnabled) {
            listState.animateScrollBy(scrollDelta.toFloat())
          } else {
            listState.scroll {
              scrollBy(scrollDelta.toFloat())
            }
          }
        }
      }
    }
  }

  Column(
    modifier = modifier
      .width(BiliSizing.PlayerContentPanelWidth)
      .fillMaxHeight()
      .clip(shape)
      .playerLiquidGlassSurface(
        shape = shape,
        focused = false,
        surfaceColor = BiliColors.PlayerPanel,
      ),
  ) {
    if (showUploaderHeader) {
      UploaderPanelHeader(
        request = request,
        order = upVideoOrder,
        followed = upFollowed,
        followLoading = upFollowLoading,
        focusedIndex = focusedIndex,
        onSortClick = onSortClick,
        onFollowClick = onFollowClick,
      )
    } else {
      PlayerPanelTitleRow(titleRes = titleRes)
    }
    PlayerPanelDivider()
    when {
      loading || videos.isEmpty() -> PlayerPanelLoadingOrEmpty(loading = loading)
      else -> LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
      ) {
        itemsIndexed(
          items = videos,
          key = { _, video -> video.bvid },
        ) { index, video ->
          VideoPanelRow(
            video = video,
            focused = if (showUploaderHeader) focusedIndex == index + UpPanelHeaderItemCount else focusedIndex == index,
            showOwnerName = !showUploaderHeader,
            onClick = onVideoClick?.let { click -> { click(index) } },
          )
        }
      }
    }
  }
}

@Composable
internal fun PlayerCommentsPanel(
  comments: List<PlayerComment>,
  loading: Boolean,
  focusedIndex: Int,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(topStart = BiliRadius.Panel, bottomStart = BiliRadius.Panel)
  val listState = rememberLazyListState()
  val performancePolicy = LocalBiliPerformancePolicy.current
  LaunchedEffect(focusedIndex, comments.size) {
    if (comments.isNotEmpty()) {
      val target = focusedIndex.coerceIn(0, comments.lastIndex)
      if (performancePolicy.smoothScrollingEnabled) {
        listState.animateScrollToItem(target)
      } else {
        listState.scrollToItem(target)
      }
    }
  }

  Column(
    modifier = modifier
      .width(BiliSizing.PlayerContentPanelWidth)
      .fillMaxHeight()
      .clip(shape)
      .playerLiquidGlassSurface(
        shape = shape,
        focused = false,
        surfaceColor = BiliColors.PlayerPanel,
      ),
  ) {
    PlayerPanelTitleRow(titleRes = R.string.player_panel_comments)
    PlayerPanelDivider()
    when {
      loading || comments.isEmpty() -> PlayerPanelLoadingOrEmpty(loading = loading)
      else -> LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
      ) {
        itemsIndexed(
          items = comments,
          key = { index, comment -> comment.rpid.takeIf { it > 0L } ?: index },
        ) { index, comment ->
          CommentPanelRow(
            comment = comment,
            focused = focusedIndex == index,
          )
        }
      }
    }
  }
}

@Composable
private fun PlayerPanelTitleRow(titleRes: Int) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(BiliSizing.PlayerSettingsHeaderHeight)
      .padding(horizontal = BiliSpacing.Xl),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = stringResource(titleRes),
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerPanelTitle,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun UploaderPanelHeader(
  request: PlaybackRequest,
  order: String,
  followed: Boolean,
  followLoading: Boolean,
  focusedIndex: Int,
  onSortClick: (() -> Unit)? = null,
  onFollowClick: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  val performancePolicy = LocalBiliPerformancePolicy.current
  val ownerName = convertChineseText(request.ownerName)
  val fallbackPainter = ColorPainter(BiliColors.SurfaceElevated)
  val avatarRequest = remember(
    context,
    request.ownerFace,
    performancePolicy.ownerAvatarSizePx,
    performancePolicy.ownerAvatarRgb565Enabled,
    performancePolicy.imageMemoryCacheEnabled,
  ) {
    buildOwnerAvatarRequest(
      context = context,
      url = request.ownerFace,
      sizePx = performancePolicy.ownerAvatarSizePx,
      allowRgb565 = performancePolicy.ownerAvatarRgb565Enabled,
      memoryCacheEnabled = performancePolicy.imageMemoryCacheEnabled,
    )
  }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(BiliSizing.PlayerUpPanelHeaderHeight)
      .padding(horizontal = BiliSpacing.Lg, vertical = BiliSpacing.Md),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (request.ownerFace.isNotBlank()) {
      AsyncImage(
        model = avatarRequest,
        contentDescription = ownerName,
        contentScale = ContentScale.Crop,
        placeholder = fallbackPainter,
        error = fallbackPainter,
        modifier = Modifier
          .size(BiliSizing.PlayerPanelAvatarSize)
          .clip(CircleShape)
          .background(BiliColors.SurfaceElevated),
      )
    } else {
      Box(
        modifier = Modifier
          .size(BiliSizing.PlayerPanelAvatarSize)
          .clip(CircleShape)
          .background(BiliColors.SurfaceElevated),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_nav_account),
          contentDescription = null,
          tint = BiliColors.TextSecondary,
          modifier = Modifier.size(BiliSizing.PlayerSettingsIconSize),
        )
      }
    }
    Spacer(modifier = Modifier.width(BiliSpacing.Md))
    Text(
      text = ownerName.ifBlank { stringResource(R.string.player_panel_unknown_up) },
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerPanelTitle,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    Spacer(modifier = Modifier.width(BiliSpacing.Sm))
    UpPanelChip(
      text = stringResource(if (order == UpVideoOrderLatest) R.string.player_up_sort_latest else R.string.player_up_sort_hot),
      focused = focusedIndex == UpFocusSort,
      selected = true,
      onClick = onSortClick,
    )
    Spacer(modifier = Modifier.width(BiliSpacing.Sm))
    UpPanelChip(
      text = when {
        followLoading -> stringResource(R.string.player_up_follow_loading)
        followed -> stringResource(R.string.player_up_followed)
        else -> stringResource(R.string.player_up_follow)
      },
      focused = focusedIndex == UpFocusFollow,
      selected = followed,
      onClick = onFollowClick,
    )
  }
}

@Composable
private fun UpPanelChip(
  text: String,
  focused: Boolean,
  selected: Boolean,
  onClick: (() -> Unit)? = null,
) {
  val shape = RoundedCornerShape(BiliRadius.Pill)
  val performancePolicy = LocalBiliPerformancePolicy.current
  val liquidGlassEnabled = performancePolicy.cinematicVisualEffectsEnabled && performancePolicy.liquidGlassCardsEnabled
  val surfaceColor = when {
    focused -> BiliColors.PlayerPanelFocused
    selected -> BiliColors.BiliPink.copy(alpha = UpPanelChipSelectedSurfaceAlpha)
    else -> BiliColors.PlayerControlIdle
  }
  val borderColor = when {
    focused -> BiliColors.TextPrimary.copy(alpha = UpPanelChipFocusedBorderAlpha)
    selected -> BiliColors.BiliPink.copy(alpha = UpPanelChipSelectedBorderAlpha)
    else -> BiliColors.TextPrimary.copy(alpha = UpPanelChipRestingBorderAlpha)
  }
  Box(
    modifier = Modifier
      .height(BiliSizing.PlayerPanelChipHeight)
      .clip(shape)
      .biliLiquidGlassSurface(
        enabled = liquidGlassEnabled,
        shape = shape,
        surfaceColor = surfaceColor,
        borderColor = borderColor,
        borderWidth = if (focused) BiliFocus.BorderWidth else BiliFocus.RestingBorderWidth,
      )
      .optionalTouchClick(onClick)
      .padding(horizontal = BiliSpacing.Md),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      color = if (selected && !focused) {
        BiliColors.BiliPink
      } else {
        BiliColors.TextPrimary
      },
      fontSize = BiliTypography.PlayerSettingValue,
      fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Normal,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun CommentPanelRow(
  comment: PlayerComment,
  focused: Boolean,
) {
  val context = LocalContext.current
  val performancePolicy = LocalBiliPerformancePolicy.current
  val authorName = convertChineseText(comment.authorName)
  val message = convertChineseText(comment.message)
  val fallbackPainter = ColorPainter(BiliColors.SurfaceElevated)
  val avatarRequest = remember(
    context,
    comment.authorAvatar,
    performancePolicy.ownerAvatarSizePx,
    performancePolicy.ownerAvatarRgb565Enabled,
    performancePolicy.imageMemoryCacheEnabled,
  ) {
    buildOwnerAvatarRequest(
      context = context,
      url = comment.authorAvatar,
      sizePx = performancePolicy.ownerAvatarSizePx,
      allowRgb565 = performancePolicy.ownerAvatarRgb565Enabled,
      memoryCacheEnabled = performancePolicy.imageMemoryCacheEnabled,
    )
  }
  val separator = stringResource(R.string.player_meta_separator)
  val likeText = if (comment.likeCount > 0) {
    stringResource(R.string.player_comment_like_count, comment.likeCount.formatCompactCountText())
  } else {
    ""
  }
  val replyText = if (comment.replyCount > 0) {
    stringResource(R.string.player_comment_reply_count, comment.replyCount.formatCompactCountText())
  } else {
    ""
  }
  val metaText = listOf(
    comment.commentTimeText(),
    likeText,
    replyText,
  )
    .filter(String::isNotBlank)
    .joinToString(separator)
  val shape = RoundedCornerShape(BiliRadius.Card)

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = BiliSpacing.Xs, vertical = BiliSpacing.Xxs)
      .playerFocusedLiquidGlassSurface(shape = shape, focused = focused)
      .padding(BiliSpacing.Md),
    verticalAlignment = Alignment.Top,
  ) {
    if (comment.authorAvatar.isNotBlank()) {
      AsyncImage(
        model = avatarRequest,
        contentDescription = authorName,
        contentScale = ContentScale.Crop,
        placeholder = fallbackPainter,
        error = fallbackPainter,
        modifier = Modifier
          .size(BiliSizing.PlayerPanelAvatarSize)
          .clip(CircleShape)
          .background(BiliColors.SurfaceElevated),
      )
    } else {
      Box(
        modifier = Modifier
          .size(BiliSizing.PlayerPanelAvatarSize)
          .clip(CircleShape)
          .background(BiliColors.SurfaceElevated),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_nav_account),
          contentDescription = null,
          tint = BiliColors.TextSecondary,
          modifier = Modifier.size(BiliSizing.PlayerSettingsIconSize),
        )
      }
    }
    Spacer(modifier = Modifier.width(BiliSpacing.Md))
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(BiliSpacing.Xs),
    ) {
      Text(
        text = authorName.ifBlank { stringResource(R.string.player_panel_unknown_up) },
        color = if (focused) BiliColors.BiliPink else BiliColors.TextSecondary,
        fontSize = BiliTypography.PlayerSettingValue,
        fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = message,
        color = BiliColors.TextPrimary,
        fontSize = BiliTypography.PlayerSettingTitle,
        fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
      )
      if (metaText.isNotBlank()) {
        Text(
          text = metaText,
          color = BiliColors.TextTertiary,
          fontSize = BiliTypography.PlayerSettingValue,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
internal fun UnfollowConfirmDialog(
  focusedConfirm: Boolean,
  onCancel: (() -> Unit)? = null,
  onConfirm: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(BiliRadius.Panel)
  Column(
    modifier = modifier
      .width(BiliSizing.PlayerUnfollowDialogWidth)
      .clip(shape)
      .playerLiquidGlassSurface(
        shape = shape,
        focused = false,
        surfaceColor = BiliColors.OverlayScrim,
      )
      .padding(BiliSpacing.Xl),
    verticalArrangement = Arrangement.spacedBy(BiliSpacing.Lg),
  ) {
    Text(
      text = stringResource(R.string.player_unfollow_confirm_title),
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerPanelTitle,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
    )
    Text(
      text = stringResource(R.string.player_unfollow_confirm_message),
      color = BiliColors.TextSecondary,
      fontSize = BiliTypography.BodySmall,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Row(
      horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
      modifier = Modifier.fillMaxWidth(),
    ) {
      ConfirmDialogButton(
        text = stringResource(R.string.player_unfollow_confirm_cancel),
        focused = !focusedConfirm,
        destructive = false,
        onClick = onCancel,
        modifier = Modifier.weight(1f),
      )
      ConfirmDialogButton(
        text = stringResource(R.string.player_unfollow_confirm_action),
        focused = focusedConfirm,
        destructive = true,
        onClick = onConfirm,
        modifier = Modifier.weight(1f),
      )
    }
  }
}

@Composable
private fun ConfirmDialogButton(
  text: String,
  focused: Boolean,
  destructive: Boolean,
  onClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(BiliRadius.Card)
  val surfaceColor = when {
    focused && destructive -> BiliColors.BiliPink
    focused -> BiliColors.PlayerPanelFocused
    else -> BiliColors.PlayerControlIdle
  }
  Box(
    modifier = modifier
      .height(BiliSizing.PlayerUnfollowDialogButtonHeight)
      .clip(shape)
      .playerLiquidGlassSurface(
        shape = shape,
        focused = focused,
        surfaceColor = surfaceColor,
      )
      .optionalTouchClick(onClick)
      .padding(horizontal = BiliSpacing.Md),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text,
      color = BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerSettingTitle,
      fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun PlayerPanelDivider() {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(BiliSizing.PlayerSettingsDividerHeight)
      .background(BiliColors.PlayerPanelDivider),
  )
}

@Composable
private fun PlayerPanelLoadingOrEmpty(loading: Boolean) {
  Box(
    modifier = Modifier.fillMaxSize(),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(BiliSpacing.Lg),
    ) {
      if (loading) {
        CircularProgressIndicator(color = BiliColors.BiliPink)
      }
      Text(
        text = stringResource(if (loading) R.string.player_panel_loading else R.string.player_panel_empty),
        color = BiliColors.TextSecondary,
        fontSize = BiliTypography.PlayerStatus,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun EpisodeRow(
  title: String,
  focused: Boolean,
  selected: Boolean,
  onClick: (() -> Unit)? = null,
) {
  val shape = RoundedCornerShape(BiliRadius.Card)
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(BiliSizing.PlayerEpisodeRowHeight)
      .playerFocusedLiquidGlassSurface(shape = shape, focused = focused)
      .optionalTouchClick(onClick),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = title,
      color = if (selected) BiliColors.BiliPink else BiliColors.TextPrimary,
      fontSize = BiliTypography.PlayerSettingTitle,
      fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Normal,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = BiliSpacing.Lg),
    )
  }
}

@Composable
private fun VideoPanelRow(
  video: VideoSummary,
  focused: Boolean,
  showOwnerName: Boolean,
  onClick: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  val performancePolicy = LocalBiliPerformancePolicy.current
  val fallbackPainter = ColorPainter(BiliColors.SurfaceElevated)
  val title = convertChineseText(video.title)
  val ownerName = convertChineseText(video.ownerName)
  val imageRequest = remember(
    context,
    video.pic,
    performancePolicy.videoThumbnailWidthPx,
    performancePolicy.videoThumbnailHeightPx,
    performancePolicy.videoThumbnailRgb565Enabled,
    performancePolicy.imageMemoryCacheEnabled,
  ) {
    buildVideoThumbnailRequest(
      context = context,
      url = video.pic,
      widthPx = performancePolicy.videoThumbnailWidthPx,
      heightPx = performancePolicy.videoThumbnailHeightPx,
      allowRgb565 = performancePolicy.videoThumbnailRgb565Enabled,
      memoryCacheEnabled = performancePolicy.imageMemoryCacheEnabled,
    )
  }
  val separator = stringResource(R.string.player_meta_separator)
  val viewText = if (video.view > 0) video.view.formatCompactCountText() else ""
  val danmakuText = if (video.danmaku > 0) video.danmaku.formatCompactCountText() else ""
  val pubdateText = video.pubdateText()
  val metaText = listOf(
    ownerName.takeIf { showOwnerName }.orEmpty(),
    pubdateText,
  )
    .filter(String::isNotBlank)
    .joinToString(separator)

  val shape = RoundedCornerShape(BiliRadius.Card)
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = BiliSpacing.Xs, vertical = BiliSpacing.Xxs)
      .height(BiliSizing.PlayerPanelVideoRowHeight)
      .playerFocusedLiquidGlassSurface(shape = shape, focused = focused)
      .optionalTouchClick(onClick)
      .padding(BiliSpacing.Sm),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .width(BiliSizing.PlayerPanelVideoThumbnailWidth)
        .height(BiliSizing.PlayerPanelVideoThumbnailHeight)
        .clip(RoundedCornerShape(BiliRadius.Card))
        .background(BiliColors.SurfaceElevated),
    ) {
      AsyncImage(
        model = imageRequest,
        contentDescription = title,
        contentScale = ContentScale.Crop,
        placeholder = fallbackPainter,
        error = fallbackPainter,
          modifier = Modifier.fillMaxSize(),
      )
      Box(
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .fillMaxWidth()
          .height(BiliSizing.VideoCoverGradientHeight)
          .background(
            Brush.verticalGradient(
              colors = listOf(
                BiliColors.OverlayTransparent,
                BiliColors.OverlayScrim,
              ),
            ),
          ),
      )
      if (viewText.isNotBlank() || danmakuText.isNotBlank() || video.duration > 0) {
        Row(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .padding(horizontal = BiliSpacing.Sm, vertical = BiliSpacing.Sm),
          horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (viewText.isNotBlank()) {
              VideoPanelMetric(
                iconRes = R.drawable.ic_video_play_count,
                contentDescription = stringResource(R.string.video_play_count_content_description),
                text = viewText,
              )
            }
            if (danmakuText.isNotBlank()) {
              if (viewText.isNotBlank()) {
                Spacer(modifier = Modifier.width(BiliSpacing.Sm))
              }
              VideoPanelMetric(
                iconRes = R.drawable.ic_video_danmaku_count,
                contentDescription = stringResource(R.string.video_danmaku_count_content_description),
                text = danmakuText,
              )
            }
          }
          if (video.duration > 0) {
            Text(
              text = (video.duration.toLong() * 1000L).toPlayerTime(),
              color = BiliColors.TextPrimary,
              fontSize = BiliTypography.CardOverlay,
              maxLines = 1,
            )
          }
        }
      }
    }
    Spacer(modifier = Modifier.width(BiliSpacing.Md))
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.Center,
    ) {
      Text(
        text = title,
        color = BiliColors.TextPrimary,
        fontSize = BiliTypography.PlayerSettingTitle,
        fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (metaText.isNotBlank()) {
        Spacer(modifier = Modifier.height(BiliSpacing.Xs))
        Text(
          text = metaText,
          color = BiliColors.TextTertiary,
          fontSize = BiliTypography.PlayerSettingValue,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun VideoPanelMetric(
  @DrawableRes iconRes: Int,
  contentDescription: String,
  text: String,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = contentDescription,
      tint = BiliColors.TextSecondary,
      modifier = Modifier.size(BiliSizing.VideoOverlayIconSize),
    )
    Spacer(modifier = Modifier.width(BiliSpacing.Xs))
    Text(
      text = text,
      color = BiliColors.TextSecondary,
      fontSize = BiliTypography.CardOverlay,
      maxLines = 1,
    )
  }
}

@Composable
internal fun PlayerSettingsPanel(
  activePanel: PlayerPanel,
  focusedIndex: Int,
  info: PlaybackInfo?,
  currentCodecText: String,
  playbackSpeed: Float,
  danmakuSettings: DanmakuSettings,
  mainRows: List<PlayerMainRow> = PlayerMainRow.SettingsOnly,
  onRowClick: ((Int) -> Unit)? = null,
  onRowAdjust: ((Int, Int) -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(topStart = BiliRadius.Panel, bottomStart = BiliRadius.Panel)
  val listState = rememberLazyListState()
  val performancePolicy = LocalBiliPerformancePolicy.current
  // UIUX-02：内容入口不依赖取流信息；取流未回来时用一个空档位兜底，避免面板整层消失。
  val currentQuality = info?.selectedQuality ?: PlaybackQuality(id = 0, description = "")
  val rowCount = activePanel.settingsRowCount(info, mainRows)
  LaunchedEffect(activePanel, focusedIndex, rowCount) {
    if (rowCount > 0) {
      val target = focusedIndex.coerceIn(0, rowCount - 1)
      if (performancePolicy.smoothScrollingEnabled) {
        listState.animateScrollToItem(target)
      } else {
        listState.scrollToItem(target)
      }
    }
  }
  Column(
    modifier = modifier
      .width(BiliSizing.PlayerSettingsPanelWidth)
      .fillMaxHeight()
      .clip(shape)
      .playerLiquidGlassSurface(
        shape = shape,
        focused = false,
        surfaceColor = BiliColors.PlayerPanel,
      ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(BiliSizing.PlayerSettingsHeaderHeight)
        .padding(horizontal = BiliSpacing.Xl),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(activePanel.titleRes),
        color = BiliColors.TextPrimary,
        fontSize = BiliTypography.PlayerPanelTitle,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
      )
      Spacer(modifier = Modifier.weight(1f))
      if (activePanel == PlayerPanel.Main) {
        Icon(
          painter = painterResource(R.drawable.ic_nav_settings),
          contentDescription = null,
          tint = BiliColors.TextTertiary,
          modifier = Modifier.size(BiliSizing.PlayerSettingsIconSize),
        )
      }
    }
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(BiliSizing.PlayerSettingsDividerHeight)
        .background(BiliColors.PlayerPanelDivider),
    )
    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize(),
    ) {
      when (activePanel) {
        PlayerPanel.Main,
        PlayerPanel.Content -> {
          itemsIndexed(mainRows, key = { _, row -> row.name }) { index, row ->
            val value = when (row) {
              PlayerMainRow.Quality -> info?.selectedQuality?.description?.withCodecLabel(currentCodecText).orEmpty()
              PlayerMainRow.Danmaku -> if (danmakuSettings.enabled) {
                stringResource(R.string.player_value_on)
              } else {
                stringResource(R.string.player_value_off)
              }
              PlayerMainRow.Speed -> playbackSpeed.speedText()
              PlayerMainRow.Episodes,
              PlayerMainRow.UpVideos,
              PlayerMainRow.RelatedVideos -> ""
            }
            SettingsRow(
              iconRes = row.iconRes,
              title = stringResource(row.titleRes),
              value = value,
              focused = focusedIndex == index,
              trailingChevron = true,
              onClick = onRowClick?.let { click -> { click(index) } },
            )
          }
        }
        PlayerPanel.Quality -> {
          val qualities = info?.qualities?.ifEmpty { listOf(currentQuality) } ?: listOf(currentQuality)
          itemsIndexed(qualities, key = { _, quality -> quality.id }) { index, quality ->
            SettingsRow(
              iconRes = R.drawable.ic_player_hd,
              title = convertChineseText(quality.description),
              value = if (quality.id == currentQuality.id) stringResource(R.string.player_value_current) else "",
              focused = focusedIndex == index,
              trailingCheck = quality.id == currentQuality.id,
              onClick = onRowClick?.let { click -> { click(index) } },
            )
          }
        }
        PlayerPanel.Danmaku -> {
          val rows = danmakuSettingRows(danmakuSettings)
          itemsIndexed(rows) { index, row ->
            SettingsRow(
              iconRes = row.iconRes,
              title = stringResource(row.titleRes),
              value = row.valueRes?.let { valueRes -> stringResource(valueRes) } ?: row.value,
              focused = focusedIndex == index,
              adjustable = row.adjustable,
              onClick = onRowClick?.let { click -> { click(index) } },
              onAdjust = if (row.adjustable) {
                onRowAdjust?.let { adjust -> { delta -> adjust(index, delta) } }
              } else {
                null
              },
            )
          }
        }
        PlayerPanel.Speed -> {
          itemsIndexed(PlayerSpeedOptions) { index, speed ->
            val selected = speed == playbackSpeed
            SettingsRow(
              iconRes = R.drawable.ic_player_speed,
              title = speed.speedText(),
              value = if (selected) stringResource(R.string.player_value_current) else "",
              focused = focusedIndex == index,
              trailingCheck = selected,
              onClick = onRowClick?.let { click -> { click(index) } },
            )
          }
        }
        PlayerPanel.Episodes,
        PlayerPanel.UpVideos,
        PlayerPanel.RelatedVideos,
        PlayerPanel.Comments,
        PlayerPanel.None -> Unit
      }
    }
  }
}

private fun PlayerPanel.settingsRowCount(info: PlaybackInfo?, mainRows: List<PlayerMainRow>): Int {
  return when (this) {
    PlayerPanel.Main,
    PlayerPanel.Content -> mainRows.size
    PlayerPanel.Quality -> info?.qualities?.size?.coerceAtLeast(1) ?: 1
    PlayerPanel.Danmaku -> DanmakuSettingsRowCount
    PlayerPanel.Speed -> PlayerSpeedOptions.size
    PlayerPanel.Episodes,
    PlayerPanel.UpVideos,
    PlayerPanel.RelatedVideos,
    PlayerPanel.Comments,
    PlayerPanel.None -> 0
  }
}

@Composable
private fun MainSettingsRows(
  focusedIndex: Int,
  quality: String,
  playbackSpeed: Float,
  danmakuSettings: DanmakuSettings,
) {
  SettingsRow(
    iconRes = R.drawable.ic_player_hd,
    title = stringResource(R.string.player_settings_quality),
    value = quality,
    focused = focusedIndex == 0,
    trailingChevron = true,
  )
  SettingsRow(
    iconRes = R.drawable.ic_player_subtitles,
    title = stringResource(R.string.player_settings_danmaku),
    value = if (danmakuSettings.enabled) stringResource(R.string.player_value_on) else stringResource(R.string.player_value_off),
    focused = focusedIndex == 1,
    trailingChevron = true,
  )
  SettingsRow(
    iconRes = R.drawable.ic_player_speed,
    title = stringResource(R.string.player_settings_speed),
    value = playbackSpeed.speedText(),
    focused = focusedIndex == 2,
    trailingChevron = true,
  )
}

@Composable
private fun QualityRows(
  focusedIndex: Int,
  qualities: List<PlaybackQuality>,
  currentQuality: PlaybackQuality,
) {
  qualities.ifEmpty { listOf(currentQuality) }.forEachIndexed { index, quality ->
    SettingsRow(
      iconRes = R.drawable.ic_player_hd,
      title = convertChineseText(quality.description),
      value = if (quality.id == currentQuality.id) stringResource(R.string.player_value_current) else "",
      focused = focusedIndex == index,
      trailingCheck = quality.id == currentQuality.id,
    )
  }
}

private fun danmakuSettingRows(settings: DanmakuSettings): List<DanmakuSettingRow> {
  return listOf(
    DanmakuSettingRow(
      titleRes = R.string.player_settings_danmaku_toggle,
      iconRes = R.drawable.ic_player_subtitles,
      valueRes = if (settings.enabled) R.string.player_value_on else R.string.player_value_off,
    ),
    DanmakuSettingRow(
      titleRes = R.string.player_settings_danmaku_opacity,
      iconRes = R.drawable.ic_player_subtitles,
      value = "%.1f".format(Locale.US, settings.opacity),
      adjustable = true,
    ),
    DanmakuSettingRow(
      titleRes = R.string.player_settings_danmaku_font_size,
      iconRes = R.drawable.ic_player_subtitles,
      value = settings.fontSize.toString(),
      adjustable = true,
    ),
    DanmakuSettingRow(
      titleRes = R.string.player_settings_danmaku_area,
      iconRes = R.drawable.ic_player_subtitles,
      valueRes = settings.area.areaTextRes(),
      adjustable = true,
    ),
    DanmakuSettingRow(
      titleRes = R.string.player_settings_danmaku_speed,
      iconRes = R.drawable.ic_player_speed,
      value = settings.speed.toString(),
      adjustable = true,
    ),
    DanmakuSettingRow(
      titleRes = R.string.player_settings_danmaku_top,
      iconRes = R.drawable.ic_player_subtitles,
      valueRes = if (settings.allowTop) R.string.player_value_on else R.string.player_value_off,
    ),
    DanmakuSettingRow(
      titleRes = R.string.player_settings_danmaku_bottom,
      iconRes = R.drawable.ic_player_subtitles,
      valueRes = if (settings.allowBottom) R.string.player_value_on else R.string.player_value_off,
    ),
  )
}

private data class DanmakuSettingRow(
  @param:StringRes val titleRes: Int,
  @param:DrawableRes val iconRes: Int,
  val value: String = "",
  @param:StringRes val valueRes: Int? = null,
  val adjustable: Boolean = false,
)

@Composable
private fun SpeedRows(
  focusedIndex: Int,
  playbackSpeed: Float,
) {
  PlayerSpeedOptions.forEachIndexed { index, speed ->
    val selected = speed == playbackSpeed
    SettingsRow(
      iconRes = R.drawable.ic_player_speed,
      title = speed.speedText(),
      value = if (selected) stringResource(R.string.player_value_current) else "",
      focused = focusedIndex == index,
      trailingCheck = selected,
    )
  }
}

@Composable
private fun SettingsRow(
  @DrawableRes iconRes: Int,
  title: String,
  value: String,
  focused: Boolean,
  trailingChevron: Boolean = false,
  trailingCheck: Boolean = false,
  adjustable: Boolean = false,
  onClick: (() -> Unit)? = null,
  onAdjust: ((Int) -> Unit)? = null,
) {
  val shape = RoundedCornerShape(BiliRadius.Card)
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(BiliSizing.PlayerSettingsRowHeight)
      .playerFocusedLiquidGlassSurface(shape = shape, focused = focused)
      .optionalTouchClick(onClick)
      .padding(horizontal = BiliSpacing.Lg),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier = Modifier
        .size(BiliSizing.PlayerSettingsIconSize)
        .clip(CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        painter = painterResource(iconRes),
        contentDescription = null,
        tint = if (focused) BiliColors.BiliPink else BiliColors.TextSecondary,
        modifier = Modifier.size(BiliSizing.PlayerSettingsIconSize),
      )
    }
    Spacer(modifier = Modifier.width(BiliSpacing.Md))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        color = if (trailingCheck) BiliColors.BiliPink else BiliColors.TextPrimary,
        fontSize = BiliTypography.PlayerSettingTitle,
        fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (value.isNotBlank() && !adjustable) {
        Text(
          text = value,
          color = if (trailingCheck) BiliColors.BiliPink else BiliColors.TextTertiary,
          fontSize = BiliTypography.PlayerSettingValue,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (adjustable && value.isNotBlank()) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_player_chevron_left),
          contentDescription = null,
          tint = if (focused) BiliColors.BiliPink else BiliColors.TextTertiary,
          modifier = Modifier
            .size(BiliSizing.PlayerSettingsChevronSize)
            .optionalTouchClick(onAdjust?.let { adjust -> { adjust(-1) } }),
        )
        Spacer(modifier = Modifier.width(BiliSpacing.Sm))
        Text(
          text = value,
          color = if (focused) BiliColors.BiliPink else BiliColors.TextTertiary,
          fontSize = BiliTypography.PlayerSettingValue,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.width(BiliSpacing.Sm))
        Icon(
          painter = painterResource(R.drawable.ic_player_chevron_right),
          contentDescription = null,
          tint = if (focused) BiliColors.BiliPink else BiliColors.TextTertiary,
          modifier = Modifier
            .size(BiliSizing.PlayerSettingsChevronSize)
            .optionalTouchClick(onAdjust?.let { adjust -> { adjust(1) } }),
        )
      }
    }
    when {
      trailingCheck -> Icon(
        painter = painterResource(R.drawable.ic_player_check),
        contentDescription = null,
        tint = BiliColors.BiliPink,
        modifier = Modifier.size(BiliSizing.PlayerSettingsChevronSize),
      )
      trailingChevron -> Icon(
        painter = painterResource(R.drawable.ic_player_chevron_right),
        contentDescription = null,
        tint = BiliColors.TextTertiary,
        modifier = Modifier.size(BiliSizing.PlayerSettingsChevronSize),
      )
    }
  }
}

internal fun Modifier.optionalTouchClick(onClick: (() -> Unit)?): Modifier {
  return if (onClick == null) this else clickable(onClick = onClick)
}

internal fun DrawScope.drawRoundBar(
  fraction: Float,
  centerY: Float,
  height: Float,
  radius: Float,
  color: Color,
) {
  drawRoundRect(
    color = color,
    topLeft = Offset(0f, centerY - height / 2f),
    size = Size(size.width * fraction.coerceIn(0f, 1f), height),
    cornerRadius = CornerRadius(radius, radius),
  )
}

internal fun DrawScope.drawAirJumpSegments(
  segments: List<AirJumpSegment>,
  durationMs: Long,
  centerY: Float,
  height: Float,
  radius: Float,
) {
  if (durationMs <= 0L || segments.isEmpty()) return
  segments.forEach { segment ->
    val startFraction = progressFraction(segment.startMs, durationMs)
    val endFraction = progressFraction(segment.endMs, durationMs)
    if (endFraction <= startFraction) return@forEach
    val left = (size.width * startFraction).coerceIn(0f, size.width)
    val right = (size.width * endFraction).coerceIn(left, size.width)
    if (right <= left) return@forEach
    drawRoundRect(
      color = BiliColors.AirJumpGreen,
      topLeft = Offset(left, centerY - height / 2f),
      size = Size(right - left, height),
      cornerRadius = CornerRadius(radius, radius),
    )
  }
}

internal fun progressFraction(positionMs: Long, durationMs: Long): Float {
  return if (durationMs > 0L) {
    (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
  } else {
    0f
  }
}

internal val PlayerControl.iconRes: Int
  @DrawableRes
  get() = when (this) {
    PlayerControl.Like -> R.drawable.ic_player_like
    PlayerControl.Coin -> R.drawable.ic_player_coin
    PlayerControl.Favorite -> R.drawable.ic_player_favorite
    PlayerControl.PlayPause -> R.drawable.ic_player_play
    PlayerControl.Danmaku -> R.drawable.ic_player_danmaku
    PlayerControl.Content -> R.drawable.ic_player_playlist
    PlayerControl.Settings -> R.drawable.ic_player_settings
    PlayerControl.Next -> R.drawable.ic_player_play
  }

internal val PlayerControl.labelRes: Int
  get() = when (this) {
    PlayerControl.Like -> R.string.player_control_like
    PlayerControl.Coin -> R.string.player_triple_coin
    PlayerControl.Favorite -> R.string.player_triple_favorite
    PlayerControl.PlayPause -> R.string.player_control_play_pause
    PlayerControl.Danmaku -> R.string.player_control_danmaku
    PlayerControl.Content -> R.string.player_control_content
    PlayerControl.Settings -> R.string.player_control_settings
    PlayerControl.Next -> R.string.player_control_next
  }

internal const val ActiveIconPulseMs = 300
internal const val ActiveIconPulseScale = 1.12f
internal const val DisabledPillAlpha = 0.55f

internal val PlayerTouchAction.iconRes: Int
  @DrawableRes
  get() = when (this) {
    PlayerTouchAction.Episodes -> R.drawable.ic_player_playlist
    PlayerTouchAction.Up -> R.drawable.ic_nav_account
    PlayerTouchAction.Related -> R.drawable.ic_player_related
    PlayerTouchAction.Comments -> R.drawable.ic_player_subtitles
    PlayerTouchAction.Settings -> R.drawable.ic_nav_settings
  }

internal val PlayerTouchAction.labelRes: Int
  @StringRes
  get() = when (this) {
    PlayerTouchAction.Episodes -> R.string.player_control_episodes
    PlayerTouchAction.Up -> R.string.player_control_up
    PlayerTouchAction.Related -> R.string.player_control_related
    PlayerTouchAction.Comments -> R.string.player_control_comments
    PlayerTouchAction.Settings -> R.string.player_control_settings
  }

internal val PlayerTouchAction.panel: PlayerPanel
  get() = when (this) {
    PlayerTouchAction.Episodes -> PlayerPanel.Episodes
    PlayerTouchAction.Up -> PlayerPanel.UpVideos
    PlayerTouchAction.Related -> PlayerPanel.RelatedVideos
    PlayerTouchAction.Comments -> PlayerPanel.Comments
    PlayerTouchAction.Settings -> PlayerPanel.Main
  }

internal fun PlayerTouchAction.isActive(activePanel: PlayerPanel): Boolean {
  return when (this) {
    PlayerTouchAction.Episodes -> activePanel == PlayerPanel.Episodes
    PlayerTouchAction.Up -> activePanel == PlayerPanel.UpVideos
    PlayerTouchAction.Related -> activePanel == PlayerPanel.RelatedVideos
    PlayerTouchAction.Comments -> activePanel == PlayerPanel.Comments
    PlayerTouchAction.Settings -> activePanel == PlayerPanel.Main ||
      activePanel == PlayerPanel.Quality ||
      activePanel == PlayerPanel.Danmaku ||
      activePanel == PlayerPanel.Speed
  }
}

private val PlayerPanel.titleRes: Int
  get() = when (this) {
    PlayerPanel.Main -> R.string.player_settings_title
    PlayerPanel.Content -> R.string.player_panel_content
    PlayerPanel.Quality -> R.string.player_settings_quality
    PlayerPanel.Danmaku -> R.string.player_settings_danmaku
    PlayerPanel.Speed -> R.string.player_settings_speed
    PlayerPanel.Episodes -> R.string.player_panel_episodes
    PlayerPanel.UpVideos -> R.string.player_panel_up_videos
    PlayerPanel.RelatedVideos -> R.string.player_panel_related_videos
    PlayerPanel.Comments -> R.string.player_panel_comments
    PlayerPanel.None -> R.string.player_settings_title
  }

internal fun String.withCodecLabel(codec: String): String {
  return if (codec.isBlank()) this else "$this($codec)"
}

private fun PlaybackEpisode.panelTitle(index: Int): String {
  val pageIndex = page.takeIf { it > 0 } ?: index + 1
  return if (title.isBlank()) "P$pageIndex" else "P$pageIndex $title"
}

private fun PlayerComment.commentTimeText(): String {
  if (ctime <= 0L) return ""
  val date = Date(ctime * 1000L)
  return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)
}

@Composable
internal fun PlaybackRequest.formatPubdate(): String? {
  if (pubdate <= 0L) return null
  val date = Date(pubdate * 1000L)
  return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)
}

@Composable
internal fun Int.formatCompactCountText(): String {
  return when {
    this >= 100_000_000 -> stringResource(R.string.player_count_yi, this / 100_000_000.0)
    this >= 10_000 -> stringResource(R.string.player_count_wan, this / 10_000.0)
    else -> toString()
  }
}

@Composable
private fun Float.areaText(): String {
  return stringResource(areaTextRes())
}

@StringRes
internal fun Float.areaTextRes(): Int {
  return when (nearestFloatOptionIndex(this, DanmakuAreaOptions)) {
    4 -> R.string.player_area_full
    3 -> R.string.player_area_three_quarters
    2 -> R.string.player_area_half
    1 -> R.string.player_area_quarter
    else -> R.string.player_area_sixth
  }
}

@Composable
private fun Float.speedText(): String {
  return when (this) {
    0.5f -> stringResource(R.string.player_speed_050)
    0.75f -> stringResource(R.string.player_speed_075)
    1.0f -> stringResource(R.string.player_speed_100)
    1.25f -> stringResource(R.string.player_speed_125)
    1.5f -> stringResource(R.string.player_speed_150)
    2.0f -> stringResource(R.string.player_speed_200)
    else -> stringResource(R.string.player_speed_value, this)
  }
}

internal fun Long.toPlayerTime(): String {
  val totalSeconds = (this / 1000L).coerceAtLeast(0L)
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    "%d:%02d:%02d".format(Locale.US, hours, minutes, seconds)
  } else {
    "%02d:%02d".format(Locale.US, minutes, seconds)
  }
}

internal val PlayerSpeedOptions = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

internal const val UpVideoOrderLatest = "pubdate"
internal const val UpVideoOrderHot = "click"
internal const val UpFocusSort = 0
internal const val UpFocusFollow = 1
internal const val UpPanelHeaderItemCount = 2

private const val UpPanelChipSelectedSurfaceAlpha = 0.16f
private const val UpPanelChipFocusedBorderAlpha = 0.82f
private const val UpPanelChipSelectedBorderAlpha = 0.54f
private const val UpPanelChipRestingBorderAlpha = 0.16f
internal const val DanmakuSettingsRowCount = 7

/** 弹幕设置面板的档位表：两界面共用，避免精选/普通播放各调一套手感。 */
internal val DanmakuOpacityOptions = listOf(0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1.0f)
internal val DanmakuFontSizeOptions = listOf(16, 18, 20, 22, 24, 26, 28, 30, 32, 34, 36)
internal val DanmakuAreaOptions = listOf(1f / 6f, 0.25f, 0.5f, 0.75f, 1.0f)
internal val DanmakuSpeedOptions = listOf(3, 4, 5, 6, 7)

/** 左右调整弹幕设置行；返回 null 表示该行不可左右调。 */
internal fun adjustDanmakuSettings(settings: DanmakuSettings, rowIndex: Int, delta: Int): DanmakuSettings? {
  return when (rowIndex) {
    1 -> settings.copy(opacity = stepFloat(settings.opacity, DanmakuOpacityOptions, delta))
    2 -> settings.copy(fontSize = stepInt(settings.fontSize, DanmakuFontSizeOptions, delta))
    3 -> settings.copy(area = stepFloat(settings.area, DanmakuAreaOptions, delta))
    4 -> settings.copy(speed = stepInt(settings.speed, DanmakuSpeedOptions, delta))
    else -> null
  }
}

private fun stepFloat(current: Float, values: List<Float>, delta: Int): Float {
  // Persisted floats and older builds may differ from the canonical option by a few ULPs.
  // Snap to the nearest existing step before applying delta; ceiling-search skips 1/4 after 1/6 drift.
  val index = nearestFloatOptionIndex(current, values)
  return values[(index + delta).coerceIn(0, values.lastIndex)]
}

private fun nearestFloatOptionIndex(current: Float, values: List<Float>): Int {
  return values.indices.minByOrNull { index -> abs(values[index] - current) } ?: 0
}

private fun stepInt(current: Int, values: List<Int>, delta: Int): Int {
  val index = values.indexOf(current).takeIf { it >= 0 }
    ?: values.indexOfFirst { value -> value >= current }.takeIf { it >= 0 }
    ?: 0
  return values[(index + delta).coerceIn(0, values.lastIndex)]
}
internal const val SeekPreviewSpriteScale = 2f
internal const val SeekPreviewSpriteMaxWidth = 360f
internal const val SeekPreviewSpriteMaxHeight = 220f
