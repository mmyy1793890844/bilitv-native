package com.kirin.bilitv.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.kirin.bilitv.core.i18n.ChineseTextConverter
import com.kirin.bilitv.core.i18n.ChineseTextConverters

val LocalChineseTextConverter = staticCompositionLocalOf<ChineseTextConverter> {
  ChineseTextConverters.Simplified
}

@Composable
fun convertChineseText(text: String): String {
  return LocalChineseTextConverter.current.convert(text)
}
