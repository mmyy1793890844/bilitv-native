package com.kirin.bilitv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kirin.bilitv.BuildConfig
import com.kirin.bilitv.R
import com.kirin.bilitv.core.i18n.ChineseTextVariant
import com.kirin.bilitv.core.model.HomeSection
import com.kirin.bilitv.core.player.CodecCapabilityProbe
import com.kirin.bilitv.core.player.PlaybackCodecPreference
import com.kirin.bilitv.core.player.PlaybackQualityPreference
import com.kirin.bilitv.core.settings.AppSettings
import com.kirin.bilitv.core.settings.AppVisualPerformanceMode
import com.kirin.bilitv.core.settings.FeaturedCompletionBehavior
import com.kirin.bilitv.core.settings.HomeThemeVariant
import com.kirin.bilitv.core.settings.PlaybackAutoPlayMode
import com.kirin.bilitv.ui.home.V3FocusSurface
import com.kirin.bilitv.ui.home.V3OptionCard
import com.kirin.bilitv.ui.home.V3Panel
import com.kirin.bilitv.ui.home.V3PillButton
import com.kirin.bilitv.ui.theme.V3Colors
import kotlinx.coroutines.launch

private enum class SettingGroup(val label: String, val hint: String) {
  Common("常用", "最常用的 8 项，打开就能改"),
  PlaybackAdvanced("高级 · 播放", "解码、预览与片尾行为"),
  InterfaceAdvanced("高级 · 界面与交互", "显示、自动化与辅助"),
  Storage("高级 · 存储", "缓存占用与清理"),
  Developer("开发者", "版本号连按 5 次解锁"),
}

private enum class SettingItem(
  val group: SettingGroup,
  val title: String,
  val iconRes: Int,
  val summary: String,
) {
  Quality(SettingGroup.Common, "默认画质", R.drawable.ic_player_hd, "打开视频时默认选择的清晰度。默认已调到最高，有 4K / 1080P 高码率时优先最高。"),
  AutoPlay(SettingGroup.Common, "自动连播", R.drawable.ic_player_play, "一集播完后是否自动续播下一集，以及播完后的倒计时确认秒数。"),
  Performance(SettingGroup.Common, "效果档位", R.drawable.ic_player_speed, "三档画面效果：流畅优先保证不卡，标准均衡，高级开启玻璃卡片与更细腻动效。"),
  Theme(SettingGroup.Common, "主页主题", R.drawable.ic_player_favorite, "切换首页背景与玻璃卡片的氛围色，V3 组件保持粉色识别。"),
  Clock(SettingGroup.Common, "显示时间", R.drawable.ic_player_calendar, "在页面顶部右侧显示当前时间与星期。"),
  MiniProgress(SettingGroup.Common, "迷你进度条", R.drawable.ic_player_duration, "在播放卡片底部显示上次看到的进度，继续观看更直观。"),
  HomeSections(SettingGroup.Common, "首页分区", R.drawable.ic_player_playlist, "选择首页顶部显示哪些分区；关闭的分区仍可从侧栏或搜索进入。"),
  About(SettingGroup.Common, "关于与更新", R.drawable.ic_player_settings, "查看当前版本、检查应用更新；版本号连按 5 次可开启开发者选项。"),

  Codec(SettingGroup.PlaybackAdvanced, "解码器", R.drawable.ic_player_settings, "决定播放器优先使用的视频解码方式；自动会按片源与本机硬解能力挑选。"),
  SeekSprites(SettingGroup.PlaybackAdvanced, "快进预览雪碧图", R.drawable.ic_player_speed, "拖动进度条时显示画面缩略图；关闭可省流量、减少解码压力。"),
  AirJump(SettingGroup.PlaybackAdvanced, "空降助手", R.drawable.ic_player_calendar, "默认关闭；开启后只跳过已标记的广告/赞助片段，不再跳过片头片尾，进度条会标出范围。"),
  ExitConfirm(SettingGroup.PlaybackAdvanced, "退出二次确认", R.drawable.ic_player_check, "播放中按返回时先暂停并确认，避免误触退出。"),
  FeaturedCompletion(SettingGroup.PlaybackAdvanced, "精选播完行为", R.drawable.ic_player_related, "精选页一条视频播完后的动作：循环、自动下一条或手动选择。"),

  LiquidGlass(SettingGroup.InterfaceAdvanced, "液态玻璃卡片", R.drawable.ic_player_speed_boost, "高级档位下为卡片增加实时模糊玻璃质感，仅推荐机型开启。"),
  AutoReturnHome(SettingGroup.InterfaceAdvanced, "播完回首页", R.drawable.ic_player_refresh, "自动连播判定播完后，直接回到推荐首页而不是停在片尾。"),
  AutoConfirm(SettingGroup.InterfaceAdvanced, "焦点自动确认", R.drawable.ic_player_play, "焦点落到侧栏项或分区标签就立即切换；关闭后需要按确认键，防误触。"),
  AutoRefresh(SettingGroup.InterfaceAdvanced, "切换自动刷新", R.drawable.ic_player_refresh, "每次切回页面时自动刷新内容；仅在开启「焦点自动确认」时生效。"),

  Cache(SettingGroup.Storage, "清除缓存", R.drawable.ic_player_refresh, "清理封面缩略图、播放器缓冲与临时文件，不会退出登录或删除片单。"),

  Language(SettingGroup.Developer, "简繁转换", R.drawable.ic_player_subtitles, "把界面与视频标题在简体、香港繁体、台湾繁体之间转换。"),
}

private val CommonSettingItems = SettingItem.entries.filter { it.group == SettingGroup.Common }
private val AdvancedSettingItems = SettingItem.entries.filter {
  it.group == SettingGroup.PlaybackAdvanced ||
    it.group == SettingGroup.InterfaceAdvanced ||
    it.group == SettingGroup.Storage
}

private data class OptionSpec(
  val key: String,
  val title: String,
  val description: String,
  val swatch: Brush? = null,
)

@Composable
fun V3SettingsScreen(
  settings: AppSettings,
  cacheSizeText: String,
  codecCapabilityProbe: CodecCapabilityProbe,
  firstItemFocusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onVisualPerformanceModeChange: (AppVisualPerformanceMode) -> Unit,
  liquidGlassCardsSupported: Boolean,
  onLiquidGlassCardsEnabledChange: (Boolean) -> Unit,
  onHomeThemeVariantChange: (HomeThemeVariant) -> Unit,
  onChineseTextVariantChange: (ChineseTextVariant) -> Unit,
  onClearCache: () -> Unit,
  onSeekPreviewSpritesEnabledChange: (Boolean) -> Unit,
  onPlaybackQualityPreferenceChange: (PlaybackQualityPreference) -> Unit,
  onPlaybackCodecPreferenceChange: (PlaybackCodecPreference) -> Unit,
  onFeaturedCompletionBehaviorChange: (FeaturedCompletionBehavior) -> Unit,
  onAirJumpAssistantEnabledChange: (Boolean) -> Unit,
  onConfirmPlaybackExitChange: (Boolean) -> Unit,
  onPlaybackAutoPlayModeChange: (PlaybackAutoPlayMode) -> Unit,
  onCompletionCountdownSecondsChange: (Int) -> Unit,
  onAutoReturnHomeOnCompletionChange: (Boolean) -> Unit,
  onShowClockChange: (Boolean) -> Unit,
  onShowMiniProgressBarChange: (Boolean) -> Unit,
  onAutoConfirmOnFocusChange: (Boolean) -> Unit,
  onAutoRefreshOnSwitchChange: (Boolean) -> Unit,
  onHomeSectionEnabledChange: (HomeSection, Boolean) -> Unit,
  onCheckUpdate: () -> Unit,
  updateRowValue: String,
) {
  val codecCapability = remember(codecCapabilityProbe) { codecCapabilityProbe.probe() }
  val rowRequesters = remember { SettingItem.entries.associateWith { FocusRequester() } }
  val advancedHeaderRequester = remember { FocusRequester() }
  val detailFirstRequester = remember { FocusRequester() }
  val coroutineScope = rememberCoroutineScope()
  val context = LocalContext.current
  val devPrefs = remember(context) {
    context.getSharedPreferences("v3_settings_prefs", android.content.Context.MODE_PRIVATE)
  }
  var selected by remember { mutableStateOf(SettingItem.Quality) }
  // Phase 2 设置页三层精简：常用固定 8 项；高级默认折叠；开发者需「关于与更新」里版本号连按 5 次解锁。
  var advancedExpanded by remember { mutableStateOf(false) }
  var devUnlocked by remember { mutableStateOf(devPrefs.getBoolean("dev_unlocked", false)) }
  var versionTapCount by remember { mutableIntStateOf(0) }

  fun focusRow(item: SettingItem): Boolean {
    val requester = if (item == SettingItem.Quality) firstItemFocusRequester else rowRequesters.getValue(item)
    return runCatching { requester.requestFocus() }.isSuccess
  }

  fun setAdvancedExpanded(expanded: Boolean) {
    advancedExpanded = expanded
    if (!expanded && selected.group != SettingGroup.Common && selected.group != SettingGroup.Developer) {
      selected = SettingItem.Quality
    }
  }

  fun onVersionTapped() {
    if (devUnlocked) {
      selected = SettingItem.Language
      return
    }
    versionTapCount += 1
    if (versionTapCount >= 5) {
      devUnlocked = true
      devPrefs.edit().putBoolean("dev_unlocked", true).apply()
      selected = SettingItem.Language
      android.widget.Toast.makeText(context, "开发者选项已开启", android.widget.Toast.LENGTH_SHORT).show()
      coroutineScope.launch {
        withFrameNanos { }
        withFrameNanos { }
        runCatching { rowRequesters.getValue(SettingItem.Language).requestFocus() }
      }
    }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .height(34.dp)
        .padding(bottom = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "设置",
        color = Color(0xFFFF9FBE),
        fontSize = 12.sp,
        fontWeight = FontWeight.ExtraBold,
      )
      Text(
        text = "· 播放、界面与系统，一屏改完",
        color = V3Colors.TextTertiary,
        fontSize = 8.5.sp,
        modifier = Modifier.padding(start = 5.dp),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth().weight(1f),
      horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
      // 左：分组设置列表
      V3Panel(
        modifier = Modifier
          .width(268.dp)
          .fillMaxHeight(),
        paddingHorizontal = 9,
        paddingVertical = 10,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.Bottom,
        ) {
          Text(
            text = "设置",
            color = V3Colors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black,
          )
          Spacer(Modifier.weight(1f))
          Text(
            text = "按确认查看右侧说明",
            color = V3Colors.TextTertiary,
            fontSize = 7.5.sp,
            modifier = Modifier.padding(bottom = 2.dp),
          )
        }
        Spacer(Modifier.height(7.dp))
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState()),
        ) {
          // Phase 2：三层结构——常用 8 项直接可见；高级默认折叠为一条入口；开发者默认隐藏。
          SettingsGroupHeader(SettingGroup.Common)
          CommonSettingItems.forEach { item ->
            SettingListRow(
              item = item,
              active = item == selected,
              settings = settings,
              cacheSizeText = cacheSizeText,
              updateRowValue = updateRowValue,
              focusRequester = if (item == SettingItem.Quality) firstItemFocusRequester else rowRequesters.getValue(item),
              onMoveLeftToNav = onMoveLeftToNav,
              onRequestDetail = {
                coroutineScope.launch {
                  withFrameNanos { }
                  runCatching { detailFirstRequester.requestFocus() }
                }
              },
              onSelected = { selected = item },
            )
          }
          Spacer(Modifier.height(7.dp))
          V3FocusSurface(
            modifier = Modifier
              .fillMaxWidth()
              .height(27.dp)
              .focusRequester(advancedHeaderRequester)
              .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                  when (event.key) {
                    Key.DirectionLeft -> onMoveLeftToNav()
                    Key.DirectionRight -> {
                      if (!advancedExpanded) {
                        setAdvancedExpanded(true)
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
            shape = RoundedCornerShape(8.dp),
            restingBg = Color(0x14FFFFFF),
            focusedBg = Color(0x30FB7299),
            restingBorderColor = Color(0x29FFFFFF),
            focusedBorderColor = V3Colors.Pink,
            restingBorderWidth = 1f,
            focusedBorderWidth = 2f,
            focusedScale = 1.02f,
            onClick = {
              if (!advancedExpanded) {
                setAdvancedExpanded(true)
              } else {
                setAdvancedExpanded(false)
              }
            },
          ) {
            Row(
              modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = if (advancedExpanded) "▾" else "▸",
                color = Color(0xFFFFB0CA),
                fontSize = 10.sp,
              )
              Text(
                text = "高级设置",
                color = V3Colors.TextPrimary,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
              )
              Text(
                text = "${AdvancedSettingItems.size} 项 · ${if (advancedExpanded) "收起" else "展开"}",
                color = V3Colors.TextTertiary,
                fontSize = 7.5.sp,
              )
            }
          }
          if (advancedExpanded) {
            listOf(
              SettingGroup.PlaybackAdvanced,
              SettingGroup.InterfaceAdvanced,
              SettingGroup.Storage,
            ).forEach { group ->
              Spacer(Modifier.height(7.dp))
              SettingsGroupHeader(group)
              SettingItem.entries.filter { it.group == group }.forEach { item ->
                SettingListRow(
                  item = item,
                  active = item == selected,
                  settings = settings,
                  cacheSizeText = cacheSizeText,
                  updateRowValue = updateRowValue,
                  focusRequester = rowRequesters.getValue(item),
                  onMoveLeftToNav = onMoveLeftToNav,
                  onRequestDetail = {
                    coroutineScope.launch {
                      withFrameNanos { }
                      runCatching { detailFirstRequester.requestFocus() }
                    }
                  },
                  onSelected = { selected = item },
                )
              }
            }
          }
          if (devUnlocked) {
            Spacer(Modifier.height(7.dp))
            SettingsGroupHeader(SettingGroup.Developer)
            SettingItem.entries.filter { it.group == SettingGroup.Developer }.forEach { item ->
              SettingListRow(
                item = item,
                active = item == selected,
                settings = settings,
                cacheSizeText = cacheSizeText,
                updateRowValue = updateRowValue,
                focusRequester = rowRequesters.getValue(item),
                onMoveLeftToNav = onMoveLeftToNav,
                onRequestDetail = {
                  coroutineScope.launch {
                    withFrameNanos { }
                    runCatching { detailFirstRequester.requestFocus() }
                  }
                },
                onSelected = { selected = item },
              )
            }
          }
        }
      }

      // 右：当前设置项详情
      V3Panel(
        modifier = Modifier
          .weight(1f)
          .fillMaxHeight(),
        paddingHorizontal = 14,
        paddingVertical = 12,
      ) {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .onPreviewKeyEvent { event ->
              if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                focusRow(selected)
              } else {
                false
              }
            },
        ) {
          Text(
            text = selected.group.label,
            color = Color(0xFFFFA4C1),
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
          )
          Spacer(Modifier.height(2.dp))
          Text(
            text = selected.title,
            color = V3Colors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Black,
          )
          Spacer(Modifier.height(3.dp))
          Text(
            text = selected.summary,
            color = V3Colors.TextTertiary,
            fontSize = 8.5.sp,
            lineHeight = 12.sp,
            modifier = Modifier.fillMaxWidth(0.92f),
          )
          Spacer(Modifier.height(11.dp))

          when (selected) {
            SettingItem.Quality -> {
              OptionsGrid(
                options = PlaybackQualityPreference.entries.map { pref ->
                  OptionSpec(
                    key = pref.key,
                    title = qualityLabel(pref),
                    description = when (pref) {
                      PlaybackQualityPreference.Highest -> "默认 · 有 4K / 1080P 高码率就选最高"
                      PlaybackQualityPreference.Q1080 -> "最高 1080P，省部分流量"
                      PlaybackQualityPreference.Q720 -> "最高 720P，网络一般时更稳"
                      PlaybackQualityPreference.Q480 -> "最高 480P，最省流量"
                    },
                  )
                },
                selectedKey = settings.playbackQualityPreference.key,
                firstRequester = detailFirstRequester,
                onSelect = { key ->
                  onPlaybackQualityPreferenceChange(PlaybackQualityPreference.fromKey(key))
                },
              )
              Spacer(Modifier.height(8.dp))
              V3InfoNote("当前默认画质已经是最高的「${qualityLabel(settings.playbackQualityPreference)}」。播放器仍会受片源本身清晰度上限限制。")
            }

            SettingItem.Codec -> {
              val codecOptions = PlaybackCodecPreference.entries.filter { pref ->
                pref == PlaybackCodecPreference.Auto || codecCapability.supports(pref)
              }
              OptionsGrid(
                options = codecOptions.map { pref ->
                  OptionSpec(
                    key = pref.key,
                    title = codecLabel(pref),
                    description = when (pref) {
                      PlaybackCodecPreference.Auto -> "推荐 · 按片源与本机硬解能力自动挑"
                      PlaybackCodecPreference.H264 -> "兼容性最好 · 本机支持" + if (settings.lowSpecMode) " · 流畅档位固定优先" else ""
                      PlaybackCodecPreference.H265 -> "同画质更省带宽 · 本机支持硬解"
                      PlaybackCodecPreference.Av1 -> "最高压缩率 · 本机支持硬解"
                    },
                  )
                },
                selectedKey = settings.playbackCodecPreference.key.takeIf { key ->
                  codecOptions.any { it.key == key }
                } ?: PlaybackCodecPreference.Auto.key,
                firstRequester = detailFirstRequester,
                onSelect = { key ->
                  onPlaybackCodecPreferenceChange(PlaybackCodecPreference.fromKey(key))
                },
              )
              Spacer(Modifier.height(8.dp))
              V3InfoNote("本机硬解支持：H.264 ${supportMark(codecCapability.supportsH264)} · H.265 ${supportMark(codecCapability.supportsH265)} · AV1 ${supportMark(codecCapability.supportsAv1)}。不支持的编码不会出现在选项里。")
            }

            SettingItem.AutoPlay -> {
              OptionsGrid(
                options = listOf(
                  OptionSpec(PlaybackAutoPlayMode.Smart.key, "智能连播", "推荐 · 有下一集就倒计时续播，没有就推荐下一条"),
                  OptionSpec(PlaybackAutoPlayMode.ListLoop.key, "列表循环", "当前列表播完后从第一条重新开始"),
                  OptionSpec(PlaybackAutoPlayMode.SingleLoop.key, "单集循环", "一直重复播放当前这一集"),
                  OptionSpec(PlaybackAutoPlayMode.Stop.key, "播完停止", "不自动切换，停在片尾等你操作"),
                ),
                selectedKey = settings.playbackAutoPlayMode.key,
                firstRequester = detailFirstRequester,
                onSelect = { key ->
                  onPlaybackAutoPlayModeChange(PlaybackAutoPlayMode.fromKey(key))
                },
              )
              Spacer(Modifier.height(9.dp))
              Text(
                text = "片尾自动播放提示（提前几秒弹出）",
                color = V3Colors.TextSecondary,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
              )
              Spacer(Modifier.height(5.dp))
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5, 10, 15).forEach { seconds ->
                  V3FocusSurface(
                    shape = RoundedCornerShape(9.dp),
                    restingBg = if (settings.completionCountdownSeconds == seconds) Color(0x2EFB7299) else Color(0x0AFFFFFF),
                    focusedBg = Color(0x3DFB7299),
                    restingBorderColor = if (settings.completionCountdownSeconds == seconds) Color(0xB8FB7299) else Color(0x22FFFFFF),
                    focusedBorderColor = V3Colors.Pink,
                    restingBorderWidth = 1f,
                    focusedBorderWidth = 2f,
                    onClick = { onCompletionCountdownSecondsChange(seconds) },
                  ) {
                    Text(
                      text = "${seconds} 秒",
                      color = if (settings.completionCountdownSeconds == seconds) Color(0xFFFFB0CA) else V3Colors.TextSecondary,
                      fontSize = 9.sp,
                      fontWeight = FontWeight.Bold,
                      modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                  }
                }
              }
              Spacer(Modifier.height(6.dp))
              V3InfoNote("智能连播 / 列表循环下，片尾前会在右下角弹出提示：左/右键选「取消」或「自动播放」，确认键执行，返回键取消；倒计时结束立即播放下一集。")
            }

            SettingItem.SeekSprites -> ToggleDetail(
              checked = settings.seekPreviewSpritesEnabled,
              firstRequester = detailFirstRequester,
              extraNote = "关闭后拖进度条只显示时间，不再请求雪碧图，弱网或低配机更顺。",
              onToggle = onSeekPreviewSpritesEnabledChange,
            )
            SettingItem.AirJump -> ToggleDetail(
              checked = settings.airJumpAssistantEnabled,
              firstRequester = detailFirstRequester,
              extraNote = "只给入口、不自动跳；是否出现还取决于视频是否识别到片头片尾。",
              onToggle = onAirJumpAssistantEnabledChange,
            )
            SettingItem.ExitConfirm -> ToggleDetail(
              checked = settings.confirmPlaybackExit,
              firstRequester = detailFirstRequester,
              extraNote = "关闭后，播放中按一次返回会直接回到上一页。",
              onToggle = onConfirmPlaybackExitChange,
            )
            SettingItem.FeaturedCompletion -> {
              OptionsGrid(
                options = listOf(
                  OptionSpec(FeaturedCompletionBehavior.AutoNext.key, "自动下一条", "推荐 · 一条播完自动接下一条"),
                  OptionSpec(FeaturedCompletionBehavior.Loop.key, "单条循环", "当前这条播完从头循环"),
                  OptionSpec(FeaturedCompletionBehavior.Manual.key, "手动选择", "播完停在片尾，等按确认选择"),
                ),
                selectedKey = settings.featuredCompletionBehavior.key,
                firstRequester = detailFirstRequester,
                onSelect = { key ->
                  onFeaturedCompletionBehaviorChange(FeaturedCompletionBehavior.fromKey(key))
                },
              )
              Spacer(Modifier.height(8.dp))
              V3InfoNote("此项只影响精选页；普通播放页的连播由「自动连播」控制。")
            }

            SettingItem.Performance -> {
              OptionsGrid(
                options = listOf(
                  OptionSpec(AppVisualPerformanceMode.Smooth.key, "流畅", "关闭动效与高斯模糊，优先保证低配机不卡"),
                  OptionSpec(AppVisualPerformanceMode.Balanced.key, "标准", "推荐 · 保留动效，平衡流畅与观感"),
                  OptionSpec(AppVisualPerformanceMode.Refined.key, "高级", "开启液态玻璃卡片与更细腻动效，仅推荐机型"),
                ),
                selectedKey = settings.visualPerformanceMode.key,
                firstRequester = detailFirstRequester,
                onSelect = { key ->
                  onVisualPerformanceModeChange(AppVisualPerformanceMode.fromKey(key))
                },
              )
              Spacer(Modifier.height(8.dp))
              V3InfoNote("当前档位：${performanceLabel(settings.visualPerformanceMode)}。切换后立即生效，并同步影响缩略图尺寸、缓存与动画。")
            }
            SettingItem.LiquidGlass -> {
              val enabled = liquidGlassCardsSupported && settings.visualPerformanceMode == AppVisualPerformanceMode.Refined
              ToggleDetail(
                checked = settings.liquidGlassCardsEnabled && liquidGlassCardsSupported,
                firstRequester = detailFirstRequester,
                extraNote = when {
                  !liquidGlassCardsSupported -> "当前电视不支持实时模糊（或系统版本过低），此项不可开启。"
                  settings.visualPerformanceMode != AppVisualPerformanceMode.Refined -> "需要先把「效果档位」切到「高级」，这里才可开启。"
                  else -> "开启后卡片会呈现实时模糊玻璃质感，消耗一定 GPU；如出现掉帧可随时切回标准档位。"
                },
                onToggle = { onLiquidGlassCardsEnabledChange(it) },
                clickableWhenDisabled = false,
                isOn = settings.liquidGlassCardsEnabled && enabled,
                enabledForClick = enabled,
              )
            }
            SettingItem.Theme -> {
              OptionsGrid(
                options = listOf(
                  OptionSpec(HomeThemeVariant.Pink.key, "默认粉", "V3 主视觉 · 粉紫玻璃", Brush.linearGradient(listOf(Color(0xFF5A2C44), Color(0xFF2A182A)))),
                  OptionSpec(HomeThemeVariant.Black.key, "深黑", "沉浸观影 · 纯黑氛围", Brush.linearGradient(listOf(Color(0xFF2D2D33), Color(0xFF111114)))),
                  OptionSpec(HomeThemeVariant.Gray.key, "高级灰", "低饱和 · 冷静灰调", Brush.linearGradient(listOf(Color(0xFF5B5D66), Color(0xFF2C2D33)))),
                  OptionSpec(HomeThemeVariant.BlueGray.key, "蓝灰", "清冷 · 夜空蓝调", Brush.linearGradient(listOf(Color(0xFF31516F), Color(0xFF182A3D)))),
                ),
                selectedKey = settings.homeThemeVariant.key,
                firstRequester = detailFirstRequester,
                onSelect = { key ->
                  onHomeThemeVariantChange(HomeThemeVariant.fromKey(key))
                },
              )
              Spacer(Modifier.height(8.dp))
              V3InfoNote("主题切换后首页背景与玻璃卡片氛围色立即跟随；侧栏与粉色识别保持 V3 统一风格。")
            }
            SettingItem.Language -> {
              OptionsGrid(
                options = listOf(
                  OptionSpec(ChineseTextVariant.Simplified.key, "简体中文", "默认 · 中国大陆简体"),
                  OptionSpec(ChineseTextVariant.HongKong.key, "繁體中文（香港）", "香港常用字 / 用词转换"),
                  OptionSpec(ChineseTextVariant.Taiwan.key, "繁體中文（台灣）", "台湾常用字 / 用词转换"),
                ),
                selectedKey = settings.chineseTextVariant.key,
                firstRequester = detailFirstRequester,
                onSelect = { key ->
                  onChineseTextVariantChange(ChineseTextVariant.fromKey(key))
                },
              )
              Spacer(Modifier.height(8.dp))
              V3InfoNote("转换作用于界面文案和视频标题；原始人名、番剧官方译名可能保留原文。")
            }
            SettingItem.Clock -> ToggleDetail(
              checked = settings.showClock,
              firstRequester = detailFirstRequester,
              extraNote = "仅隐藏页面右上角的「HH:mm · 周X」，不影响其他信息。",
              onToggle = onShowClockChange,
            )
            SettingItem.MiniProgress -> ToggleDetail(
              checked = settings.showMiniProgressBar,
              firstRequester = detailFirstRequester,
              extraNote = "关闭后片单与首页卡片仍显示“继续观看”，只是不再画进度线。",
              onToggle = onShowMiniProgressBarChange,
            )
            SettingItem.AutoReturnHome -> ToggleDetail(
              checked = settings.autoReturnHomeOnCompletion,
              firstRequester = detailFirstRequester,
              extraNote = "开启后，自动连播判定整条播完会回到推荐首页；单集/列表循环模式不受影响。",
              onToggle = onAutoReturnHomeOnCompletionChange,
            )
            SettingItem.AutoConfirm -> ToggleDetail(
              checked = settings.autoConfirmOnFocus,
              firstRequester = detailFirstRequester,
              extraNote = "开启后，焦点落到侧栏项或顶部标签立即换页/换分区；关闭则必须按确认键，更防误触。",
              onToggle = onAutoConfirmOnFocusChange,
            )
            SettingItem.AutoRefresh -> {
              val clickable = settings.autoConfirmOnFocus
              ToggleDetail(
                checked = settings.autoRefreshOnSwitch && clickable,
                firstRequester = detailFirstRequester,
                extraNote = if (clickable) {
                  "当前已开启：每次切回推荐 / 热门 / 分区时自动换一批内容。从播放返回不会刷新，焦点也不会丢。"
                } else {
                  "需要先开启「焦点自动确认」才能生效；否则切页不自动跳转，刷新开关无意义。"
                },
                onToggle = onAutoRefreshOnSwitchChange,
                enabledForClick = clickable,
              )
            }
            SettingItem.HomeSections -> {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HomeSection.DefaultOrder.forEachIndexed { index, section ->
                  val checked = settings.enabledHomeSections.contains(section)
                  V3ToggleRow(
                    title = "${index + 1}. ${homeSectionLabel(section)}",
                    description = homeSectionDescription(section),
                    checked = checked,
                    modifier = if (index == 0) Modifier.focusRequester(detailFirstRequester) else Modifier,
                    onClick = { onHomeSectionEnabledChange(section, !checked) },
                  )
                }
              }
              Spacer(Modifier.height(8.dp))
              V3InfoNote("关闭只影响顶部标签是否显示，不删除分区数据；全部关闭时仍保留「推荐」。")
            }

            SettingItem.About -> {
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                V3FocusSurface(
                  modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(detailFirstRequester),
                  shape = RoundedCornerShape(11.dp),
                  restingBg = Color(0x0FFFFFFF),
                  focusedBg = Color(0x24FB7299),
                  restingBorderColor = Color(0x17FFFFFF),
                  focusedBorderColor = V3Colors.Pink,
                  focusedScale = 1.01f,
                  contentAlignment = Alignment.CenterStart,
                  onClick = { onVersionTapped() },
                ) {
                  Column(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = "BiliTV Native",
                          color = V3Colors.TextPrimary,
                          fontSize = 13.sp,
                          fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                          text = "Version ${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE} · UI v3",
                          color = V3Colors.TextTertiary,
                          fontSize = 8.sp,
                        )
                      }
                      Box(
                        modifier = Modifier
                          .clip(RoundedCornerShape(6.dp))
                          .background(Color(0x29FB7299))
                          .padding(horizontal = 6.dp, vertical = 2.dp),
                      ) {
                        Text(text = "正式版", color = Color(0xFFFFA6C3), fontSize = 7.sp, fontWeight = FontWeight.Bold)
                      }
                    }
                    Text(
                      text = "更新状态：${updateRowValue.ifBlank { "可检查更新" }}",
                      color = Color(0xFFC8BCC6),
                      fontSize = 8.5.sp,
                    )
                    Text(
                      text = if (devUnlocked) {
                        "开发者选项已开启 · 左侧列表最下方可进入「简繁转换」"
                      } else {
                        "版本号连按 5 次开启开发者选项（已按 $versionTapCount/5）"
                      },
                      color = if (devUnlocked) Color(0xFFFFA6C3) else V3Colors.TextTertiary,
                      fontSize = 8.sp,
                    )
                  }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                  V3PillButton(
                    text = "检查更新",
                    onClick = onCheckUpdate,
                    primary = true,
                  )
                  Text(
                    text = "发现新版本会先下载并校验签名/SHA-256，再询问是否安装。",
                    color = V3Colors.TextTertiary,
                    fontSize = 8.sp,
                  )
                }
                Text(
                  text = "本次版本：按 UI v3 重构侧栏、推荐、热门、动漫、影视、精选、搜索、片单、设置与账号抽屉，保留原播放与账号能力。",
                  color = V3Colors.TextTertiary,
                  fontSize = 8.5.sp,
                  lineHeight = 12.sp,
                )
                V3InfoNote("此应用为非官方电视端客户端，仅用于个人学习与家庭观影；接口与内容版权归哔哩哔哩所有。")
              }
            }

            SettingItem.Cache -> {
              Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color(0x0FFFFFFF))
                    .border(1.dp, Color(0x17FFFFFF), RoundedCornerShape(11.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                  verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                  Text(text = "当前占用", color = V3Colors.TextTertiary, fontSize = 8.sp)
                  Text(
                    text = cacheSizeText,
                    color = V3Colors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                  )
                  Text(text = "含封面缩略图、播放器缓冲与临时文件", color = V3Colors.TextTertiary, fontSize = 8.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                  V3PillButton(
                    text = "清除缓存",
                    onClick = onClearCache,
                    modifier = Modifier.focusRequester(detailFirstRequester),
                  )
                  Text(text = "不会退出登录，也不会删除观看历史与收藏", color = V3Colors.TextTertiary, fontSize = 8.sp)
                }
              }
            }
          }
          Spacer(Modifier.height(10.dp))
        }
      }
    }
  }
}

@Composable
private fun SettingsGroupHeader(group: SettingGroup) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(start = 5.dp, end = 5.dp, bottom = 4.dp),
  ) {
    Text(
      text = group.label,
      color = Color(0xC2FFFFFF),
      fontSize = 8.sp,
      fontWeight = FontWeight.ExtraBold,
      letterSpacing = 0.5.sp,
    )
    Text(
      text = group.hint,
      color = V3Colors.TextTertiary,
      fontSize = 6.8.sp,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun SettingListRow(
  item: SettingItem,
  active: Boolean,
  settings: AppSettings,
  cacheSizeText: String,
  updateRowValue: String,
  focusRequester: FocusRequester,
  onMoveLeftToNav: () -> Boolean,
  onRequestDetail: () -> Unit,
  onSelected: () -> Unit,
) {
  val isFirst = item == SettingItem.Quality
  V3FocusSurface(
    modifier = Modifier
      .fillMaxWidth()
      .height(25.dp)
      .focusRequester(focusRequester)
      .onFocusChanged { if (it.isFocused) onSelected() }
      .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown) {
          when (event.key) {
            // 首个设置项位于页面最上方，UP 留在原地，避免几何跳到侧栏。
            Key.DirectionUp -> if (isFirst) true else false
            Key.DirectionLeft -> onMoveLeftToNav()
            Key.DirectionRight -> {
              onRequestDetail()
              true
            }
            else -> false
          }
        } else {
          false
        }
      },
    shape = RoundedCornerShape(8.dp),
    restingBg = if (active) Color(0x2EFB7299) else Color.Transparent,
    focusedBg = Color(0x38FB7299),
    restingBorderColor = if (active) Color(0x66FB7299) else Color.Transparent,
    focusedBorderColor = V3Colors.Pink,
    restingBorderWidth = 1f,
    focusedBorderWidth = 2f,
    focusedScale = 1.02f,
    onClick = onSelected,
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        painter = painterResource(item.iconRes),
        contentDescription = null,
        tint = if (active) Color(0xFFFFB0CA) else Color(0x99FFFFFF),
        modifier = Modifier.size(10.dp),
      )
      Text(
        text = item.title,
        color = if (active) Color(0xFFFFC2D6) else Color(0xFFE9E0E7),
        fontSize = 9.sp,
        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = settingValueText(item, settings, cacheSizeText, updateRowValue),
        color = if (active) Color(0xFFFFB0CA) else V3Colors.TextTertiary,
        fontSize = 7.5.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "›",
        color = Color(0x66FFFFFF),
        fontSize = 11.sp,
      )
    }
  }
}

@Composable
private fun OptionsGrid(
  options: List<OptionSpec>,
  selectedKey: String,
  firstRequester: FocusRequester,
  onSelect: (String) -> Unit,
) {
  val columns = if (options.size >= 3) 2 else 1
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    options.chunked(columns).forEachIndexed { rowIndex, rowItems ->
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        rowItems.forEachIndexed { col, option ->
          val index = rowIndex * columns + col
          V3OptionCard(
            title = option.title,
            description = option.description,
            selected = option.key == selectedKey,
            modifier = Modifier
              .weight(1f)
              .then(if (index == 0) Modifier.focusRequester(firstRequester) else Modifier),
            swatchGradient = option.swatch,
            onClick = { onSelect(option.key) },
          )
        }
        if (rowItems.size < columns) {
          repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
        }
      }
    }
  }
}

@Composable
private fun ToggleDetail(
  checked: Boolean,
  firstRequester: FocusRequester,
  extraNote: String,
  onToggle: (Boolean) -> Unit,
  enabledForClick: Boolean = true,
  clickableWhenDisabled: Boolean = true,
  isOn: Boolean = checked,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    V3ToggleRow(
      title = if (isOn) "已开启" else "已关闭",
      description = if (isOn) "当前生效：按确认可关闭" else "当前未开启：按确认可开启",
      checked = isOn,
      modifier = Modifier
        .focusRequester(firstRequester)
        .alpha(if (enabledForClick || clickableWhenDisabled) 1f else 0.55f),
      onClick = { if (enabledForClick) onToggle(!checked) },
    )
    V3InfoNote(extraNote)
  }
}

@Composable
private fun V3ToggleRow(
  title: String,
  description: String,
  checked: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  V3FocusSurface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(11.dp),
    restingBg = if (checked) Color(0x1FFB7299) else Color(0x0AFFFFFF),
    focusedBg = if (checked) Color(0x2EFB7299) else Color(0x1FFB7299),
    restingBorderColor = if (checked) Color(0x59FB7299) else Color(0x1CFFFFFF),
    focusedBorderColor = V3Colors.Pink,
    focusedScale = 1.02f,
    onClick = onClick,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          color = V3Colors.TextPrimary,
          fontSize = 9.5.sp,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = description,
          color = V3Colors.TextTertiary,
          fontSize = 7.5.sp,
          lineHeight = 10.sp,
          maxLines = 2,
        )
      }
      // 开关胶囊
      Box(
        modifier = Modifier
          .width(34.dp)
          .height(17.dp)
          .clip(RoundedCornerShape(9.dp))
          .background(if (checked) V3Colors.Pink else Color(0x33FFFFFF)),
      ) {
        Box(
          modifier = Modifier
            .padding(horizontal = 2.dp)
            .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
            .size(13.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Color.White),
        )
      }
    }
  }
}

@Composable
private fun V3InfoNote(text: String) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(9.dp))
      .background(Color(0x0DFFFFFF))
      .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(9.dp))
      .padding(horizontal = 9.dp, vertical = 7.dp),
  ) {
    Text(
      text = text,
      color = Color(0x99FFFFFF),
      fontSize = 8.sp,
      lineHeight = 11.sp,
    )
  }
}

private fun supportMark(supported: Boolean): String = if (supported) "支持" else "不支持"

private fun qualityLabel(pref: PlaybackQualityPreference): String = when (pref) {
  PlaybackQualityPreference.Highest -> "最高"
  PlaybackQualityPreference.Q1080 -> "1080P"
  PlaybackQualityPreference.Q720 -> "720P"
  PlaybackQualityPreference.Q480 -> "480P"
}

private fun codecLabel(pref: PlaybackCodecPreference): String = when (pref) {
  PlaybackCodecPreference.Auto -> "自动"
  PlaybackCodecPreference.H264 -> "H.264"
  PlaybackCodecPreference.H265 -> "H.265"
  PlaybackCodecPreference.Av1 -> "AV1"
}

private fun performanceLabel(mode: AppVisualPerformanceMode): String = when (mode) {
  AppVisualPerformanceMode.Smooth -> "流畅"
  AppVisualPerformanceMode.Balanced -> "标准"
  AppVisualPerformanceMode.Refined -> "高级"
}

private fun themeLabel(theme: HomeThemeVariant): String = when (theme) {
  HomeThemeVariant.Pink -> "默认粉"
  HomeThemeVariant.Black -> "深黑"
  HomeThemeVariant.Gray -> "高级灰"
  HomeThemeVariant.BlueGray -> "蓝灰"
}

private fun languageLabel(variant: ChineseTextVariant): String = when (variant) {
  ChineseTextVariant.Simplified -> "简体"
  ChineseTextVariant.HongKong -> "香港繁"
  ChineseTextVariant.Taiwan -> "台湾繁"
}

private fun autoPlayLabel(mode: PlaybackAutoPlayMode): String = when (mode) {
  PlaybackAutoPlayMode.Smart -> "智能连播"
  PlaybackAutoPlayMode.ListLoop -> "列表循环"
  PlaybackAutoPlayMode.SingleLoop -> "单集循环"
  PlaybackAutoPlayMode.Stop -> "播完停止"
}

private fun featuredBehaviorLabel(behavior: FeaturedCompletionBehavior): String = when (behavior) {
  FeaturedCompletionBehavior.Loop -> "单条循环"
  FeaturedCompletionBehavior.AutoNext -> "自动下一条"
  FeaturedCompletionBehavior.Manual -> "手动选择"
}

private fun homeSectionLabel(section: HomeSection): String = when (section) {
  HomeSection.Recommend -> "推荐"
  HomeSection.Popular -> "热门"
  HomeSection.Anime -> "动漫"
  HomeSection.Movie -> "影视"
  HomeSection.Live -> "直播"
}

private fun homeSectionDescription(section: HomeSection): String = when (section) {
  HomeSection.Recommend -> "个性化混合片单 + 继续观看主推荐"
  HomeSection.Popular -> "全站热门 UP 主视频热榜"
  HomeSection.Anime -> "番剧 / 国创 / 漫剧 / 短剧海报墙"
  HomeSection.Movie -> "电影 / 电视剧 / 纪录片 / 综艺"
  HomeSection.Live -> "哔哩哔哩直播分区与房间"
}

private fun settingValueText(
  item: SettingItem,
  settings: AppSettings,
  cacheSizeText: String,
  updateRowValue: String,
): String = when (item) {
  SettingItem.Quality -> qualityLabel(settings.playbackQualityPreference)
  SettingItem.Codec -> codecLabel(settings.playbackCodecPreference)
  SettingItem.AutoPlay -> autoPlayLabel(settings.playbackAutoPlayMode)
  SettingItem.SeekSprites -> if (settings.seekPreviewSpritesEnabled) "开启" else "关闭"
  SettingItem.AirJump -> if (settings.airJumpAssistantEnabled) "开启" else "关闭"
  SettingItem.ExitConfirm -> if (settings.confirmPlaybackExit) "开启" else "关闭"
  SettingItem.FeaturedCompletion -> featuredBehaviorLabel(settings.featuredCompletionBehavior)
  SettingItem.Performance -> performanceLabel(settings.visualPerformanceMode)
  SettingItem.LiquidGlass -> if (settings.liquidGlassCardsEnabled) "开启" else "关闭"
  SettingItem.Theme -> themeLabel(settings.homeThemeVariant)
  SettingItem.Language -> languageLabel(settings.chineseTextVariant)
  SettingItem.Clock -> if (settings.showClock) "显示" else "隐藏"
  SettingItem.MiniProgress -> if (settings.showMiniProgressBar) "显示" else "隐藏"
  SettingItem.AutoReturnHome -> if (settings.autoReturnHomeOnCompletion) "开启" else "关闭"
  SettingItem.AutoConfirm -> if (settings.autoConfirmOnFocus) "开启" else "关闭"
  SettingItem.AutoRefresh -> if (settings.autoRefreshOnSwitch) "开启" else "关闭"
  SettingItem.HomeSections -> "${settings.enabledHomeSections.size}/${HomeSection.entries.size}"
  SettingItem.About -> updateRowValue.ifBlank { "v${BuildConfig.VERSION_NAME}" }
  SettingItem.Cache -> cacheSizeText
}