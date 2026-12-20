package com.example.glasslauncher

import android.content.pm.ApplicationInfo
import androidx.annotation.StringRes

/** App Library grupları. Android'in ApplicationInfo.category değerinden türetilir. */
enum class Category(@StringRes val title: Int) {
    SOCIAL(R.string.cat_social),
    PRODUCTIVITY(R.string.cat_productivity),
    CREATIVITY(R.string.cat_creativity),
    ENTERTAINMENT(R.string.cat_entertainment),
    GAMES(R.string.cat_games),
    INFORMATION(R.string.cat_information),
    TRAVEL(R.string.cat_travel),
    UTILITIES(R.string.cat_utilities);

    companion object {
        fun from(androidCategory: Int): Category = when (androidCategory) {
            ApplicationInfo.CATEGORY_SOCIAL -> SOCIAL
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> PRODUCTIVITY
            ApplicationInfo.CATEGORY_IMAGE -> CREATIVITY
            ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> ENTERTAINMENT
            ApplicationInfo.CATEGORY_GAME -> GAMES
            ApplicationInfo.CATEGORY_NEWS -> INFORMATION
            ApplicationInfo.CATEGORY_MAPS -> TRAVEL
            else -> UTILITIES
        }
    }
}
