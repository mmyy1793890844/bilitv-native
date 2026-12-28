package com.kirin.bilitv.ui.search

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kirin.bilitv.core.model.VideoSummary

/**
 * 搜索页焦点状态：切换排序/重新搜索时复位，加载更多时按 bvid/分P 恢复焦点。
 * 从 SearchScreen.kt 拆出以便单测覆盖，也避免搜索界面继续膨胀。
 */
@Stable
internal class SearchFocusState {
  var focusFirstResult by mutableStateOf(true)
  var focusedResultIndex by mutableIntStateOf(0)
  var focusedResultKey by mutableStateOf("")

  fun clear() {
    focusFirstResult = true
    focusedResultIndex = 0
    focusedResultKey = ""
  }

  fun resetForSortChange() {
    focusFirstResult = false
    focusedResultIndex = 0
    focusedResultKey = ""
  }
}

internal fun List<VideoSummary>.resolveFocusIndex(focusKey: String, fallbackIndex: Int): Int {
  if (isEmpty()) return 0
  val keyIndex = focusKey
    .takeIf { key -> key.isNotBlank() }
    ?.let { key -> indexOfFirst { video -> video.focusRestoreKey() == key } }
    ?.takeIf { index -> index >= 0 }
  return keyIndex ?: fallbackIndex.coerceIn(0, lastIndex)
}

internal fun VideoSummary.focusRestoreKey(): String {
  return bvid.ifBlank {
    when {
      cid > 0L -> "cid-$cid"
      historyPage > 0 -> "p-$historyPage"
      else -> ""
    }
  }
}