package com.kirin.bilitv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kirin.bilitv.R
import com.kirin.bilitv.core.update.UpdateError
import com.kirin.bilitv.ui.focus.BiliFocusableSurface
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography
import com.kirin.bilitv.ui.theme.LocalHomeColors

/**
 * 内建更新面板：独立窗口（焦点与按键都在这里，不会穿透到后面的设置列表）。
 * 主按钮随阶段变化：检查 → 安装；下载中显示进度；失败显示分类文案与重试。
 */
@Composable
internal fun AppUpdateDialog(
  controller: AppUpdateController,
  onDismiss: () -> Unit,
) {
  val homeColors = LocalHomeColors.current
  val scope = rememberCoroutineScope()
  val primaryFocus = remember { FocusRequester() }
  val cardShape = RoundedCornerShape(BiliRadius.Panel)
  val stage = controller.stage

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
          .width(BiliSizing.SettingsUpdatePanelWidth)
          .clip(cardShape)
          .background(homeColors.cardSurface)
          .border(BiliFocus.RestingBorderWidth, homeColors.glassBorder, cardShape)
          .padding(BiliSpacing.Xl),
        verticalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.settings_update_title),
            color = homeColors.textPrimary,
            fontSize = BiliTypography.SectionTitle,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
          )
          Text(
            text = stringResource(R.string.settings_update_current, controller.currentVersionName),
            color = homeColors.textTertiary,
            fontSize = BiliTypography.BodySmall,
            maxLines = 1,
          )
        }

        Text(
          text = AppUpdateStatusText(controller),
          color = homeColors.textPrimary,
          fontSize = BiliTypography.Body,
          fontWeight = FontWeight.Bold,
        )

        if (controller.sourceReport.isNotBlank()) {
          Text(
            text = controller.sourceReport,
            color = homeColors.textTertiary,
            fontSize = BiliTypography.CardMeta,
            maxLines = 3,
          )
        }

        if (stage == AppUpdateStage.Downloading || stage == AppUpdateStage.Ready) {
          UpdateProgressBar(
            fraction = if (stage == AppUpdateStage.Ready) 1f else controller.progress / 100f,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        if (controller.remoteNotes.isNotBlank() &&
          (stage == AppUpdateStage.Downloading || stage == AppUpdateStage.Ready ||
            stage == AppUpdateStage.LauncherOpened || stage == AppUpdateStage.PermissionRequired ||
            stage == AppUpdateStage.SessionSubmitted)
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(BiliSpacing.Xs)) {
            Text(
              text = stringResource(R.string.settings_update_notes),
              color = homeColors.textSecondary,
              fontSize = BiliTypography.BodySmall,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = controller.remoteNotes,
              color = homeColors.textSecondary,
              fontSize = BiliTypography.BodySmall,
              maxLines = UpdateNotesMaxLines,
            )
          }
        }

        Text(
          text = stringResource(R.string.settings_update_hint),
          color = homeColors.textTertiary,
          fontSize = BiliTypography.CardMeta,
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(top = BiliSpacing.Sm),
          horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md, Alignment.CenterHorizontally),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          UpdateActionButton(
            text = AppUpdatePrimaryLabel(controller),
            enabled = !controller.isBusy || stage == AppUpdateStage.Downloading,
            modifier = Modifier
              .width(BiliSizing.SettingsUpdateButtonWidth)
              .focusRequester(primaryFocus),
            onClick = {
              when {
                controller.canInstall -> controller.install(scope)
                stage == AppUpdateStage.UpToDate ||
                  stage == AppUpdateStage.UnsupportedBySdk ||
                  stage == AppUpdateStage.Available ||
                  stage == AppUpdateStage.Idle -> controller.check(scope)
                stage == AppUpdateStage.Error -> controller.check(scope)
                else -> Unit
              }
            },
          )
          UpdateActionButton(
            text = stringResource(R.string.settings_update_close),
            enabled = true,
            modifier = Modifier.width(BiliSizing.SettingsUpdateButtonWidth),
            onClick = {
              controller.cancel()
              onDismiss()
            },
          )
        }
      }
    }
  }

  LaunchedEffect(Unit) {
    // 打开面板即直接发起一次检查：遥控器只需要按一次「检查更新」进入。
    if (controller.stage == AppUpdateStage.Idle) controller.check(scope)
    primaryFocus.requestFocus()
  }
}

@Composable
private fun AppUpdateStatusText(controller: AppUpdateController): String {
  return when (controller.stage) {
    AppUpdateStage.Idle -> stringResource(R.string.settings_update_checking)
    AppUpdateStage.Checking -> stringResource(R.string.settings_update_checking)
    AppUpdateStage.UpToDate ->
      stringResource(R.string.settings_update_up_to_date, controller.currentVersionName)
    AppUpdateStage.UnsupportedBySdk ->
      stringResource(R.string.settings_update_unsupported, controller.currentVersionName)
    AppUpdateStage.Available ->
      stringResource(R.string.settings_update_found, controller.remoteVersionName, updateSizeText(controller))
    AppUpdateStage.Downloading -> stringResource(
      R.string.settings_update_downloading,
      controller.remoteVersionName,
      controller.progress,
    )
    AppUpdateStage.Ready ->
      stringResource(R.string.settings_update_ready, controller.remoteVersionName)
    AppUpdateStage.Installing -> stringResource(R.string.settings_update_validating)
    AppUpdateStage.LauncherOpened -> stringResource(R.string.settings_update_launcher_opened)
    AppUpdateStage.SessionSubmitted -> stringResource(R.string.settings_update_session_submitted)
    AppUpdateStage.PermissionRequired -> stringResource(R.string.settings_update_permission)
    AppUpdateStage.Error -> stringResource(
      when (controller.error) {
        UpdateError.Network -> R.string.settings_update_error_network
        UpdateError.Http -> R.string.settings_update_error_http
        UpdateError.Checksum -> R.string.settings_update_error_checksum
        UpdateError.Metadata -> R.string.settings_update_error_metadata
        UpdateError.Package -> R.string.settings_update_error_package
        UpdateError.Installer, null -> R.string.settings_update_error_installer
      },
    )
  }
}

@Composable
private fun AppUpdatePrimaryLabel(controller: AppUpdateController): String {
  return when (controller.stage) {
    AppUpdateStage.Checking -> stringResource(R.string.settings_update_short_checking)
    AppUpdateStage.Downloading -> stringResource(R.string.settings_update_short_downloading)
    AppUpdateStage.Installing -> stringResource(R.string.settings_update_short_validating)
    AppUpdateStage.SessionSubmitted -> stringResource(R.string.settings_update_short_submitted)
    AppUpdateStage.Ready,
    AppUpdateStage.LauncherOpened,
    AppUpdateStage.PermissionRequired -> stringResource(R.string.settings_update_install)
    AppUpdateStage.Error -> stringResource(R.string.settings_update_retry)
    else -> stringResource(R.string.settings_update_check)
  }
}

@Composable
private fun updateSizeText(controller: AppUpdateController): String {
  val megabytes = controller.remoteSizeBytes / (1024f * 1024f)
  return "%.1f MB".format(megabytes)
}

@Composable
private fun UpdateProgressBar(
  fraction: Float,
  modifier: Modifier = Modifier,
) {
  val homeColors = LocalHomeColors.current
  val barShape = RoundedCornerShape(BiliRadius.Pill)
  Box(
    modifier = modifier
      .height(BiliSizing.SettingsUpdateProgressHeight)
      .clip(barShape)
      .background(BiliColors.ProgressTrack),
  ) {
    Box(
      modifier = Modifier
        .fillMaxHeight()
        .fillMaxWidth(fraction.coerceIn(0f, 1f))
        .clip(barShape)
        .background(homeColors.accent),
    )
  }
}

@Composable
private fun UpdateActionButton(
  text: String,
  enabled: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  val homeColors = LocalHomeColors.current
  val shape = RoundedCornerShape(BiliRadius.Card)
  BiliFocusableSurface(
    scaleOnFocus = false,
    shadowOnFocus = false,
    shape = shape,
    onClick = { if (enabled) onClick() },
    modifier = modifier.height(BiliSizing.SettingsUpdateButtonHeight),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .clip(shape),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = text,
        color = if (enabled) homeColors.textPrimary else homeColors.textTertiary,
        fontSize = BiliTypography.BodySmall,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        textAlign = TextAlign.Center,
      )
    }
  }
}

private const val UpdateNotesMaxLines = 4
