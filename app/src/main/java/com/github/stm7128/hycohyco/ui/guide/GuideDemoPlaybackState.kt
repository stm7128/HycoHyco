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
    val pendingReplayItemId: GuideItemId? = null,
    val pendingReplayRequestId: Long = 0L,
) {
    fun isPlaying(id: GuideItemId): Boolean =
        !isReducedMotion && activeItemId == id && phase == GuideDemoPhase.PLAYING

    fun phaseFor(id: GuideItemId): GuideDemoPhase = when {
        isReducedMotion -> GuideDemoPhase.STOPPED
        activeItemId == id -> phase
        else -> GuideDemoPhase.IDLE
    }

    fun hasPendingReplay(id: GuideItemId): Boolean =
        !isReducedMotion && pendingReplayItemId == id
}

/**
 * システムのアニメーション倍率が 0 以下（動きの軽減）かどうかを判定する純粋関数。
 */
fun isReducedMotionScale(scale: Float): Boolean = !scale.isNaN() && scale <= 0f
