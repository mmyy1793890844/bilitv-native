package com.kirin.bilitv.ui.featured

/**
 * 精选信息层当前把焦点放在哪儿：视频区 / 进度条 / 控件行。
 *
 * UIUX-01 之后控件语义收敛到 [com.kirin.bilitv.ui.player.PlayerControl]，
 * 精选不再单独维护一套控件枚举与绘制件，本文件只保留焦点区域定义。
 */
internal enum class FeaturedFocusArea {
  Video,
  Progress,
  Control,
}
