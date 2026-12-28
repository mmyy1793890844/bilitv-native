package com.kirin.bilitv.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.pgc.PgcSeasonCard
import com.kirin.bilitv.ui.home.V3BadgePill
import com.kirin.bilitv.ui.home.V3Chip
import com.kirin.bilitv.ui.home.V3Cover
import com.kirin.bilitv.ui.home.V3FocusSurface
import com.kirin.bilitv.ui.home.V3Panel
import com.kirin.bilitv.ui.home.V3PillButton
import com.kirin.bilitv.ui.home.v3FormatDuration
import com.kirin.bilitv.ui.theme.V3Colors

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun V3SearchHome(
  viewState: SearchViewState,
  firstItemFocusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onOpenKeyboard: () -> Unit,
  onClearText: () -> Unit,
  onSearch: (String) -> Unit,
  onChipClick: (String) -> Unit,
  onRemoveHistory: (String) -> Unit,
  onClearHistory: () -> Unit,
  onOpenPgc: (PgcSeasonCard) -> Unit,
  restoreFocusRequested: Boolean = false,
  onRestoreFocusHandled: () -> Unit = {},
) {
  // V3 交互修正：搜索框按 DOWN 直达第一条历史/热搜，不再先落到「清空记录」。
  val firstChipFocusRequester = remember { FocusRequester() }
  val coroutineScope = rememberCoroutineScope()
  var searchBoxFocused by remember { mutableStateOf(false) }

  // 搜索框节点在返回搜索首页/清空文本后的同一帧可能还没挂好；逐帧重试直到真正拿到焦点，
  // 避免焦点掉到侧栏后被下一次方向键误触发换页。
  suspend fun restoreSearchBoxFocus() {
    var attempts = 0
    while (!searchBoxFocused && attempts < 12) {
      withFrameNanos { }
      runCatching { firstItemFocusRequester.requestFocus() }
      attempts += 1
    }
  }

  LaunchedEffect(restoreFocusRequested) {
    if (restoreFocusRequested) {
      restoreSearchBoxFocus()
      onRestoreFocusHandled()
    }
  }
  Column(
    modifier = Modifier
      .fillMaxSize()
      // 顶部时钟安全带放在滚动容器外侧：页面滚动时搜索栏被裁剪在安全带下方，不会顶到全局时钟。
      .padding(top = 34.dp)
      .verticalScroll(rememberScrollState()),
  ) {
    Spacer(Modifier.height(4.dp))

    // 搜索框 + 清空 / 搜索
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      V3FocusSurface(
        modifier = Modifier
          .weight(1f)
          .height(36.dp)
          .focusRequester(firstItemFocusRequester)
          .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) {
              when (event.key) {
                Key.DirectionUp -> true
                Key.DirectionLeft -> onMoveLeftToNav()
                Key.DirectionDown -> {
                  if (viewState.searchHistory.isNotEmpty() || viewState.hotSearchTerms.isNotEmpty()) {
                    runCatching { firstChipFocusRequester.requestFocus() }
                    true
                  } else {
                    false
                  }
                }
                else -> false
              }
            } else {
              false
            }
          },
        shape = RoundedCornerShape(11.dp),
        restingBg = V3Colors.Panel,
        focusedBg = Color(0xF22A1B2C),
        restingBorderColor = Color(0x38FFFFFF),
        focusedBorderColor = V3Colors.Pink,
        focusedScale = 1.01f,
        onFocusChanged = { searchBoxFocused = it },
        onClick = onOpenKeyboard,
      ) {
        Row(
          modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 11.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_nav_search),
            contentDescription = null,
            tint = Color(0xFFC6A4B4),
            modifier = Modifier.size(13.dp),
          )
          Text(
            text = viewState.searchText.ifBlank { "输入片名、UP 主或关键词…" },
            color = if (viewState.searchText.isBlank()) Color(0x59FFFFFF) else V3Colors.TextPrimary,
            fontSize = 10.5.sp,
            fontWeight = if (viewState.searchText.isBlank()) FontWeight.Normal else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      if (viewState.searchText.isNotBlank()) {
        V3PillButton(
          text = "清空",
          onClick = {
            onClearText()
            // 「清空」按钮在文本清空后会消失，焦点必须交回搜索框，不能掉到侧栏。
            coroutineScope.launch {
              restoreSearchBoxFocus()
            }
          },
          modifier = Modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) true else false
          },
          small = true,
        )
      }
      V3PillButton(
        text = "搜索",
        onClick = {
          if (viewState.searchText.isBlank()) onOpenKeyboard() else onSearch(viewState.searchText)
        },
        modifier = Modifier.onPreviewKeyEvent { event ->
          if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) true else false
        },
        primary = true,
        small = true,
      )
    }
    Spacer(Modifier.height(10.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
      // 左列：搜索历史 + 热门搜索 + 屏幕键盘
      Column(
        modifier = Modifier.weight(1.08f),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        V3Panel(modifier = Modifier.fillMaxWidth()) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = "搜索历史",
              color = V3Colors.TextPrimary,
              fontSize = 10.5.sp,
              fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.weight(1f))
            if (viewState.searchHistory.isNotEmpty()) {
              Text(
                text = "共 ${viewState.searchHistory.size} 条 · 最多保留 30 条自动轮换",
                color = V3Colors.TextTertiary,
                fontSize = 8.sp,
              )
            }
          }
          Spacer(Modifier.height(6.dp))
          if (viewState.searchHistory.isEmpty()) {
            Text(
              text = "还没有搜索记录，点「屏幕键盘」输入片名开始找片",
              color = V3Colors.TextTertiary,
              fontSize = 8.5.sp,
            )
          } else {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(5.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              viewState.searchHistory.forEachIndexed { index, query ->
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                  V3Chip(
                    text = query,
                    modifier = Modifier
                      .then(if (index == 0) Modifier.focusRequester(firstChipFocusRequester) else Modifier)
                      .onPreviewKeyEvent { event ->
                        // 历史 chip 按 UP 一律回到搜索框，避免误触已移走的危险按钮。
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                          runCatching { firstItemFocusRequester.requestFocus() }
                          true
                        } else {
                          false
                        }
                      },
                    selected = query == viewState.searchText,
                    leading = {
                      Icon(
                        painter = painterResource(R.drawable.ic_nav_history),
                        contentDescription = null,
                        tint = Color(0xFFC7A6B5),
                        modifier = Modifier.size(9.dp),
                      )
                    },
                    onClick = { onChipClick(query) },
                  )
                  // 单条删除键：× 紧跟在历史词条右侧，避免只能整页清空。
                  V3FocusSurface(
                    modifier = Modifier
                      .size(18.dp)
                      .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                          runCatching { firstItemFocusRequester.requestFocus() }
                          true
                        } else {
                          false
                        }
                      },
                    shape = RoundedCornerShape(999.dp),
                    restingBg = Color(0x18FFFFFF),
                    focusedBg = Color(0x66FB7299),
                    restingBorderColor = Color(0x22FFFFFF),
                    focusedBorderColor = V3Colors.Pink,
                    focusedBorderWidth = 1.5f,
                    focusedScale = 1.08f,
                    onClick = { onRemoveHistory(query) },
                  ) {
                    Text(
                      text = "×",
                      color = V3Colors.TextSecondary,
                      fontSize = 8.5.sp,
                      fontWeight = FontWeight.Bold,
                    )
                  }
                }
              }
            }
          }
        }

        V3Panel(modifier = Modifier.fillMaxWidth()) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = "热门搜索",
              color = V3Colors.TextPrimary,
              fontSize = 10.5.sp,
              fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.weight(1f))
            Text(
              text = "B 站实时热搜 · 点词条直接搜",
              color = V3Colors.TextTertiary,
              fontSize = 8.sp,
            )
          }
          Spacer(Modifier.height(6.dp))
          if (viewState.hotSearchTerms.isEmpty()) {
            Text(
              text = "正在获取 B 站实时热门搜索…",
              color = V3Colors.TextTertiary,
              fontSize = 8.5.sp,
            )
          } else {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              viewState.hotSearchTerms.forEachIndexed { index, term ->
                V3Chip(
                  text = term,
                  modifier = Modifier
                    .then(
                      if (index == 0 && viewState.searchHistory.isEmpty()) {
                        Modifier.focusRequester(firstChipFocusRequester)
                      } else {
                        Modifier
                      },
                    )
                    .onPreviewKeyEvent { event ->
                      // 热搜 chip 按 UP 回到搜索框，不应跳到侧栏「推荐」。
                      if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
                        runCatching { firstItemFocusRequester.requestFocus() }
                        true
                      } else {
                        false
                      }
                    },
                  onClick = { onChipClick(term) },
                )
              }
            }
          }
          Spacer(Modifier.height(9.dp))
          V3FocusSurface(
            modifier = Modifier
              .fillMaxWidth()
              .height(30.dp)
              .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                  onMoveLeftToNav()
                } else {
                  false
                }
              },
            shape = RoundedCornerShape(9.dp),
            restingBg = Color(0x0CFFFFFF),
            focusedBg = Color(0x24FB7299),
            restingBorderColor = Color(0x33FFFFFF),
            focusedBorderColor = V3Colors.Pink,
            focusedScale = 1.01f,
            onClick = onOpenKeyboard,
          ) {
            Row(
              modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(text = "⌨", color = Color(0xFFFFA6C3), fontSize = 11.sp)
              Text(
                text = "屏幕键盘",
                color = Color(0xFFE9DFE6),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = "按需调出 · 不占半屏",
                color = V3Colors.TextTertiary,
                fontSize = 7.5.sp,
              )
            }
          }
        }
        // 清空搜索记录移到左列最底部：不能从历史 chip 一按 UP 就误触清空。
        if (viewState.searchHistory.isNotEmpty()) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
          ) {
            V3PillButton(
              text = "清空搜索记录",
              onClick = onClearHistory,
              modifier = Modifier.onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) true else false
              },
              small = true,
            )
          }
        }
      }

      // 右列：热门影视 · 官方正片
      V3Panel(modifier = Modifier.weight(0.92f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "热门影视 · 官方正片",
            color = V3Colors.TextPrimary,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.ExtraBold,
          )
          Spacer(Modifier.weight(1f))
          Text(
            text = "点卡片直接选版本播放",
            color = V3Colors.TextTertiary,
            fontSize = 8.sp,
          )
        }
        Spacer(Modifier.height(7.dp))
        if (viewState.hotMovies.isEmpty()) {
          Text(
            text = "正在加载热门影视…",
            color = V3Colors.TextTertiary,
            fontSize = 8.5.sp,
          )
        } else {
          val movieRows = viewState.hotMovies.chunked(2)
          Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            movieRows.forEachIndexed { rowIndex, rowItems ->
              val isLastRow = rowIndex == movieRows.lastIndex
              Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                rowItems.forEachIndexed { col, card ->
                  V3HotMovieCard(
                    card = card,
                    modifier = Modifier.weight(1f),
                    onLeftEdge = if (col == 0) onMoveLeftToNav else null,
                    onBottomEdge = if (isLastRow) ({ true }) else null,
                    onClick = { onOpenPgc(card) },
                  )
                }
                if (rowItems.size == 1) {
                  Spacer(Modifier.weight(1f))
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun V3HotMovieCard(
  card: PgcSeasonCard,
  modifier: Modifier = Modifier,
  onLeftEdge: (() -> Boolean)?,
  onBottomEdge: (() -> Boolean)? = null,
  onClick: () -> Unit,
) {
  V3FocusSurface(
    modifier = modifier
      .height(58.dp)
      .then(
        if (onLeftEdge != null || onBottomEdge != null) {
          Modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) {
              when (event.key) {
                Key.DirectionLeft -> onLeftEdge?.invoke() ?: false
                Key.DirectionDown -> onBottomEdge?.invoke() ?: false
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
    restingBg = Color(0x0AFFFFFF),
    focusedBg = Color(0x28FB7299),
    restingBorderColor = Color(0x16FFFFFF),
    focusedBorderColor = V3Colors.Pink,
    focusedScale = 1.03f,
    onClick = onClick,
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      V3Cover(
        url = card.cover,
        modifier = Modifier
          .width(38.dp)
          .height(50.dp)
          .clip(RoundedCornerShape(7.dp)),
        widthPx = 200,
        heightPx = 266,
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = card.title,
          color = V3Colors.TextPrimary,
          fontSize = 9.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
          text = listOfNotNull(
            pgcScoreText(card).takeIf { it.isNotBlank() },
            pgcTypeLabel(card.seasonType),
            card.indexShow.takeIf { it.isNotBlank() },
          ).joinToString(" · "),
          color = V3Colors.TextTertiary,
          fontSize = 7.5.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        Box(
          modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0x29FB7299))
            .border(1.dp, Color(0x40FB7299), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
        ) {
          Text(
            text = "官方正片",
            color = Color(0xFFFFA6C3),
            fontSize = 6.5.sp,
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }
  }
}

/** V3 屏幕键盘弹层：按需调出，6 列字母数字键 + 清空 / 后退 / 搜索。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun V3SearchKeyboardModal(
  searchText: String,
  suggestions: List<String>,
  onKey: (String) -> Unit,
  onSuggestionClick: (String) -> Unit,
  onClear: () -> Unit,
  onBackspace: () -> Unit,
  onSearch: () -> Unit,
  onClose: () -> Unit,
) {
  val firstKeyRequester = remember { FocusRequester() }
  val keys = remember { "ABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890".map { it.toString() } }
  LaunchedEffect(Unit) {
    withFrameNanos { }
    runCatching { firstKeyRequester.requestFocus() }
  }
  // 用 Dialog 独立窗口承载弹层：焦点锁在键盘里，左右不会跑到背后的侧栏；
// 返回键走 onDismissRequest，与壳层返回语义一致（关闭键盘回搜索首页）。
  Dialog(
    onDismissRequest = onClose,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      decorFitsSystemWindows = false,
    ),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Color(0xB8050308)),
      contentAlignment = Alignment.BottomCenter,
    ) {
    Column(
      modifier = Modifier
        .padding(bottom = 8.dp)
        .width(820.dp)
        .clip(RoundedCornerShape(22.dp))
        .background(
          Brush.verticalGradient(listOf(Color(0xFC261828), Color(0xFE140D18))),
        )
        .border(1.dp, Color(0x3AFFFFFF), RoundedCornerShape(22.dp))
        .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "搜索输入",
            color = Color(0xFFFFA4C1),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
          )
          Text(
            text = "屏幕键盘",
            color = V3Colors.TextPrimary,
            fontSize = 20.sp,
            lineHeight = 23.sp,
            fontWeight = FontWeight.ExtraBold,
          )
        }
        V3KeyboardActionButton(
          text = "关闭",
          onClick = onClose,
          modifier = Modifier.width(92.dp),
        )
      }
      Spacer(Modifier.height(8.dp))
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(40.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(Color(0x14FFFFFF))
          .border(1.5.dp, Color(0x80FB7299), RoundedCornerShape(12.dp))
          .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
      ) {
        Text(
          text = searchText.ifBlank { "输入关键词…" },
          color = if (searchText.isBlank()) Color(0x66FFFFFF) else Color.White,
          fontSize = 16.sp,
          fontWeight = if (searchText.isBlank()) FontWeight.Normal else FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(Modifier.height(8.dp))
      if (suggestions.isNotEmpty()) {
        // TV 遥控器只能输入拼音字母，这里把 B 站联想词接回来：按确认直接搜中文结果。
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "联想词",
            color = V3Colors.TextTertiary,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
          )
          suggestions.take(4).forEach { suggestion ->
            V3KeyboardSuggestionChip(
              text = suggestion,
              onClick = { onSuggestionClick(suggestion) },
              modifier = Modifier.weight(1f, fill = false),
            )
          }
        }
        Spacer(Modifier.height(8.dp))
      }
      Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        keys.chunked(6).forEachIndexed { rowIndex, rowKeys ->
          Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            rowKeys.forEachIndexed { colIndex, key ->
              val requesterModifier = if (rowIndex == 0 && colIndex == 0) {
                Modifier.focusRequester(firstKeyRequester)
              } else {
                Modifier
              }
              V3FocusSurface(
                modifier = requesterModifier
                  .weight(1f)
                  .height(42.dp),
                shape = RoundedCornerShape(10.dp),
                restingBg = Color(0x12FFFFFF),
                focusedBg = Color(0x52FB7299),
                restingBorderColor = Color(0x2EFFFFFF),
                focusedBorderColor = V3Colors.Pink,
                restingBorderWidth = 1.5f,
                focusedBorderWidth = 2.5f,
                focusedScale = 1.035f,
                onClick = { onKey(key) },
              ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                  Text(
                    text = key,
                    color = Color(0xFFF8F1F6),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                  )
                }
              }
            }
          }
        }
      }
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        V3KeyboardActionButton(text = "清空", onClick = onClear, modifier = Modifier.weight(1f))
        V3KeyboardActionButton(text = "后退", onClick = onBackspace, modifier = Modifier.weight(1f))
        V3KeyboardActionButton(text = "搜索", onClick = onSearch, primary = true, modifier = Modifier.weight(1.4f))
      }
      Spacer(Modifier.height(6.dp))
      Text(
        text = "遥控器：方向键选键 · 确认输入 · 返回关闭",
        color = Color(0x8AFFFFFF),
        fontSize = 11.sp,
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
  }
}

/** 屏幕键盘专用大按钮：V3 粉边焦点 + 深色玻璃底，最小 40dp（80px）高，远看也清楚。 */
@Composable
private fun V3KeyboardActionButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  primary: Boolean = false,
) {
  val shape = RoundedCornerShape(11.dp)
  V3FocusSurface(
    modifier = modifier.height(40.dp),
    shape = shape,
    restingBg = if (primary) Color.Transparent else Color(0x1FFFFFFF),
    focusedBg = if (primary) Color.Transparent else Color(0x4DFB7299),
    restingBorderColor = if (primary) Color.Transparent else Color(0x38FFFFFF),
    focusedBorderColor = if (primary) Color(0xFFFFD6E2) else V3Colors.Pink,
    restingBorderWidth = 1.5f,
    focusedBorderWidth = 2.5f,
    focusedScale = 1.03f,
    onClick = onClick,
  ) {
    if (primary) {
      Box(
        modifier = Modifier
          .matchParentSize()
          .background(Brush.linearGradient(listOf(Color(0xFFFF8EB2), V3Colors.Pink)), shape),
      )
    }
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 12.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = text,
        color = if (primary) Color(0xFF2A0B15) else V3Colors.TextPrimary,
        fontSize = 14.sp,
        fontWeight = if (primary) FontWeight.ExtraBold else FontWeight.Bold,
        maxLines = 1,
      )
    }
  }
}

/** 键盘联想词大胶囊：字号/点击高度都比普通 V3Chip 大一档，4 个词保持单行不撑高弹层。 */
@Composable
private fun V3KeyboardSuggestionChip(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  V3FocusSurface(
    modifier = modifier.height(32.dp),
    shape = RoundedCornerShape(9.dp),
    restingBg = Color(0x1FFFFFFF),
    focusedBg = Color(0x4DFB7299),
    restingBorderColor = Color(0x2EFFFFFF),
    focusedBorderColor = V3Colors.Pink,
    restingBorderWidth = 1.5f,
    focusedBorderWidth = 2.5f,
    focusedScale = 1.03f,
    onClick = onClick,
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 12.dp),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = text,
        color = Color(0xFFFFD3E1),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** V3 搜索结果页：官方影视置顶 + UP 主视频分栏，保留排序与分页。 */
@Composable
internal fun V3SearchResults(
  query: String,
  viewState: SearchViewState,
  focusState: SearchFocusState,
  firstResultFocusRequester: FocusRequester,
  restoreFocusRequestKey: Int,
  onRestoreFocusHandled: (Int) -> Unit,
  onMoveLeftToNav: () -> Boolean,
  onEditQuery: () -> Unit,
  onVideoSelected: (VideoSummary) -> Unit,
  onOpenPgc: (PgcSeasonCard) -> Unit,
  onSelectOrder: (String) -> Unit,
  onLoadMore: () -> Unit,
  onRetry: () -> Unit,
) {
  val focusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
  val loadMoreRequester = remember { FocusRequester() }
  fun requesterFor(key: String): FocusRequester = focusRequesters.getOrPut(key) { FocusRequester() }
  var handledRestoreKey by remember { mutableIntStateOf(0) }
  var awaitingLoadMoreFocus by remember { mutableStateOf(false) }
  var loadMoreBaseSize by remember { mutableIntStateOf(0) }
  val pgcResults = viewState.pgcResults
  val ugcState = viewState.resultState
  val ugcVideos = (ugcState as? SearchResultState.Success)?.videos.orEmpty()
  val hasAnyResult = pgcResults.isNotEmpty() || ugcVideos.isNotEmpty()
  val loadingResults = !hasAnyResult && (viewState.pgcResultsLoading || ugcState is SearchResultState.Loading)
  val showEmptyFocusTarget = !hasAnyResult && !viewState.pgcResultsLoading && ugcState !is SearchResultState.Loading

  // 结果还在加载时先把焦点锚在顶部搜索框上，避免键盘关闭后焦点掉到侧栏触发页面跳转。
  LaunchedEffect(query, loadingResults) {
    if (focusState.focusFirstResult && loadingResults) {
      withFrameNanos { }
      runCatching { firstResultFocusRequester.requestFocus() }
    }
  }

  // 首次进入结果页：焦点落到第一张卡片（官方影视优先）；完全没有结果时落到返回按钮。
  LaunchedEffect(query, hasAnyResult, showEmptyFocusTarget) {
    if (focusState.focusFirstResult && (hasAnyResult || showEmptyFocusTarget)) {
      withFrameNanos { }
      runCatching { firstResultFocusRequester.requestFocus() }
      focusState.focusFirstResult = false
    }
  }
  // 1.3.33：加载更多完成后，新卡片插入会把底部「加载更多」按钮推到屏幕外，原焦点看起来"消失"。
  // 加载结束时主动把焦点交给第一张新卡片（无新增则回到加载/已显示全部按钮），保证焦点始终可见。
  LaunchedEffect(ugcState, ugcVideos.size) {
    val currentState = ugcState as? SearchResultState.Success ?: return@LaunchedEffect
    if (!awaitingLoadMoreFocus || currentState.loadingMore) return@LaunchedEffect
    awaitingLoadMoreFocus = false
    withFrameNanos { }
    withFrameNanos { }
    val firstNewVideo = ugcVideos.getOrNull(loadMoreBaseSize)
    val target = firstNewVideo
      ?.let { video -> focusRequesters["ugc-${videoFocusKey(video)}"] }
      ?: loadMoreRequester
    runCatching { target.requestFocus() }
  }
  // 从播放返回：按上次的卡片 key 恢复焦点。
  LaunchedEffect(restoreFocusRequestKey, hasAnyResult) {
    if (restoreFocusRequestKey > handledRestoreKey && hasAnyResult) {
      withFrameNanos { }
      val target = focusRequesters[focusState.focusedResultKey]
        ?: firstResultFocusRequester
      val success = runCatching { target.requestFocus() }.isSuccess
      if (success) {
        handledRestoreKey = restoreFocusRequestKey
        onRestoreFocusHandled(restoreFocusRequestKey)
      }
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      // 顶部时钟安全带放在滚动容器外侧，避免结果页上滑时搜索栏与全局时钟重叠。
      .padding(top = 34.dp)
      .verticalScroll(rememberScrollState()),
  ) {
    Spacer(Modifier.height(4.dp))
    // 顶部：返回 + 搜索框 + 搜索
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
      V3FocusSurface(
        modifier = Modifier
          .size(28.dp)
          .then(if (showEmptyFocusTarget) Modifier.focusRequester(firstResultFocusRequester) else Modifier)
          .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) {
              when (event.key) {
                Key.DirectionUp -> true
                Key.DirectionLeft -> onMoveLeftToNav()
                else -> false
              }
            } else {
              false
            }
          },
        shape = CircleShape,
        restingBg = Color(0x14FFFFFF),
        focusedBg = Color(0x3DFB7299),
        restingBorderColor = Color(0x26FFFFFF),
        focusedBorderColor = V3Colors.Pink,
        onClick = onEditQuery,
      ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Text(text = "‹", color = V3Colors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
      }
      V3FocusSurface(
        modifier = Modifier
          .weight(1f)
          .height(31.dp)
          .then(if (loadingResults) Modifier.focusRequester(firstResultFocusRequester) else Modifier)
          .onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) true else false
          },
        shape = RoundedCornerShape(9.dp),
        restingBg = V3Colors.Panel,
        focusedBg = Color(0xF22A1B2C),
        restingBorderColor = Color(0x38FFFFFF),
        focusedBorderColor = V3Colors.Pink,
        onClick = onEditQuery,
      ) {
        Row(
          modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_nav_search),
            contentDescription = null,
            tint = Color(0xFFC6A4B4),
            modifier = Modifier.size(12.dp),
          )
          Text(
            text = query,
            color = V3Colors.TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      V3PillButton(
        text = "搜索",
        onClick = onEditQuery,
        modifier = Modifier.onPreviewKeyEvent { event ->
          if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) true else false
        },
        primary = true,
        small = true,
      )
    }
    Spacer(Modifier.height(7.dp))

    Row(verticalAlignment = Alignment.Bottom) {
      Text(
        text = "“$query” 的搜索结果",
        color = V3Colors.TextPrimary,
        fontSize = 14.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "官方影视置顶 · UP 主视频分开显示",
        color = V3Colors.TextTertiary,
        fontSize = 8.sp,
      )
    }
    Spacer(Modifier.height(7.dp))

    // 官方影视 · 正片
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
      Text(
        text = "官方影视 · 正片",
        color = V3Colors.TextPrimary,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.ExtraBold,
      )
      Text(
        text = "先选正片版本，不再把切片 / 解说当正片",
        color = V3Colors.TextTertiary,
        fontSize = 8.sp,
      )
    }
    Spacer(Modifier.height(5.dp))
    when {
      viewState.pgcResultsLoading && pgcResults.isEmpty() -> {
        Text(
          text = "正在查找官方影视…",
          color = V3Colors.TextTertiary,
          fontSize = 9.sp,
          modifier = Modifier.padding(vertical = 8.dp),
        )
      }
      pgcResults.isEmpty() -> {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(Color(0x08FFFFFF))
            .border(1.dp, Color(0x2BFFFFFF), RoundedCornerShape(11.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
          Text(
            text = "B 站暂未收录《$query》的正版影视。可以看看下面的相关视频，或换个片名再搜。",
            color = V3Colors.TextTertiary,
            fontSize = 8.5.sp,
            lineHeight = 11.sp,
          )
        }
      }
      else -> {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
          pgcResults.take(4).chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              rowItems.forEachIndexed { col, card ->
                val key = "pgc-${card.seasonId}"
                val isFirst = key == "pgc-${pgcResults.first().seasonId}"
                V3PgcWideCard(
                  card = card,
                  modifier = Modifier
                    .weight(1f)
                    .focusRequester(if (isFirst) firstResultFocusRequester else requesterFor(key)),
                  onLeftEdge = if (col == 0) onMoveLeftToNav else null,
                  onFocus = {
                    focusState.focusedResultKey = key
                    focusState.focusedResultIndex = pgcResults.indexOf(card).coerceAtLeast(0)
                  },
                  onClick = { onOpenPgc(card) },
                )
              }
              if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
          }
        }
      }
    }
    Spacer(Modifier.height(9.dp))

    // 相关视频（UP 主投稿）
    Row(verticalAlignment = Alignment.CenterVertically) {
      Row(
        modifier = Modifier.weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
      ) {
        Text(
          text = "相关视频",
          color = V3Colors.TextPrimary,
          fontSize = 11.5.sp,
          fontWeight = FontWeight.ExtraBold,
        )
        Text(
          text = "UP 主投稿 · 点击不会进入正片播放",
          color = V3Colors.TextTertiary,
          fontSize = 8.sp,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        SearchSortOptions.forEach { option ->
          V3FocusSurface(
            shape = RoundedCornerShape(6.dp),
            restingBg = if (viewState.selectedOrderKey == option.key) Color(0x24FB7299) else Color.Transparent,
            focusedBg = Color(0x33FB7299),
            restingBorderColor = Color.Transparent,
            focusedBorderColor = V3Colors.Pink,
            restingBorderWidth = 0f,
            focusedScale = 1.04f,
            onClick = { onSelectOrder(option.key) },
          ) {
            Text(
              text = stringResource(option.titleRes),
              color = if (viewState.selectedOrderKey == option.key) Color(0xFFFFA6C3) else V3Colors.TextSecondary,
              fontSize = 8.sp,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            )
          }
        }
      }
    }
    Spacer(Modifier.height(6.dp))

    when (val currentState = ugcState) {
      SearchResultState.Loading -> {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          repeat(4) {
            Box(
              modifier = Modifier
                .weight(1f)
                .height(74.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color(0x14FFFFFF)),
            )
          }
        }
      }
      SearchResultState.Empty -> {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(Color(0x08FFFFFF))
            .padding(vertical = 16.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = stringResource(R.string.search_empty),
            color = V3Colors.TextTertiary,
            fontSize = 9.sp,
          )
        }
      }
      is SearchResultState.Failed -> {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(Color(0x08FFFFFF))
            .padding(vertical = 12.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
          Text(
            text = stringResource(R.string.search_failed_with_message, currentState.message),
            color = V3Colors.TextTertiary,
            fontSize = 9.sp,
          )
          V3PillButton(text = stringResource(R.string.action_retry), onClick = onRetry, primary = true, small = true)
        }
      }
      is SearchResultState.Success -> {
        val videos = currentState.videos
        val videoRows = videos.chunked(4)
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
          videoRows.forEachIndexed { rowIndex, rowItems ->
            val isLastRow = rowIndex == videoRows.lastIndex
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              rowItems.forEachIndexed { col, video ->
                val key = "ugc-${videoFocusKey(video)}"
                val unifiedIndex = pgcResults.size.coerceAtMost(4) + videos.indexOf(video)
                val isFirst = pgcResults.isEmpty() && video == videos.first()
                val bottomAction: (() -> Boolean)? = if (isLastRow) {
                  ({
                    if (!currentState.endReached) {
                      runCatching { loadMoreRequester.requestFocus() }.isSuccess
                    } else {
                      true
                    }
                  })
                } else {
                  null
                }
                V3UgcResultCard(
                  video = video,
                  modifier = Modifier
                    .weight(1f)
                    .focusRequester(if (isFirst) firstResultFocusRequester else requesterFor(key)),
                  onLeftEdge = if (col == 0) onMoveLeftToNav else null,
                  onBottomEdge = bottomAction,
                  onFocus = {
                    focusState.focusedResultKey = key
                    focusState.focusedResultIndex = unifiedIndex.coerceAtLeast(0)
                  },
                  onClick = { onVideoSelected(video) },
                )
              }
              repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
          }
          V3PillButton(
            text = when {
              currentState.loadingMore -> "正在加载更多…"
              currentState.endReached -> if (videos.isEmpty()) "" else "已显示全部 ${videos.size} 条"
              else -> "加载更多"
            },
            onClick = {
              if (!currentState.loadingMore && !currentState.endReached) {
                awaitingLoadMoreFocus = true
                loadMoreBaseSize = videos.size
                onLoadMore()
              }
            },
            modifier = Modifier
              .align(Alignment.CenterHorizontally)
              .focusRequester(loadMoreRequester),
            small = true,
          )
        }
      }
    }
    Spacer(Modifier.height(10.dp))
  }
}

@Composable
private fun V3PgcWideCard(
  card: PgcSeasonCard,
  modifier: Modifier = Modifier,
  onLeftEdge: (() -> Boolean)?,
  onFocus: () -> Unit,
  onClick: () -> Unit,
) {
  V3FocusSurface(
    modifier = modifier
      .height(84.dp)
      .then(
        if (onLeftEdge != null) {
          Modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
              onLeftEdge()
            } else {
              false
            }
          }
        } else {
          Modifier
        },
      )
      .onFocusChanged { if (it.isFocused) onFocus() },
    shape = RoundedCornerShape(12.dp),
    restingBg = Color(0xB3271A29),
    focusedBg = Color(0xF247263C),
    restingBorderColor = Color(0x16FFFFFF),
    focusedBorderColor = V3Colors.Pink,
    focusedScale = 1.03f,
    onClick = onClick,
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(7.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
      Box(
        modifier = Modifier
          .width(53.dp)
          .height(70.dp)
          .clip(RoundedCornerShape(8.dp)),
      ) {
        V3Cover(
          url = card.cover,
          modifier = Modifier.fillMaxSize(),
          widthPx = 240,
          heightPx = 320,
        )
        V3BadgePill(
          text = pgcTypeLabel(card.seasonType),
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(4.dp),
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = card.title,
          color = V3Colors.TextPrimary,
          fontSize = 10.5.sp,
          fontWeight = FontWeight.ExtraBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = listOfNotNull(
            pgcScoreText(card).takeIf { it.isNotBlank() },
            pgcTypeLabel(card.seasonType),
            card.indexShow.takeIf { it.isNotBlank() },
          ).joinToString(" · "),
          color = V3Colors.TextTertiary,
          fontSize = 8.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "正版片源 · 进入后可选择配音 / 版本",
          color = Color(0x87FFFFFF),
          fontSize = 8.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "查看正片并选择版本 ›",
          color = Color(0xFFFFA6C3),
          fontSize = 8.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
private fun V3UgcResultCard(
  video: VideoSummary,
  modifier: Modifier = Modifier,
  onLeftEdge: (() -> Boolean)?,
  onBottomEdge: (() -> Boolean)? = null,
  onFocus: () -> Unit,
  onClick: () -> Unit,
) {
  V3FocusSurface(
    modifier = modifier
      .then(
        if (onLeftEdge != null || onBottomEdge != null) {
          Modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) {
              when (event.key) {
                Key.DirectionLeft -> onLeftEdge?.invoke() ?: false
                Key.DirectionDown -> onBottomEdge?.invoke() ?: false
                else -> false
              }
            } else {
              false
            }
          }
        } else {
          Modifier
        },
      )
      .onFocusChanged { if (it.isFocused) onFocus() },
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
                0f to Color(0x26000000),
                0.55f to Color(0x00000000),
                1f to Color(0xB3000000),
              ),
            ),
        )
        V3BadgePill(
          text = "UP 主",
          modifier = Modifier
            .align(Alignment.TopStart)
            .padding(5.dp),
          background = Color(0x99000000),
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
      }
      Spacer(Modifier.height(4.dp))
      Text(
        text = video.title,
        color = V3Colors.TextPrimary,
        fontSize = 9.sp,
        lineHeight = 11.5.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 2.dp),
      )
      Spacer(Modifier.height(2.dp))
      Text(
        text = buildString {
          append("UP ")
          append(video.ownerName.ifBlank { "未知 UP 主" })
          val views = com.kirin.bilitv.ui.home.v3FormatCount(video.view)
          if (views.isNotBlank()) {
            append(" · ")
            append(views)
            append("播放")
          }
        },
        color = V3Colors.TextTertiary,
        fontSize = 7.5.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 2.dp),
      )
    }
  }
}

private fun pgcScoreText(card: PgcSeasonCard): String {
  val score = card.score.trim()
  return if (score.isNotEmpty() && score != "0.0" && score != "0") "$score 分" else ""
}

private fun pgcTypeLabel(seasonType: Int): String = when (seasonType) {
  1 -> "番剧"
  2 -> "电影"
  3 -> "纪录片"
  4 -> "国创"
  5 -> "电视剧"
  7 -> "综艺"
  8 -> "短剧"
  else -> "影视"
}

private fun videoFocusKey(video: VideoSummary): String = video.bvid.ifBlank {
  when {
    video.pgcSeasonId > 0L -> "pgc-${video.pgcSeasonId}"
    video.cid > 0L -> "cid-${video.cid}"
    else -> video.title
  }
}