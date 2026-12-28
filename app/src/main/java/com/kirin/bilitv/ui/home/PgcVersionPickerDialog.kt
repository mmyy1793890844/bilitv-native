package com.kirin.bilitv.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.pgc.PgcEpisode
import com.kirin.bilitv.core.pgc.PgcSeasonDetail
import com.kirin.bilitv.ui.focus.BiliFocusableSurface
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors

/** 打开 PGC 影片时等待用户选版本的临时状态（只有离开弹窗/选中版本才会清空）。 */
internal data class PgcVersionPickerState(
  val sourceVideo: VideoSummary,
  val season: PgcSeasonDetail,
  val initialEpisodeId: Long = 0L,
  // 历史记录里可能只知道上次播放的 cid（oid 是 season_id），用它定位到当时看的版本。
  val initialCid: Long = 0L,
  val forceStartPosition: Boolean = false,
)

/**
 * 2026-12-27：电影多版本选择弹窗。
 * 例：《头脑特工队》同一季下有 ep809027「原版」与 ep809028「中文」，在这里选完再走原有播放链路。
 */
@Composable
internal fun PgcVersionPickerDialog(
  state: PgcVersionPickerState,
  onDismiss: () -> Unit,
  onSelect: (PgcEpisode) -> Unit,
) {
  val homeColors = LocalHomeColors.current
  val cardShape = RoundedCornerShape(BiliRadius.Panel)
  val episodes = state.season.episodes
  val initialIndex = remember(state) {
    episodes.indexOfFirst { episode -> episode.epId == state.initialEpisodeId }
      .takeIf { it >= 0 }
      ?: episodes.indexOfFirst { episode -> state.initialCid > 0L && episode.cid == state.initialCid }
        .takeIf { it >= 0 }
      ?: 0
  }
  val optionFocusRequesters = remember(state) {
    List(episodes.size) { FocusRequester() }
  }
  val seasonTitle = state.season.title.ifBlank { state.sourceVideo.title }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(BiliColors.OverlayScrim),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        modifier = Modifier
          .width(BiliSizing.PgcVersionPanelWidth)
          .clip(cardShape)
          .background(homeColors.cardSurface)
          .border(BiliFocus.RestingBorderWidth, homeColors.glassBorder, cardShape)
          .padding(BiliSpacing.Xl),
        verticalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
      ) {
        Text(
          text = stringResource(R.string.pgc_version_picker_title),
          color = homeColors.textPrimary,
          fontSize = BiliTypography.SectionTitle,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = seasonTitle,
          color = homeColors.textPrimary,
          fontSize = BiliTypography.Body,
          fontWeight = FontWeight.Bold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = stringResource(R.string.pgc_version_picker_hint),
          color = homeColors.textSecondary,
          fontSize = BiliTypography.BodySmall,
        )
        Column(
          verticalArrangement = Arrangement.spacedBy(BiliSpacing.Sm),
        ) {
          episodes.forEachIndexed { index, episode ->
            BiliFocusableSurface(
              scaleOnFocus = false,
              shadowOnFocus = false,
              shape = RoundedCornerShape(BiliRadius.Card),
              onClick = { onSelect(episode) },
              modifier = Modifier
                .fillMaxWidth()
                .height(BiliSizing.PgcVersionOptionHeight)
                .focusRequester(optionFocusRequesters[index]),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxSize()
                  .padding(horizontal = BiliSpacing.Lg),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = episode.title.ifBlank {
                    stringResource(R.string.pgc_version_fallback, index + 1)
                  },
                  color = homeColors.textPrimary,
                  fontSize = BiliTypography.Body,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
        Text(
          text = stringResource(R.string.pgc_version_picker_cancel_hint),
          color = homeColors.textTertiary,
          fontSize = BiliTypography.CardMeta,
        )
      }
    }
  }

  LaunchedEffect(state) {
    // Dialog 内容在独立窗口里组合，焦点节点可能晚于父层 effect 挂上，逐帧重试几次更稳。
    repeat(4) {
      withFrameNanos { }
      val focused = runCatching {
        optionFocusRequesters.getOrNull(initialIndex)?.requestFocus()
      }.isSuccess
      if (focused) return@LaunchedEffect
    }
  }
}