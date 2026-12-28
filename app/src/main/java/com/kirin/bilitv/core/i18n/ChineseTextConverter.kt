package com.kirin.bilitv.core.i18n

fun interface ChineseTextConverter {
  fun convert(text: String): String
}

object ChineseTextConverters {
  // 1.3.33：应用只保留简体中文，彻底移除繁简转换与繁体偏好；这里保持零开销恒等函数。
  val Simplified = ChineseTextConverter { text -> text }
}