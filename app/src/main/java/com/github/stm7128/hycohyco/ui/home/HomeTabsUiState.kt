package com.github.stm7128.hycohyco.ui.home

import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.util.safeLogE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach

internal const val HOME_TAB_LAYOUT_LOAD_ERROR_MESSAGE = "ホームタブ設定の読み込みに失敗しました"

/**
 * ホーム画面上部タブの表示一覧・選択中タブ・配置読込状態をまとめた UI 状態。
 *
 * 表示一覧と選択タブを単一スナップショットで配信し、ラベル・添字・本文表示の不整合を防ぐ。
 *
 * @property visibleModes 表示順を保った表示対象タブ一覧（最低1件）
 * @property selectedMode 現在表示中のタブ ID
 * @property isLayoutReady 初回設定確定（または失敗時の暫定確定）が完了しているか
 * @property layoutError タブ配置読込に失敗した場合の再試行案内メッセージ
 * @property isLayoutRetrying タブ配置の再試行購読が進行中か
 */
data class HomeTabsUiState(
    val visibleModes: List<HomeMode> = HomeTabLayout.DEFAULT_ORDER,
    val selectedMode: HomeMode = HomeTabLayout.DEFAULT_STARTUP_MODE,
    val isLayoutReady: Boolean = false,
    val layoutError: String? = null,
    val isLayoutRetrying: Boolean = false,
) {
    /** 表示タブが2件以上かつ配置確定済みのときのみ上部タブ列を表示する。 */
    val showTabBar: Boolean
        get() = isLayoutReady && visibleModes.size > 1

    /** [visibleModes] 上における現在の選択添字。 */
    val selectedTabIndex: Int
        get() = visibleModes.indexOf(selectedMode).coerceAtLeast(0)
}

/**
 * タブ配置解決時の遷移結果。
 */
internal data class HomeTabTransitionResult(
    val nextState: HomeTabsUiState,
    val shouldFetchSelectedMode: Boolean,
)

/**
 * 初回設定確定・設定変更・読込失敗の遷移を共通規則で解決する純粋関数。
 *
 * 初回失敗後の再試行成功時、フォールバック中に手動選択していなければ保存済み起動先を適用し、
 * 手動選択済みであれば表示列に残っている限りその選択を維持する。
 */
internal fun resolveHomeTabLayoutTransition(
    current: HomeTabsUiState,
    newLayout: HomeTabLayout,
    hasResolvedInitialLayout: Boolean,
    preserveCurrentSelection: Boolean = hasResolvedInitialLayout,
    layoutError: String? = null,
    isLayoutRetrying: Boolean = false,
): HomeTabTransitionResult {
    val previousMode = current.selectedMode
    val nextMode = if (!preserveCurrentSelection) {
        newLayout.defaultHomeMode
    } else {
        newLayout.resolveSelectedMode(previousMode)
    }
    val nextState = HomeTabsUiState(
        visibleModes = newLayout.visibleModes,
        selectedMode = nextMode,
        isLayoutReady = true,
        layoutError = layoutError,
        isLayoutRetrying = isLayoutRetrying,
    )
    val shouldFetch = !hasResolvedInitialLayout || nextMode != previousMode
    return HomeTabTransitionResult(
        nextState = nextState,
        shouldFetchSelectedMode = shouldFetch,
    )
}

internal fun HomeViewModel.observeHomeTabLayoutInternal(isRetry: Boolean = false) {
    val repo = themeRepository ?: return
    if (isRetry && (isLayoutObserveRetrying || (layoutObserveJob?.isActive == true && tabsUiState.value.layoutError == null))) {
        return
    }
    val generation = ++layoutObserveGeneration
    isLayoutObserveRetrying = isRetry
    if (isRetry) {
        commitTabsUiState(tabsUiState.value.copy(isLayoutRetrying = true))
    }
    layoutObserveJob?.cancel()
    layoutObserveJob = repo.homeTabLayout
        .distinctUntilChanged()
        .onEach { layout ->
            if (generation != layoutObserveGeneration) return@onEach
            isLayoutObserveRetrying = false
            applyResolvedTabLayoutInternal(
                layout = layout,
                layoutError = null,
                isAuthoritative = true,
            )
        }
        .catch { error ->
            if (error is CancellationException) throw error
            if (generation != layoutObserveGeneration) return@catch
            isLayoutObserveRetrying = false
            layoutObserveJob = null
            safeLogE("HomeViewModel", "ホームタブ設定の監視に失敗", error)
            val fallback = if (hasLoadedAuthoritativeLayout) latestLayout else HomeTabLayout()
            applyResolvedTabLayoutInternal(
                layout = fallback,
                layoutError = HOME_TAB_LAYOUT_LOAD_ERROR_MESSAGE,
                isAuthoritative = false,
            )
        }
        .onCompletion { cause ->
            if (generation == layoutObserveGeneration && cause != null) {
                isLayoutObserveRetrying = false
            }
        }
        .launchIn(scope)
}

internal fun HomeViewModel.applyResolvedTabLayoutInternal(
    layout: HomeTabLayout,
    layoutError: String?,
    isAuthoritative: Boolean = true,
) {
    val preserveCurrentSelection = when {
        isAuthoritative -> hasLoadedAuthoritativeLayout || hasUserManuallySelectedMode
        else -> hasLoadedAuthoritativeLayout || tabsUiState.value.isLayoutReady
    }
    latestLayout = layout
    val transition = resolveHomeTabLayoutTransition(
        current = tabsUiState.value,
        newLayout = layout,
        hasResolvedInitialLayout = hasAppliedInitialMode,
        preserveCurrentSelection = preserveCurrentSelection,
        layoutError = layoutError,
        isLayoutRetrying = false,
    )
    hasAppliedInitialMode = true
    if (isAuthoritative) {
        hasLoadedAuthoritativeLayout = true
    }
    commitTabsUiState(transition.nextState)
    if (transition.shouldFetchSelectedMode) {
        ensureFeedLoadedForMode(transition.nextState.selectedMode)
    }
}

internal fun HomeViewModel.ensureFeedLoadedForMode(mode: HomeMode) {
    when (mode) {
        HomeMode.RECOMMEND -> {
            if (recommendFeed.value.videos.isEmpty() && !isRecommendLoading.value) {
                loadRecommendFeed()
            }
        }
        HomeMode.FOLLOW -> {
            if (isUserLoggedIn.value && followFeed.value.isEmpty() && !isFollowLoading.value) {
                loadFollowFeed()
            }
        }
        HomeMode.SHORTS -> {
            if (shortsFeed.value.isEmpty() && !isShortsLoading.value) {
                loadShortsFeed()
            }
        }
        HomeMode.RANKING -> {
            if (uiState.value !is HomeRankingUiState.Success && !isRankingRequestActive()) {
                loadRanking(selectedGenre.value, selectedTerm.value)
            }
        }
        HomeMode.TAG_WATCH -> ensureTagWatchLoadedInternal()
    }
}
