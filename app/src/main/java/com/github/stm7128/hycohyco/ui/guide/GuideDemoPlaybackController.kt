package com.github.stm7128.hycohyco.ui.guide

/**
 * 操作デモの再生状態。
 */
enum class GuideDemoPhase {
    /** まだ開始していない待機状態（静止図表示） */
    IDLE,

    /** 1 回分のアニメーションを再生中 */
    PLAYING,

    /** ユーザー操作・画面外移動・ライフサイクル等で停止（静止図表示） */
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
    val expansionSessionId: Long = 0L,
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
 * - `expansionSessionId` で高速切替・再展開時の古い座標通知を完全に分離する。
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

    val currentExpansionSessionId: Long
        get() = expansionSessionId

    /**
     * 展開項目の変更を反映する。
     *
     * 同じ項目が再度明示展開された場合のみ、その展開での 1 回自動再生を許可する。
     * 展開直後は実デモの座標が再測定されるまで可視率を `0f` として扱う。
     */
    fun onExpandedItemChanged(itemId: GuideItemId?): GuideDemoPlaybackState {
        if (expandedItemId == itemId) return state
        expandedItemId = itemId
        expansionSessionId++
        autoPlayedForCurrentExpansion = false
        currentDemoVisibleFraction = 0f
        state = state.copy(
            activeItemId = itemId,
            phase = GuideDemoPhase.IDLE,
            generation = state.generation + 1L,
            expansionSessionId = expansionSessionId,
        )
        return state
    }

    /**
     * シートの閉鎖開始／再オープンを通知する。閉鎖時は再生を即時停止する。
     */
    fun onSheetDismissingChanged(dismissing: Boolean): GuideDemoPlaybackState {
        isSheetDismissing = dismissing
        if (dismissing) {
            currentDemoVisibleFraction = 0f
            stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
        }
        return state
    }

    /**
     * 他シート・ダイアログの前面表示状態を通知する。表示中は再生停止し開始を抑止する。
     */
    fun onHasOtherOverlayChanged(active: Boolean): GuideDemoPlaybackState {
        if (hasOtherOverlay == active) return state
        hasOtherOverlay = active
        if (active && state.phase == GuideDemoPhase.PLAYING) {
            stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
        }
        return state
    }

    /**
     * アプリのフォアグラウンド／バックグラウンド遷移を通知する。
     *
     * バックグラウンド移行時は再生を停止し、復帰しても自動再開しない。
     */
    fun onLifecycleActiveChanged(active: Boolean): GuideDemoPlaybackState {
        isLifecycleActive = active
        if (!active && state.phase == GuideDemoPhase.PLAYING) {
            stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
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
            stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = state.phase == GuideDemoPhase.PLAYING)
        }
        return state
    }

    /**
     * 展開中デモ本体の可視率（0..1）更新を反映する。
     *
     * - 再生中に [stopVisibleFraction] 未満へ下がった場合は即時停止（[GuideDemoPhase.STOPPED]）。
     * - 初回待機中（[GuideDemoPhase.IDLE] かつ未自動再生）に [startVisibleFraction] 以上なら 1 回だけ自動開始。
     * - 停止・完了後に再表示されても自動再開しない。
     */
    fun onDemoVisibilityChanged(
        itemId: GuideItemId,
        sessionId: Long,
        visibleFraction: Float,
    ): GuideDemoPlaybackState {
        if (itemId != expandedItemId || sessionId != expansionSessionId) return state
        val fraction = if (visibleFraction.isFinite()) visibleFraction.coerceIn(0f, 1f) else 0f
        currentDemoVisibleFraction = fraction

        if (state.phase == GuideDemoPhase.PLAYING && state.activeItemId == itemId && fraction < stopVisibleFraction) {
            stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
            return state
        }
        return tryAutoStart()
    }

    /**
     * 明示的な「もう一度見る」操作で先頭から再生を開始する。
     */
    fun replay(itemId: GuideItemId): GuideDemoPlaybackState {
        if (state.isReducedMotion || isSheetDismissing || !isLifecycleActive || hasOtherOverlay) return state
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
            stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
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
        currentDemoVisibleFraction = 0f
        stopCurrent(GuideDemoPhase.STOPPED, markAutoPlayed = true)
        return state
    }

    private fun tryAutoStart(): GuideDemoPlaybackState {
        val target = expandedItemId ?: return state
        if (autoPlayedForCurrentExpansion) return state
        if (state.isReducedMotion || isSheetDismissing || !isLifecycleActive || hasOtherOverlay) return state
        if (currentDemoVisibleFraction < startVisibleFraction) return state
        autoPlayedForCurrentExpansion = true
        state = state.copy(
            activeItemId = target,
            phase = GuideDemoPhase.PLAYING,
            generation = state.generation + 1L,
        )
        return state
    }

    private fun stopCurrent(nextPhase: GuideDemoPhase, markAutoPlayed: Boolean) {
        if (markAutoPlayed) {
            autoPlayedForCurrentExpansion = true
        }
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
