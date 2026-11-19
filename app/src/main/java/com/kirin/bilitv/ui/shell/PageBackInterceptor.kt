package com.kirin.bilitv.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/**
 * FIX-BACK-01：页面级返回优先权。
 *
 * 壳层根节点的 onPreviewKeyEvent 比页面更早拿到 Back（预览从根到叶派发），
 * 因此搜索页/PGC 分区/直播首页写在页面上的 Back 分支此前都是死代码：
 * 按返回会直接走壳层退出确认，而不是「回键盘 / 回顶部栏 / 收键盘」。
 *
 * 这里用一个小栈把页面返回注册到壳层：壳层在 handleShellBack 之前按后进先出问一遍，
 * 返回 true = 页面已消费（不再退页）；false = 页面没处理，继续走壳层原有语义。
 * 同一时刻只有一个 destination，栈深通常是 1；用栈是为了覆盖页面内临时覆盖层叠加。
 */
@Stable
internal class PageBackInterceptor {
  private val handlers = ArrayList<() -> Boolean>()

  fun dispatch(): Boolean {
    val snapshot = synchronized(this) { handlers.toList() }
    for (index in snapshot.lastIndex downTo 0) {
      if (snapshot[index]()) return true
    }
    return false
  }

  internal fun register(handler: () -> Boolean): () -> Unit {
    synchronized(this) { handlers.add(handler) }
    return { synchronized(this) { handlers.remove(handler) } }
  }
}

/**
 * 页面把「当前是否该由我处理 Back」注册给壳层。enabled=false 时不注册，
 * 保证焦点在侧栏/顶部栏时仍然走壳层原有退出逻辑。
 */
@Composable
internal fun RegisterPageBackHandler(
  interceptor: PageBackInterceptor?,
  enabled: Boolean,
  handler: () -> Boolean,
) {
  val latestHandler by rememberUpdatedState(handler)
  DisposableEffect(interceptor, enabled) {
    if (interceptor == null || !enabled) {
      onDispose { }
    } else {
      val registered: () -> Boolean = { latestHandler() }
      val release = interceptor.register(registered)
      onDispose { release() }
    }
  }
}
