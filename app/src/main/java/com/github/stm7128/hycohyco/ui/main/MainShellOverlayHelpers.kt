package com.github.stm7128.hycohyco.ui.main

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.search.SearchViewModel
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel

/**
 * 全画面表示状態に応じた画面回転およびシステムバー非表示を切り替える。
 */
internal fun applyFullscreenSystemState(
    activity: Activity?,
    fullscreenActive: Boolean,
    isPortraitVideo: Boolean
) {
    activity ?: return
    activity.requestedOrientation = if (fullscreenActive && !isPortraitVideo) {
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    } else {
        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    if (fullscreenActive) {
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}

/**
 * 通常動画またはショート動画 ID を判別して適切なプレイヤーを起動する。
 */
internal fun launchPlayStandardOrShort(
    videoId: String,
    posMs: Long?,
    forceOffline: Boolean,
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    playerViewModel: PlayerViewModel,
    shortsViewModel: ShortsViewModel,
    context: Context,
    openShort: (String, List<VideoSummary>) -> Unit
) {
    if (videoId.startsWith("ss", ignoreCase = true) && !forceOffline && posMs == null) {
        openShort(videoId, emptyList())
    } else {
        releaseShortsForStandardPlayback(shortsViewModel, selectedTab, onSelectTab)
        playerViewModel.playVideo(
            videoId = videoId,
            context = context,
            initialPositionMs = posMs,
            forceOffline = forceOffline
        )
    }
}

/**
 * タグタップ時に検索画面へ遷移し、適切なモード（通常/ショート）でタグ検索を開始する。
 */
internal fun launchSearchTagFromShell(
    tag: String,
    isShorts: Boolean,
    playerViewModel: PlayerViewModel,
    shortsViewModel: ShortsViewModel,
    searchViewModel: SearchViewModel,
    onSelectTab: (MainTab) -> Unit
) {
    if (isShorts) {
        shortsViewModel.closeOverlay()
        shortsViewModel.stopShortsPlayback()
    } else {
        playerViewModel.minimizePlayer()
    }
    onSelectTab(MainTab.SEARCH)
    searchViewModel.searchTag(tag = tag, isShorts = isShorts)
}

/** 通常プレイヤーが共有の再生エンジンを使う前にショートの所有を解放する。 */
internal fun releaseShortsForStandardPlayback(
    shortsViewModel: ShortsViewModel,
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit
) {
    shortsViewModel.closeOverlay()
    shortsViewModel.stopShortsPlayback()
    if (selectedTab == MainTab.SHORTS) onSelectTab(MainTab.HOME)
}
