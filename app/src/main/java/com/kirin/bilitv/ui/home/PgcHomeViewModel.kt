package com.kirin.bilitv.ui.home

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.model.VideoSummary
import com.kirin.bilitv.core.pgc.PgcApiException
import com.kirin.bilitv.core.pgc.PgcCardItem
import com.kirin.bilitv.core.pgc.PgcRepository
import com.kirin.bilitv.core.pgc.PgcRowType
import com.kirin.bilitv.core.pgc.PgcSearchResult
import com.kirin.bilitv.core.pgc.pgcRows
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface PgcRowState {
  data object Loading : PgcRowState
  data class Ready(val items: List<PgcCardItem>) : PgcRowState
  data object Empty : PgcRowState
  data class Failed(@StringRes val messageRes: Int, val detail: String = "") : PgcRowState
}

internal data class PgcSectionUiState(
  val rows: List<PgcRowType>,
  val rowStates: Map<PgcRowType, PgcRowState> = emptyMap(),
  val loaded: Boolean = false,
  val opening: Boolean = false,
  @StringRes val messageRes: Int? = null,
  /** 焦点位置随 ViewModel 存活：播放页覆盖期间页面会被移出组合，返回时按「原行原卡片」恢复。 */
  val selectedRow: Int = 0,
  val selectedIndex: Int = 0,
  /** 漫剧搜索的诊断值，仅用于报告核对（不进 UI）。 */
  val manjuSearchCode: Int? = null,
  val manjuSearchCount: Int = 0,
  val manjuSearchKeyword: String = "",
  /** 第一关键词为空时的兜底（keyword=动态漫）诊断值。 */
  val manjuFallbackCode: Int? = null,
  val manjuFallbackCount: Int = 0,
  val manjuFallbackKeyword: String = "",
)

internal class PgcHomeViewModel(
  private val repository: PgcRepository,
) : ViewModel() {
  private val _states = MutableStateFlow<Map<String, PgcSectionUiState>>(emptyMap())
  val states: StateFlow<Map<String, PgcSectionUiState>> = _states.asStateFlow()

  private val rowJobs = mutableMapOf<String, Job>()
  private val openingJobs = mutableMapOf<String, Job>()

  fun ensureLoaded(section: HomeSection, forceRefresh: Boolean = false) {
    val rows = section.pgcRows ?: return
    val current = _states.value[section.key]
    if (current != null && current.loaded && !forceRefresh && openingJobs[section.key]?.isActive != true) {
      return
    }
    if (current != null && current.loaded && openingJobs[section.key]?.isActive == true) {
      return
    }

    _states.value = _states.value + (
      section.key to PgcSectionUiState(
        rows = rows,
        rowStates = rows.associateWith { PgcRowState.Loading },
        loaded = false,
        opening = current?.opening == true,
        messageRes = current?.messageRes,
        selectedRow = current?.selectedRow ?: 0,
        selectedIndex = current?.selectedIndex ?: 0,
        manjuSearchCode = current?.manjuSearchCode,
        manjuSearchCount = current?.manjuSearchCount ?: 0,
        manjuSearchKeyword = current?.manjuSearchKeyword.orEmpty(),
        manjuFallbackCode = current?.manjuFallbackCode,
        manjuFallbackCount = current?.manjuFallbackCount ?: 0,
        manjuFallbackKeyword = current?.manjuFallbackKeyword.orEmpty(),
      )
    )

    rows.forEach { row -> loadRow(section, row) }
  }

  fun updateSelection(section: HomeSection, row: Int, index: Int) {
    updateSection(section) {
      it.copy(
        selectedRow = row.coerceAtLeast(0),
        selectedIndex = index.coerceAtLeast(0),
      )
    }
  }

  fun retryRow(section: HomeSection, row: PgcRowType) {
    loadRow(section, row)
  }

  fun resetSection(section: HomeSection) {
    rowJobs.remove(section.key)?.cancel()
    _states.value = _states.value - section.key
  }

    /** 打开卡片：季详情取第 1 集（短剧走 av→view），bvid/cid 交给现有 PlayerScreen。 */
  fun openItem(section: HomeSection, item: PgcCardItem, onPlayable: (VideoSummary) -> Unit) {
    val current = _states.value[section.key] ?: return
    if (current.opening) return
    updateSection(section) { it.copy(opening = true, messageRes = null) }

    openingJobs[section.key]?.cancel()
    openingJobs[section.key] = viewModelScope.launch {
      val video = try {
        resolvePlayable(item)
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        null
      }
      updateSection(section) { it.copy(opening = false) }
      if (video != null) {
        onPlayable(video)
      } else {
        updateSection(section) {
          it.copy(messageRes = R.string.pgc_open_failed)
        }
      }
    }
  }

  fun consumeMessage(section: HomeSection) {
    updateSection(section) { it.copy(messageRes = null) }
  }

  private suspend fun resolvePlayable(item: PgcCardItem): VideoSummary? {
    item.video?.let { return it }
    val season = item.season ?: return null
    if (season.seasonType == ShortPlaySeasonType) {
      return repository.getShortPlayVideo(season.link)?.copy(singleBackExit = true)
    }
    // 2026-12-27：同一个电影季里可能有「原版 / 中文 / 粤配版」等多个可播版本，
    // 这里不再固定取第一集；只带季引用出去，由 AppShell 拉完整季详情后弹版本选择（或直接播唯一正片）。
    return VideoSummary(
      bvid = "",
      title = season.title,
      pic = season.cover,
      ownerName = "",
      ownerFace = "",
      ownerMid = 0L,
      view = 0,
      danmaku = 0,
      duration = 0,
      pubdate = 0L,
      badge = "",
      cid = 0L,
      // vc147 问题1：PGC 剧集返回键一次即退出播放，回到该行原卡片。
      singleBackExit = true,
      pgcSeasonId = season.seasonId,
      pgcEpId = season.epId,
    )
  }

  private fun loadRow(section: HomeSection, row: PgcRowType) {
    val jobKey = "${section.key}:${row.name}"
    rowJobs[jobKey]?.cancel()
    updateRow(section, row, PgcRowState.Loading)

    rowJobs[jobKey] = viewModelScope.launch {
      val next = try {
        when {
          row.isSearchRow -> {
            // vc148 问题B：先 keyword=漫剧；code≠0 或 0 条时再退 keyword=动态漫。
            // 两者都空才算 Empty（页面会把这行整行隐藏，不留空行）。
            val primary = repository.searchBangumi(ManjuKeyword)
            updateSection(section) {
              it.copy(
                manjuSearchCode = primary.code,
                manjuSearchCount = primary.seasons.size,
                manjuSearchKeyword = primary.keyword,
              )
            }
            var chosen = primary
            var fallback: PgcSearchResult? = null
            if (primary.code != 0 || primary.seasons.isEmpty()) {
              fallback = repository.searchBangumi(ManjuFallbackKeyword)
              updateSection(section) {
                it.copy(
                  manjuFallbackCode = fallback.code,
                  manjuFallbackCount = fallback.seasons.size,
                  manjuFallbackKeyword = fallback.keyword,
                )
              }
              if (fallback.code == 0 && fallback.seasons.isNotEmpty()) {
                chosen = fallback
              }
            }
            when {
              chosen.code != 0 -> PgcRowState.Failed(
                messageRes = R.string.pgc_failed,
                detail = "code=${chosen.code}",
              )
              chosen.seasons.isEmpty() -> PgcRowState.Empty
              else -> PgcRowState.Ready(chosen.seasons.take(RowItemCount).map(PgcCardItem::fromSeason))
            }
          }
          else -> {
            val cards = repository.getIndex(row.seasonType)
            if (cards.isEmpty()) {
              PgcRowState.Empty
            } else {
              PgcRowState.Ready(cards.take(RowItemCount).map(PgcCardItem::fromSeason))
            }
          }
        }
      } catch (error: CancellationException) {
        throw error
      } catch (error: PgcApiException) {
        PgcRowState.Failed(messageRes = R.string.pgc_failed, detail = "code=${error.code}")
      } catch (error: Exception) {
        PgcRowState.Failed(messageRes = R.string.pgc_failed, detail = error.message.orEmpty())
      }

      updateRow(section, row, next)
      val states = _states.value[section.key] ?: return@launch
      if (states.rowStates.values.none { it is PgcRowState.Loading }) {
        updateSection(section) { it.copy(loaded = true) }
      }
    }
  }

  private fun updateRow(section: HomeSection, row: PgcRowType, state: PgcRowState) {
    updateSection(section) { current ->
      current.copy(rowStates = current.rowStates + (row to state))
    }
  }

  private fun updateSection(section: HomeSection, transform: (PgcSectionUiState) -> PgcSectionUiState) {
    val current = _states.value[section.key] ?: return
    _states.value = _states.value + (section.key to transform(current))
  }

  companion object {
    private const val RowItemCount = 20
    private const val ShortPlaySeasonType = 8
    private const val ManjuKeyword = "漫剧"
    private const val ManjuFallbackKeyword = "动态漫"

    fun factory(repository: PgcRepository): ViewModelProvider.Factory {
      return viewModelFactory {
        initializer { PgcHomeViewModel(repository) }
      }
    }
  }
}
