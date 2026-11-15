package com.kirin.bilitv.ui.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.kirin.bilitv.R
import com.kirin.bilitv.ui.theme.BiliColors
import com.kirin.bilitv.ui.theme.BiliFocus
import com.kirin.bilitv.ui.theme.BiliRadius
import com.kirin.bilitv.ui.theme.BiliSizing
import com.kirin.bilitv.ui.theme.BiliSpacing
import com.kirin.bilitv.ui.theme.BiliTypography

/** 房间号键盘格子：0..8 数字，9 退格，10 数字 0，11 清空，12 进入。 */
internal const val KeypadConfirm = 12
private const val KeypadBackspace = 9
private const val KeypadZero = 10
private const val KeypadClear = 11
private const val KeypadCellCount = 13
private const val KeypadColumns = 3

private val KeypadDigits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9")

internal fun moveKeypadCell(current: Int, right: Boolean): Int {
  val cell = current.coerceIn(0, KeypadCellCount - 1)
  if (cell == KeypadConfirm) return cell
  val row = cell / KeypadColumns
  val column = cell % KeypadColumns
  val nextColumn = if (right) column + 1 else column - 1
  if (nextColumn !in 0 until KeypadColumns) return cell
  return row * KeypadColumns + nextColumn
}

internal fun moveKeypadCellVertically(current: Int, up: Boolean): Int {
  val cell = current.coerceIn(0, KeypadCellCount - 1)
  if (cell == KeypadConfirm) return if (up) KeypadBackspace else cell
  val row = cell / KeypadColumns
  val column = cell % KeypadColumns
  return if (up) {
    if (row == 0) cell else (row - 1) * KeypadColumns + column
  } else {
    if (row == KeypadColumns) KeypadConfirm else (row + 1) * KeypadColumns + column
  }
}

internal fun activateKeypadCell(
  cell: Int,
  onDigit: (String) -> Unit,
  onBackspace: () -> Unit,
  onClear: () -> Unit,
  onConfirm: () -> Unit,
) {
  when {
    cell in 0..8 -> onDigit(KeypadDigits[cell])
    cell == KeypadBackspace -> onBackspace()
    cell == KeypadZero -> onDigit("0")
    cell == KeypadClear -> onClear()
    cell == KeypadConfirm -> onConfirm()
  }
}

/**
 * 直播页右上角「输入房间号」兜底面板。
 * 键盘本身不抢焦点：按键由直播页容器转成格子选择（见 [moveKeypadCell]），
 * 这样遥控器不会在面板和背景列表之间乱跳。
 */
@Composable
internal fun LiveRoomKeypad(
  roomInput: String,
  error: String,
  validating: Boolean,
  selectedCell: Int,
) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(BiliColors.OverlayScrim, RoundedCornerShape(BiliRadius.None)),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier
        .width(BiliSizing.SearchKeyboardPanelWidth)
        .background(BiliColors.PlayerPanel, RoundedCornerShape(BiliRadius.Panel))
        .padding(BiliSpacing.Xl),
      verticalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
    ) {
      Text(
        text = stringResource(R.string.live_room_input_title),
        color = BiliColors.TextPrimary,
        fontSize = BiliTypography.PlayerPanelTitle,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = roomInput.ifBlank { stringResource(R.string.live_room_input_hint) },
        color = if (roomInput.isBlank()) BiliColors.TextTertiary else BiliColors.TextPrimary,
        fontSize = BiliTypography.SearchInput,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
          .fillMaxWidth()
          .background(BiliColors.Surface, RoundedCornerShape(BiliRadius.Card))
          .padding(horizontal = BiliSpacing.Md, vertical = BiliSpacing.Sm),
      )
      if (error.isNotBlank()) {
        Text(
          text = error,
          color = BiliColors.BiliPink,
          fontSize = BiliTypography.BodySmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      KeypadRow(
        cells = listOf(0, 1, 2),
        labels = KeypadDigits.subList(0, 3),
        selectedCell = selectedCell,
        enabled = !validating,
      )
      KeypadRow(
        cells = listOf(3, 4, 5),
        labels = KeypadDigits.subList(3, 6),
        selectedCell = selectedCell,
        enabled = !validating,
      )
      KeypadRow(
        cells = listOf(6, 7, 8),
        labels = KeypadDigits.subList(6, 9),
        selectedCell = selectedCell,
        enabled = !validating,
      )
      KeypadRow(
        cells = listOf(KeypadBackspace, KeypadZero, KeypadClear),
        labels = listOf(
          stringResource(R.string.live_room_backspace),
          "0",
          stringResource(R.string.live_room_clear),
        ),
        selectedCell = selectedCell,
        enabled = !validating,
      )
      KeypadButton(
        label = if (validating) {
          stringResource(R.string.live_loading)
        } else {
          stringResource(R.string.live_room_confirm)
        },
        selected = selectedCell == KeypadConfirm,
        modifier = Modifier
          .fillMaxWidth()
          .height(BiliSizing.SearchKeyboardButtonHeight),
      )
      Spacer(modifier = Modifier.height(BiliSpacing.Xxs))
    }
  }
}

@Composable
private fun KeypadRow(
  cells: List<Int>,
  labels: List<String>,
  selectedCell: Int,
  enabled: Boolean,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(BiliSpacing.Md),
  ) {
    cells.forEachIndexed { index, cell ->
      KeypadButton(
        label = labels[index],
        selected = selectedCell == cell,
        enabled = enabled,
        modifier = Modifier
          .weight(1f)
          .height(BiliSizing.SearchKeyboardButtonHeight),
      )
    }
  }
}

@Composable
private fun KeypadButton(
  label: String,
  selected: Boolean,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val surface = if (selected) BiliColors.SurfaceSelected else BiliColors.SurfaceElevated
  Box(
    modifier = modifier
      .background(surface, RoundedCornerShape(BiliRadius.Card))
      .border(
        BorderStroke(
          if (selected) BiliFocus.BorderWidth else BiliFocus.RestingBorderWidth,
          if (selected) BiliColors.BiliPink else BiliColors.PlayerPanelDivider,
        ),
        RoundedCornerShape(BiliRadius.Card),
      ),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = if (enabled) BiliColors.TextPrimary else BiliColors.TextTertiary,
      fontSize = BiliTypography.Body,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      textAlign = TextAlign.Center,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
