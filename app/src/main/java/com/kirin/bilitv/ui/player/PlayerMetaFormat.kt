package com.kirin.bilitv.ui.player

import com.kirin.bilitv.core.model.VideoSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * FIX-META-01：精选与普通播放共用同一个发布日期格式（yyyy-MM-dd）。
 * 只做展示：pubdate<=0 时返回空串，由调用方跳过这一项，不伪造日期。
 */
internal fun VideoSummary.pubdateText(): String {
  if (pubdate <= 0L) return ""
  return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(pubdate * 1000L))
}
