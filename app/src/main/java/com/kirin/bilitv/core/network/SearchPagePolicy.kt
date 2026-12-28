package com.kirin.bilitv.core.network

/**
 * B 站搜索接口分页元数据判定，独立成纯函数以便单测覆盖。
 *
 * 1.3.33 回归：`search_type=video` 的原始结果会混入无 bvid 的课程卡片，过滤后条数（如 18）
 * 小于 pagesize（20）并不代表已到底；优先使用接口返回的 numPages / next。
 */
internal object SearchPagePolicy {
  const val PageSize = 20

  fun resolveHasMore(
    page: Int,
    numPages: Int,
    nextPage: Int,
    rawResultCount: Int,
    pageSize: Int = PageSize,
  ): Boolean {
    if (rawResultCount <= 0) return false
    return when {
      numPages > 0 -> page < numPages
      nextPage > 0 -> nextPage > page
      else -> rawResultCount >= pageSize
    }
  }
}