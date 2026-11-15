package com.kirin.bilitv.ui.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kirin.bilitv.R
import com.kirin.bilitv.core.live.LiveRoomSummary
import com.kirin.bilitv.core.live.LiveTier
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.ui.common.FeedStatusScreen
import com.kirin.bilitv.ui.common.VideoGridSkeleton
import com.kirin.bilitv.ui.feed.UserFeedFocusState
import com.kirin.bilitv.ui.focus.BiliFocusableSurface
import com.kirin.bilitv.ui.home.AdaptiveVideoGrid
import com.kirin.bilitv.ui.home.VideoCardMode
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors
import kotlinx.coroutines.launch

@Composable
internal fun LiveListScreen(
  viewModel: LiveListViewModel,
  focusState: UserFeedFocusState,
  autoRefreshOnSwitch: Boolean,
  manualRefreshKey: Int,
  firstItemFocusRequester: FocusRequester,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onVideoSelected: (VideoSummary) -> Unit,
) {
  val viewState by viewModel.viewState.collectAsStateWithLifecycle()
  val scope = rememberCoroutineScope()
  var keypadVisible by remember { mutableStateOf(false) }
  var roomInput by remember { mutableStateOf("") }
  var keypadError by remember { mutableStateOf("") }
  var validating by remember { mutableStateOf(false) }

  LaunchedEffect(viewModel, autoRefreshOnSwitch) {
    val returningFromPlayback = restoreFocusRequestKey > 0
    if (autoRefreshOnSwitch && !returningFromPlayback) {
      focusState.clear()
    }
    viewModel.loadFirstPage(forceRefresh = autoRefreshOnSwitch && !returningFromPlayback)
  }

  LaunchedEffect(viewModel, manualRefreshKey) {
    if (viewModel.refreshForManualKey(manualRefreshKey)) {
      focusState.clear()
    }
  }

  BackHandler(enabled = keypadVisible) {
    keypadVisible = false
  }

  val liveBadge = stringResource(R.string.live_badge)
  val invalidFormatText = stringResource(R.string.live_room_invalid_format)
  val invalidRoomText = stringResource(R.string.live_room_invalid)

  Box(modifier = Modifier.fillMaxSize()) {
    Column(
      modifier = Modifier.fillMaxSize(),
      verticalArrangement = Arrangement.Top,
    ) {
      LiveTierHeader(
        state = viewState,
        onOpenKeypad = {
          roomInput = ""
          keypadError = ""
          keypadVisible = true
        },
      )

      when (viewState) {
        is LiveListState.Loading -> VideoGridSkeleton()
        is LiveListState.Empty -> FeedStatusScreen(
          message = stringResource(R.string.live_empty),
          actionLabel = stringResource(R.string.live_action_room_input),
          onAction = {
            roomInput = ""
            keypadError = ""
            keypadVisible = true
          },
        )
        is LiveListState.Failed -> {
          val failed = viewState as LiveListState.Failed
          FeedStatusScreen(
            message = stringResource(R.string.live_failed_with_message, failed.message),
            actionLabel = stringResource(R.string.live_action_retry),
            onAction = {
              focusState.clear()
              viewModel.retry()
            },
          )
        }
        is LiveListState.Success -> {
          val success = viewState as LiveListState.Success
          val videos = remember(success.rooms, liveBadge) {
            success.rooms.map { room -> room.toVideoSummary(liveBadge) }
          }
          AdaptiveVideoGrid(
            videos = videos,
            firstItemFocusRequester = firstItemFocusRequester,
            restoredFocusIndex = focusState.focusedVideoIndex,
            restoreFocusRequestKey = restoreFocusRequestKey,
            onRestoreFocusHandled = onRestoreFocusHandled,
            onFocusedIndexChange = { index, video ->
              focusState.focusedVideoIndex = index
              focusState.focusedVideoKey = video.liveFocusRestoreKey()
            },
            onLoadMore = {},
            onMoveLeftToNav = onMoveLeftToNav,
            onVideoSelected = onVideoSelected,
            cardMode = VideoCardMode.Live,
            keyFactory = { _, video -> video.bvid },
          )
        }
      }
    }

    if (keypadVisible) {
      LiveRoomKeypad(
        roomInput = roomInput,
        error = keypadError,
        validating = validating,
        onDigit = { digit ->
          if (roomInput.length < MaxRoomIdLength) {
            roomInput = roomInput + digit
            keypadError = ""
          }
        },
        onBackspace = {
          if (roomInput.isNotEmpty()) {
            roomInput = roomInput.substring(0, roomInput.length - 1)
            keypadError = ""
          }
        },
        onClear = {
          roomInput = ""
          keypadError = ""
        },
        onConfirm = {
          val roomId = roomInput.toLongOrNull()
          if (roomId == null || roomId <= 0L) {
            keypadError = invalidFormatText
            return@LiveRoomKeypad
          }
          validating = true
          keypadError = ""
          scope.launch {
            val result = runCatching { viewModel.validateRoom(roomId) }
            validating = false
            result.onSuccess {
              keypadVisible = false
              onVideoSelected(roomSummaryForManualEntry(roomId))
            }.onFailure {
              keypadError = invalidRoomText
            }
          }
        },
        onMoveLeftToNav = onMoveLeftToNav,
      )
    }
  }
}

@Composable
private fun LiveTierHeader(
  state: LiveListState,
  onOpenKeypad: () -> Unit,
) {
  val homeColors = LocalHomeColors.current
  val tierText = when (state) {
    is LiveListState.Success -> tierLabel(state.tier)
    is LiveListState.Empty -> tierLabel(state.tier)
    is LiveListState.Failed -> tierLabel(state.tier)
    LiveListState.Loading -> stringResource(R.string.live_tier_following)
  }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = BiliSizing.VideoGridHorizontalPadding)
      .padding(top = BiliSpacing.Sm, bottom = BiliSpacing.Sm),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
  ) {
    Text(
      text = tierText,
      color = homeColors.textSecondary,
      fontSize = BiliTypography.SectionTitle,
      fontWeight = FontWeight.Bold,
    )
    Spacer(modifier = Modifier.weight(1f))
    BiliFocusableSurface(
      scaleOnFocus = false,
      shape = RoundedCornerShape(BiliRadius.Pill),
      onClick = onOpenKeypad,
      modifier = Modifier.height(BiliSizing.SettingsChipHeight),
    ) {
      Box(
        modifier = Modifier.padding(horizontal = BiliSpacing.Lg, vertical = BiliSpacing.Sm),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = stringResource(R.string.live_action_room_input),
          color = homeColors.accent,
          fontSize = BiliTypography.BodySmall,
          fontWeight = FontWeight.Bold,
        )
      }
    }
  }
}

@Composable
private fun LiveRoomKeypad(
  roomInput: String,
  error: String,
  validating: Boolean,
  onDigit: (String) -> Unit,
  onBackspace: () -> Unit,
  onClear: () -> Unit,
  onConfirm: () -> Unit,
  onMoveLeftToNav: () -> Boolean,
) {
  val homeColors = LocalHomeColors.current

  Box(
    modifier = Modifier
      .fillMaxSize()
      .padding(BiliSpacing.Xl),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth(0.62f)
        .background(homeColors.glassSurfaceStrong, RoundedCornerShape(BiliRadius.Card))
        .padding(BiliSpacing.Xl),
      verticalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = stringResource(R.string.live_room_input_title),
        color = homeColors.textPrimary,
        fontSize = BiliTypography.SectionTitle,
        fontWeight = FontWeight.Bold,
      )
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(BiliSizing.SearchInputHeight)
          .background(homeColors.cardSurface, RoundedCornerShape(BiliRadius.Card))
          .padding(horizontal = BiliSpacing.Lg),
        contentAlignment = Alignment.CenterStart,
      ) {
        Text(
          text = roomInput.ifBlank { stringResource(R.string.live_room_input_hint) },
          color = if (roomInput.isBlank()) homeColors.textTertiary else homeColors.textPrimary,
          fontSize = BiliTypography.SearchInput,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
        )
      }

      KeypadRow(listOf("1", "2", "3"), onKey = onDigit, onMoveLeftToNav = onMoveLeftToNav)
      KeypadRow(listOf("4", "5", "6"), onKey = onDigit, onMoveLeftToNav = onMoveLeftToNav)
      KeypadRow(listOf("7", "8", "9"), onKey = onDigit, onMoveLeftToNav = onMoveLeftToNav)
      Row(
        horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
        modifier = Modifier.fillMaxWidth(),
      ) {
        KeypadButton(
          label = stringResource(R.string.live_room_backspace),
          modifier = Modifier
            .weight(1f)
            .height(BiliSizing.SearchKeyboardButtonHeight),
          onMoveLeft = onMoveLeftToNav,
          onClick = onBackspace,
        )
        KeypadButton(
          label = "0",
          modifier = Modifier
            .weight(1f)
            .height(BiliSizing.SearchKeyboardButtonHeight),
          onClick = { onDigit("0") },
        )
        KeypadButton(
          label = stringResource(R.string.live_room_clear),
          modifier = Modifier
            .weight(1f)
            .height(BiliSizing.SearchKeyboardButtonHeight),
          onClick = onClear,
        )
      }
      KeypadButton(
        label = if (validating) {
          stringResource(R.string.live_connecting)
        } else {
          stringResource(R.string.live_room_confirm)
        },
        modifier = Modifier
          .fillMaxWidth()
          .height(BiliSizing.SearchKeyboardButtonHeight),
        accent = true,
        onClick = onConfirm,
      )

      if (error.isNotBlank()) {
        Text(
          text = error,
          color = BiliColors.BiliPink,
          fontSize = BiliTypography.BodySmall,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun KeypadRow(
  keys: List<String>,
  onKey: (String) -> Unit,
  onMoveLeftToNav: () -> Boolean,
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
    modifier = Modifier.fillMaxWidth(),
  ) {
    keys.forEachIndexed { columnIndex, key ->
      KeypadButton(
        label = key,
        modifier = Modifier
          .weight(1f)
          .height(BiliSizing.SearchKeyboardButtonHeight),
        onMoveLeft = if (columnIndex == 0) onMoveLeftToNav else null,
        onClick = { onKey(key) },
      )
    }
  }
}

@Composable
private fun KeypadButton(
  label: String,
  modifier: Modifier = Modifier,
  accent: Boolean = false,
  onMoveLeft: (() -> Boolean)? = null,
  onClick: () -> Unit,
) {
  val homeColors = LocalHomeColors.current
  BiliFocusableSurface(
    scaleOnFocus = false,
    shape = RoundedCornerShape(BiliRadius.Card),
    onClick = onClick,
    modifier = modifier
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft && onMoveLeft != null) {
          onMoveLeft()
        } else {
          false
        }
      },
  ) {
    Box(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = label,
        color = if (accent) homeColors.accent else homeColors.textSecondary,
        fontSize = BiliTypography.Body,
        fontWeight = FontWeight.Bold,
      )
    }
  }
}

@Composable
private fun tierLabel(tier: LiveTier): String = when (tier) {
  LiveTier.Following -> stringResource(R.string.live_tier_following)
  LiveTier.Recommend -> stringResource(R.string.live_tier_recommend)
  LiveTier.RoomInput -> stringResource(R.string.live_tier_room_input)
}

private fun VideoSummary.liveFocusRestoreKey(): String {
  return bvid.ifBlank { "cid-$cid" }
}

private fun LiveRoomSummary.toVideoSummary(liveBadge: String): VideoSummary {
  return VideoSummary(
    bvid = "live-$roomId",
    title = title.ifBlank { anchorName },
    pic = cover,
    ownerName = anchorName,
    ownerFace = face,
    ownerMid = 0L,
    view = online.toInt(),
    danmaku = 0,
    duration = 0,
    pubdate = 0L,
    badge = liveBadge,
    cid = roomId,
    isLive = true,
    liveArea = areaName,
  )
}

private fun roomSummaryForManualEntry(roomId: Long): VideoSummary {
  return VideoSummary(
    bvid = "live-$roomId",
    title = "",
    pic = "",
    ownerName = "",
    ownerFace = "",
    ownerMid = 0L,
    view = -1,
    danmaku = 0,
    duration = 0,
    pubdate = 0L,
    badge = "",
    cid = roomId,
    isLive = true,
  )
}

private const val MaxRoomIdLength = 12
