package com.github.stm7128.hycohyco.ui.guide

/**
 * 操作ガイド内の単一再生制御を担う純粋 Kotlin 状態機械。
 *
 * - 同時再生は常に 1 項目まで。
 * - `generation` で古いアニメーションの完了通知を完全に無効化する。
 * - `expansionSessionId` で高速切替・再展開時の古い座標通知を完全に分離する。
 * - `pendingReplayRequestId` で手動再実演の保留要求・連打・古いスクロール通知を分離する。
 * - 展開単位の自動再生履歴（`autoPlayedForCurrentExpansion`）を保持し、
 *   画面外停止後の再表示・ライフサイクル復帰・再構成で自動再生を繰り返さない。
 */
class GuideDemoPlaybackController(
    initialReducedMotion: Boolean = false,
    private val startVisibleFraction: Float = GUIDE_DEMO_START_VISIBLE_FRACTION,
    private val stopVisibleFraction: Float = GUIDE_DEMO_STOP_VISIBLE_FRACTION,
) {
    var state: GuideDemoPlaybackState = GuideDemoPlaybackState(isReducedMotion = initialReducedMotion)
        private set

    private var expandedItemId: GuideItemId? = null
    private var expansionSessionId: Long = 0L
    private var autoPlayedForCurrentExpansion: Boolean = false
    private var isLifecycleActive: Boolean = true
    private var isSheetDismissing: Boolean = false
    private var hasOtherOverlay: Boolean = false
    private var currentDemoVisibleFraction: Float = 0f
    private var hasMeasuredVisibility: Boolean = false
    private var pendingReplayItemId: GuideItemId? = null
    private var pendingReplayRequestId: Long = 0L

    val currentExpansionSessionId: Long
        get() = expansionSessionId

    private val isBlocked: Boolean
        get() = state.isReducedMotion || isSheetDismissing || !isLifecycleActive || hasOtherOverlay

    /**
     * 展開項目の変更を反映する。
     * 展開直後は実デモの座標が再測定されるまで未確定・可視率 `0f` として扱う。
     */
    fun onExpandedItemChanged(itemId: GuideItemId?): GuideDemoPlaybackState {
        if (expandedItemId == itemId) return state
        expandedItemId = itemId
        expansionSessionId++
        autoPlayedForCurrentExpansion = false
        currentDemoVisibleFraction = 0f
        hasMeasuredVisibility = false
        pendingReplayItemId = null
        state = state.copy(
            activeItemId = itemId,
            phase = GuideDemoPhase.IDLE,
            generation = state.generation + 1L,
            expansionSessionId = expansionSessionId,
            pendingReplayItemId = null,
            pendingReplayRequestId = pendingReplayRequestId,
        )
        return state
    }

    /**
     * シートの閉鎖開始／再オープンを通知する。閉鎖時は再生・保留要求を即時無効化する。
     */
    fun onSheetDismissingChanged(dismissing: Boolean): GuideDemoPlaybackState {
        isSheetDismissing = dismissing
        if (dismissing) {
            currentDemoVisibleFraction = 0f
            hasMeasuredVisibility = false
            stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
        }
        return state
    }

    /**
     * 他シート・ダイアログの前面表示状態を通知する。表示中は再生停止・保留無効化し開始を抑止する。
     */
    fun onHasOtherOverlayChanged(active: Boolean): GuideDemoPlaybackState {
        if (hasOtherOverlay == active) return state
        hasOtherOverlay = active
        if (active) {
            if (state.phase == GuideDemoPhase.PLAYING) {
                stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
            } else {
                clearPendingReplay()
            }
        }
        return state
    }

    /**
     * アプリのフォアグラウンド／バックグラウンド遷移を通知する。
     * バックグラウンド移行時は再生停止・保留無効化し、復帰しても自動再開しない。
     */
    fun onLifecycleActiveChanged(active: Boolean): GuideDemoPlaybackState {
        isLifecycleActive = active
        if (!active) {
            if (state.phase == GuideDemoPhase.PLAYING) {
                stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
            } else {
                clearPendingReplay()
            }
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
            if (state.phase == GuideDemoPhase.PLAYING) {
                stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
            } else {
                clearPendingReplay()
            }
        }
        return state
    }

    /**
     * 展開中デモ本体の可視率（0..1）更新を反映する。
     *
     * - 再生中に未確定または [stopVisibleFraction] 未満へ下がった場合は即時停止（[GuideDemoPhase.STOPPED]）。
     * - 保留中の手動再実演要求があるときに [startVisibleFraction] 以上が確定したら即座に開始。
     * - 保留要求がなく、初回待機中（[GuideDemoPhase.IDLE] かつ未自動再生）で [startVisibleFraction] 以上なら 1 回だけ自動開始。
     */
    fun onDemoVisibilityChanged(
        itemId: GuideItemId,
        sessionId: Long,
        visibleFraction: Float,
        isMeasured: Boolean = true,
    ): GuideDemoPlaybackState {
        if (itemId != expandedItemId || sessionId != expansionSessionId) return state
        val valid = isMeasured && visibleFraction.isFinite()
        val fraction = if (valid) visibleFraction.coerceIn(0f, 1f) else 0f
        hasMeasuredVisibility = valid
        currentDemoVisibleFraction = fraction

        if (state.phase == GuideDemoPhase.PLAYING &&
            state.activeItemId == itemId &&
            (!valid || fraction < stopVisibleFraction)
        ) {
            stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
            return state
        }

        if (pendingReplayItemId == itemId) {
            if (isBlocked) {
                clearPendingReplay()
                return state
            }
            if (valid && fraction >= startVisibleFraction) {
                startPlaying(itemId)
            }
            return state
        }
        return if (valid) tryAutoStart() else state
    }

    /**
     * 明示的な「もう一度見る」操作。
     *
     * 可視状態が確定しており [startVisibleFraction] 以上なら即座に先頭から再生し、
     * 不足または未確定なら保留要求を記録して静止状態（[GuideDemoPhase.STOPPED]）のままスクロール完了を待つ。
     */
    fun replay(itemId: GuideItemId): GuideDemoPlaybackState {
        if (isBlocked || expandedItemId != itemId) {
            clearPendingReplay()
            return state
        }
        autoPlayedForCurrentExpansion = true
        if (hasMeasuredVisibility && currentDemoVisibleFraction >= startVisibleFraction) {
            startPlaying(itemId)
            return state
        }
        pendingReplayItemId = itemId
        pendingReplayRequestId++
        state = state.copy(
            activeItemId = itemId,
            phase = GuideDemoPhase.STOPPED,
            generation = state.generation + 1L,
            pendingReplayItemId = itemId,
            pendingReplayRequestId = pendingReplayRequestId,
        )
        return state
    }

    /**
     * 保留中の手動再実演スクロールが完了したときの最終可視率を反映する。
     * 条件を満たせない場合は保留を破棄して再操作可能な静止状態へ戻す。
     */
    fun onPendingReplayScrollFinished(
        itemId: GuideItemId,
        sessionId: Long,
        requestId: Long,
        visibleFraction: Float,
        isMeasured: Boolean = true,
    ): GuideDemoPlaybackState {
        if (sessionId != expansionSessionId || pendingReplayItemId != itemId || pendingReplayRequestId != requestId) {
            return state
        }
        val valid = isMeasured && visibleFraction.isFinite()
        val fraction = if (valid) visibleFraction.coerceIn(0f, 1f) else 0f
        hasMeasuredVisibility = valid
        currentDemoVisibleFraction = fraction

        if (!isBlocked && expandedItemId == itemId && valid && fraction >= startVisibleFraction) {
            startPlaying(itemId)
        } else {
            clearPendingReplay()
        }
        return state
    }

    /**
     * ユーザーの手動スクロール・キャンセル等により保留中の手動再実演要求を破棄する。
     */
    fun cancelPendingReplay(
        itemId: GuideItemId,
        sessionId: Long,
        requestId: Long,
    ): GuideDemoPlaybackState {
        if (sessionId != expansionSessionId || pendingReplayItemId != itemId || pendingReplayRequestId != requestId) {
            return state
        }
        clearPendingReplay()
        return state
    }

    /**
     * 明示的な「停止」操作で静止図へ移行する。
     */
    fun stop(itemId: GuideItemId): GuideDemoPlaybackState {
        if (state.activeItemId == itemId && state.phase == GuideDemoPhase.PLAYING) {
            stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
        } else if (pendingReplayItemId == itemId) {
            clearPendingReplay()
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
     * コンポジション破棄時に進行中の再生・保留要求を無効化する。
     */
    fun onDisposed(): GuideDemoPlaybackState {
        currentDemoVisibleFraction = 0f
        hasMeasuredVisibility = false
        stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
        return state
    }

    private fun tryAutoStart(): GuideDemoPlaybackState {
        val target = expandedItemId ?: return state
        if (autoPlayedForCurrentExpansion || isBlocked) return state
        if (!hasMeasuredVisibility || currentDemoVisibleFraction < startVisibleFraction) return state
        autoPlayedForCurrentExpansion = true
        startPlaying(target)
        return state
    }

    private fun startPlaying(itemId: GuideItemId) {
        pendingReplayItemId = null
        state = state.copy(
            activeItemId = itemId,
            phase = GuideDemoPhase.PLAYING,
            generation = state.generation + 1L,
            pendingReplayItemId = null,
            pendingReplayRequestId = pendingReplayRequestId,
        )
    }

    private fun clearPendingReplay() {
        if (pendingReplayItemId != null || state.pendingReplayItemId != null) {
            pendingReplayItemId = null
            state = state.copy(pendingReplayItemId = null)
        }
    }

    private fun stopCurrent(nextPhase: GuideDemoPhase, markAutoPlayed: Boolean) {
        if (markAutoPlayed) {
            autoPlayedForCurrentExpansion = true
        }
        pendingReplayItemId = null
        if (state.activeItemId != null || state.phase == GuideDemoPhase.PLAYING || state.pendingReplayItemId != null) {
            state = state.copy(
                phase = nextPhase,
                generation = state.generation + 1L,
                pendingReplayItemId = null,
            )
        }
    }
}
