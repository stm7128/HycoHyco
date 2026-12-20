package com.github.stm7128.hycohyco.ui.guide

/**
 * 操作デモの再生状態。
 */
enum class GuideDemoPhase {
    /** まだ開始していない（静止図表示） */
    IDLE,

    /** 1 回分のアニメーションを再生中 */
    PLAYING,

    /** ユーザー操作やライフサイクルで停止（静止図表示） */
    STOPPED,

    /** 1 回分の再生が終了（静止図表示） */
    COMPLETED,
}

/**
 * 操作デモ再生コントローラーの不変スナップショット。
 */
data class GuideDemoPlaybackState(
    val activeItemId: GuideItemId? = null,
    val phase: GuideDemoPhase = GuideDemoPhase.IDLE,
    val generation: Long = 0L,
    val isReducedMotion: Boolean = false,
) {
    fun isPlaying(id: GuideItemId): Boolean =
        !isReducedMotion && activeItemId == id && phase == GuideDemoPhase.PLAYING

    fun phaseFor(id: GuideItemId): GuideDemoPhase = when {
        isReducedMotion -> GuideDemoPhase.STOPPED
        activeItemId == id -> phase
        else -> GuideDemoPhase.IDLE
    }
}

/**
 * 操作ガイド内の単一再生制御を担う純粋 Kotlin 状態機械。
 *
 * - 同時再生は常に 1 項目まで。
 * - `generation` で古いアニメーションの完了通知を完全に無効化する。
 * - 展開単位の自動再生履歴（`autoPlayedItemId`）を保持し、
 *   LazyColumn の再構成やバックグラウンド復帰で自動再生を繰り返さない。
 */
class GuideDemoPlaybackController(
    initialReducedMotion: Boolean = false,
) {
    var state: GuideDemoPlaybackState = GuideDemoPlaybackState(isReducedMotion = initialReducedMotion)
        private set

    private var expandedItemId: GuideItemId? = null
    private var autoPlayedForCurrentExpansion: Boolean = false
    private var isLifecycleActive: Boolean = true
    private var isSheetDismissing: Boolean = false
    private var visibleDemoIds: Set<GuideItemId> = emptySet()

    /**
     * 展開項目の変更を反映する。
     *
     * 同じ項目が再度明示展開された場合のみ、その展開での 1 回自動再生を許可する。
     */
    fun onExpandedItemChanged(itemId: GuideItemId?): GuideDemoPlaybackState {
        if (expandedItemId == itemId) return state
        expandedItemId = itemId
        autoPlayedForCurrentExpansion = false
        stopCurrent(GuideDemoPhase.IDLE)
        return tryAutoStart()
    }

    /**
     * シートの閉鎖開始を通知し、再生を即時停止する。
     */
    fun onSheetDismissingChanged(dismissing: Boolean): GuideDemoPlaybackState {
        isSheetDismissing = dismissing
        if (dismissing) {
            stopCurrent(GuideDemoPhase.STOPPED)
        }
        return state
    }

    /**
     * アプリのフォアグラウンド／バックグラウンド遷移を通知する。
     *
     * バックグラウンド移行時は停止し、復帰しても自動再開しない。
     */
    fun onLifecycleActiveChanged(active: Boolean): GuideDemoPlaybackState {
        isLifecycleActive = active
        if (!active) {
            stopCurrent(GuideDemoPhase.STOPPED)
        }
        return state
    }

    /**
     * システムのアニメーション倍率変更を反映する。
     */
    fun onReducedMotionChanged(reducedMotion: Boolean): GuideDemoPlaybackState {
        if (state.isReducedMotion == reducedMotion) return state
        state = state.copy(isReducedMotion = reducedMotion)
        if (reducedMotion) {
            stopCurrent(GuideDemoPhase.STOPPED)
        }
        return state
    }

    /**
     * 現在ビューポートに表示されているデモ項目集合を更新する。
     *
     * 再生中の項目が画面外へ出た場合は停止し、
     * 再表示されても自動再生は再開しない。
     */
    fun onVisibleDemoIdsChanged(ids: Set<GuideItemId>): GuideDemoPlaybackState {
        visibleDemoIds = ids
        val active = state.activeItemId
        if (state.phase == GuideDemoPhase.PLAYING && active != null && active !in ids) {
            stopCurrent(GuideDemoPhase.STOPPED)
        }
        return tryAutoStart()
    }

    /**
     * 明示的な「もう一度見る」操作で先頭から再生を開始する。
     */
    fun replay(itemId: GuideItemId): GuideDemoPlaybackState {
        if (state.isReducedMotion || isSheetDismissing || !isLifecycleActive) return state
        if (expandedItemId != itemId) return state
        autoPlayedForCurrentExpansion = true
        state = state.copy(
            activeItemId = itemId,
            phase = GuideDemoPhase.PLAYING,
            generation = state.generation + 1L,
        )
        return state
    }

    /**
     * 明示的な「停止」操作で静止図へ移行する。
     */
    fun stop(itemId: GuideItemId): GuideDemoPlaybackState {
        if (state.activeItemId == itemId && state.phase == GuideDemoPhase.PLAYING) {
            stopCurrent(GuideDemoPhase.STOPPED)
        }
        return state
    }

    /**
     * アニメーション完了を通知する。古い世代の通知は無視する。
     */
    fun onAnimationFinished(itemId: GuideItemId, generation: Long): GuideDemoPlaybackState {
        if (state.generation != generation) return state
        if (state.activeItemId != itemId || state.phase != GuideDemoPhase.PLAYING) return state
        state = state.copy(phase = GuideDemoPhase.COMPLETED)
        return state
    }

    /**
     * コンポジション破棄時に進行中の再生を無効化する。
     */
    fun onDisposed(): GuideDemoPlaybackState {
        stopCurrent(GuideDemoPhase.STOPPED)
        return state
    }

    private fun tryAutoStart(): GuideDemoPlaybackState {
        val target = expandedItemId ?: return state
        if (autoPlayedForCurrentExpansion) return state
        if (state.isReducedMotion || isSheetDismissing || !isLifecycleActive) return state
        if (target !in visibleDemoIds) return state
        autoPlayedForCurrentExpansion = true
        state = state.copy(
            activeItemId = target,
            phase = GuideDemoPhase.PLAYING,
            generation = state.generation + 1L,
        )
        return state
    }

    private fun stopCurrent(nextPhase: GuideDemoPhase) {
        if (state.activeItemId != null || state.phase == GuideDemoPhase.PLAYING) {
            state = state.copy(
                phase = nextPhase,
                generation = state.generation + 1L,
            )
        }
    }
}

/**
 * システムのアニメーション倍率が 0 以下（動きの軽減）かどうかを判定する純粋関数。
 */
fun isReducedMotionScale(scale: Float): Boolean = !scale.isNaN() && scale <= 0f
