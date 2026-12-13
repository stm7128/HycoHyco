package com.github.stm7128.hycohyco.ui.player

import kotlin.math.abs

/**
 * 自動 PiP 遷移時にヒント矩形 (`setSourceRectHint`) を提供する映像サーフェス種別
 */
enum class PipSurfaceSource {
    /** 通常展開・全画面プレイヤー (`VideoPlayerSurface`) */
    MAIN,

    /** フローティング・ミニプレイヤー (`FloatingMiniPlayer`) */
    MINI,
}

/**
 * Window 座標系での映像領域矩形（Android `Rect` 非依存の純粋値オブジェクト）
 */
data class PipRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top

    /** 面積を持ち、画面外へ完全に消えていない有効な矩形か */
    val isValid: Boolean get() = width > 0 && height > 0 && right > 0 && bottom > 0

    /** 指定ピクセル許容誤差以内でほぼ同一の矩形かを判定する */
    fun isNearlyEqual(other: PipRect?, tolerancePx: Int = DEFAULT_RECT_TOLERANCE_PX): Boolean {
        if (other == null) return false
        return abs(left - other.left) <= tolerancePx &&
            abs(top - other.top) <= tolerancePx &&
            abs(right - other.right) <= tolerancePx &&
            abs(bottom - other.bottom) <= tolerancePx
    }

    companion object {
        const val DEFAULT_RECT_TOLERANCE_PX = 2
    }
}

/**
 * OS へ事前設定する PiP パラメータの純粋スペック
 */
data class PipAutoEnterSpec(
    val autoEnterEnabled: Boolean,
    val aspectRatioWidth: Int,
    val aspectRatioHeight: Int,
    val sourceRect: PipRect?,
    val isPlaying: Boolean = false,
    val isControlActive: Boolean = isPlaying,
) {
    /**
     * 前回適用済みスペックと実質同一（IPC 再送信を省略可能）かを判定する。
     * `autoEnterEnabled == false` の間は `sourceRect` の差異を無視する（ただし PiP アクション用の状態差は比較する）。
     */
    fun isEquivalentTo(
        other: PipAutoEnterSpec?,
        rectTolerancePx: Int = PipRect.DEFAULT_RECT_TOLERANCE_PX,
    ): Boolean {
        if (other == null) return false
        if (autoEnterEnabled != other.autoEnterEnabled ||
            aspectRatioWidth != other.aspectRatioWidth ||
            aspectRatioHeight != other.aspectRatioHeight ||
            isPlaying != other.isPlaying ||
            isControlActive != other.isControlActive
        ) {
            return false
        }
        if (!autoEnterEnabled) return true
        return when {
            sourceRect == null && other.sourceRect == null -> true
            sourceRect != null -> sourceRect.isNearlyEqual(other.sourceRect, rectTolerancePx)
            else -> false
        }
    }
}

/**
 * API 31+ シームレス自動 PiP の状態算出・矩形選択・IPC 抑止ポリシー
 */
object PipAutoEnterPolicy {

    /** 表示モードに対応する映像サーフェス種別を返す */
    internal fun resolveExpectedSource(displayMode: PlayerDisplayMode): PipSurfaceSource? =
        when (displayMode) {
            PlayerDisplayMode.EXPANDED -> PipSurfaceSource.MAIN
            PlayerDisplayMode.MINI -> PipSurfaceSource.MINI
            PlayerDisplayMode.HIDDEN -> null
        }

    /** 現在のプレイヤー状態と映像矩形から OS へ渡す [PipAutoEnterSpec] を算出する */
    internal fun resolveSpec(
        isShortsActive: Boolean,
        isPlaying: Boolean,
        isAutoEnterPip: Boolean,
        displayMode: PlayerDisplayMode,
        isPortraitVideo: Boolean,
        mainRect: PipRect?,
        miniRect: PipRect?,
        isControlActive: Boolean = isPlaying,
    ): PipAutoEnterSpec {
        val autoEnter = PipHelper.shouldAutoEnterPip(
            isShortsActive = isShortsActive,
            isPlaying = isPlaying,
            isAutoEnterPip = isAutoEnterPip,
            displayMode = displayMode,
        )
        val (aspectW, aspectH) = PipHelper.resolvePipAspectRatio(isPortraitVideo = isPortraitVideo)
        val candidateRect = if (!autoEnter) {
            null
        } else {
            when (resolveExpectedSource(displayMode)) {
                PipSurfaceSource.MAIN -> mainRect
                PipSurfaceSource.MINI -> miniRect
                null -> null
            }
        }
        return PipAutoEnterSpec(
            autoEnterEnabled = autoEnter,
            aspectRatioWidth = aspectW,
            aspectRatioHeight = aspectH,
            sourceRect = candidateRect?.takeIf { it.isValid },
            isPlaying = isPlaying,
            isControlActive = isControlActive,
        )
    }
}
