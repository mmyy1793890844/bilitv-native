package com.kirin.bilitv.core.i18n

import com.github.houbb.opencc4j.util.ZhConverterUtil
import com.github.houbb.opencc4j.util.ZhHkConverterUtil
import com.github.houbb.opencc4j.util.ZhTwConverterUtil

fun interface ChineseTextConverter {
  fun convert(text: String): String
}

object ChineseTextConverters {
  // B3/B9：简体分支不能再是恒等函数。接口/PGC/搜索返回的繁体标题、
  // UP 主名、评论等必须在这里真正转成简体；空串直接跳过，避免转换器开销。
  val Simplified = ChineseTextConverter { text ->
    if (text.isBlank()) text else ZhConverterUtil.toSimple(text)
  }

  fun forVariant(variant: ChineseTextVariant): ChineseTextConverter {
    return when (variant) {
      ChineseTextVariant.Simplified -> Simplified
      ChineseTextVariant.HongKong -> ChineseTextConverter { text ->
        if (text.isBlank()) text else ZhHkConverterUtil.toTraditional(text)
      }
      ChineseTextVariant.Taiwan -> ChineseTextConverter { text ->
        if (text.isBlank()) text else ZhTwConverterUtil.toTraditional(text)
      }
    }
  }
}
