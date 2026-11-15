package com.kirin.bilitv.ui.home

import androidx.annotation.StringRes
import com.kirin.bilitv.R
import com.kirin.bilitv.core.model.HomeSection

@StringRes
fun HomeSection.titleRes(): Int {
  return when (this) {
    HomeSection.Recommend -> R.string.home_section_recommend
    HomeSection.Popular -> R.string.home_section_popular
    HomeSection.Anime -> R.string.home_section_anime
    HomeSection.Movie -> R.string.home_section_movie
    HomeSection.Live -> R.string.home_section_live
  }
}
