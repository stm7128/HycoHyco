package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.LayoutCoordinates
import kotlin.math.abs

/**
 * 操作デモの自動再生を開始する最小可視率（実効高さに対する割合）。
 *
 * 見出し・説明文・デモ上部の一部だけが見えている状態での誤再生を防ぐため 60% 以上を要求する。
 */
const val GUIDE_DEMO_START_VISIBLE_FRACTION = 0.60f

/**
 * 再生中の操作デモを画面外とみなして停止する可視率。
 *
 * 開始閾値（60%）との間に 35 ポイントのヒステリシス帯を設け、
 * 境界付近の微小スクロールによる再生・停止の振動を防止する。
 */
const val GUIDE_DEMO_STOP_VISIBLE_FRACTION = 0.25f

/**
 * ビューポート座標系におけるデモ描画領域の上下端（px）。
 */
internal data class DemoViewportBounds(
    val topPx: Float,
    val bottomPx: Float,
    val viewportHeightPx: Float,
)

/**
 * デモ描画領域とスクロール可能ビューポートの交差から可視率（0..1）を算出する純粋関数。
 *
 * ビューポートより高さが大きいデモ（横画面・大文字サイズ等）でも永久に未再生とならないよう、
 * 分母にはデモ高さとビューポート高さの小さい方（実効高さ）を用いる。
 * レイアウト未確定（高さ 0 以下・非有限値）は常に `0f` を返す。
 */
fun computeDemoVisibleFraction(
    demoTopPx: Float,
    demoBottomPx: Float,
    viewportTopPx: Float,
    viewportBottomPx: Float,
): Float {
    if (!demoTopPx.isFinite() || !demoBottomPx.isFinite() ||
        !viewportTopPx.isFinite() || !viewportBottomPx.isFinite()
    ) {
        return 0f
    }
    val demoHeight = demoBottomPx - demoTopPx
    val viewportHeight = viewportBottomPx - viewportTopPx
    if (demoHeight <= 0f || viewportHeight <= 0f) return 0f

    val overlapTop = maxOf(demoTopPx, viewportTopPx)
    val overlapBottom = minOf(demoBottomPx, viewportBottomPx)
    val overlapHeight = (overlapBottom - overlapTop).coerceAtLeast(0f)
    val effectiveHeight = minOf(demoHeight, viewportHeight)
    return (overlapHeight / effectiveHeight).coerceIn(0f, 1f)
}

/**
 * 展開直後にデモ本体が開始閾値未満の場合に、最小限だけスクロールさせる移動量（px）を返す。
 *
 * - 正の値: 下方向へスクロール（コンテンツを上げる）
 * - 負の値: 上方向へスクロール（コンテンツを下げる）
 * - `0f`: すでに十分可視のためスクロール不要
 */
fun computeMinimalDemoScrollDelta(
    demoTopPx: Float,
    demoBottomPx: Float,
    viewportTopPx: Float,
    viewportBottomPx: Float,
    startFraction: Float = GUIDE_DEMO_START_VISIBLE_FRACTION,
): Float {
    if (!demoTopPx.isFinite() || !demoBottomPx.isFinite() ||
        !viewportTopPx.isFinite() || !viewportBottomPx.isFinite()
    ) {
        return 0f
    }
    val demoHeight = demoBottomPx - demoTopPx
    val viewportHeight = viewportBottomPx - viewportTopPx
    if (demoHeight <= 0f || viewportHeight <= 0f) return 0f

    val visibleFraction = computeDemoVisibleFraction(
        demoTopPx = demoTopPx,
        demoBottomPx = demoBottomPx,
        viewportTopPx = viewportTopPx,
        viewportBottomPx = viewportBottomPx,
    )
    if (visibleFraction >= startFraction) return 0f

    return if (demoHeight <= viewportHeight) {
        when {
            demoBottomPx > viewportBottomPx -> demoBottomPx - viewportBottomPx
            demoTopPx < viewportTopPx -> demoTopPx - viewportTopPx
            else -> 0f
        }
    } else {
        // ビューポートより大きいデモは上端をビューポート上端に揃え、最大面積を表示する
        val delta = demoTopPx - viewportTopPx
        if (abs(delta) < 1f) 0f else delta
    }
}

/**
 * スクロール可能な `LazyColumn` と各 `GuideDemoHost` 内のアニメーション描画領域の
 * `LayoutCoordinates` を同一シート座標系で保持する非スナップショットレジストリ。
 *
 * 項目切替時の古い座標流用を `sessionId` で防ぎ、破棄・未アタッチ座標を参照しない。
 */
internal class GuideDemoBoundsRegistry {
    private data class Entry(
        val sessionId: Long,
        val coords: LayoutCoordinates,
    )

    private var viewportCoords: LayoutCoordinates? = null
    private val demoEntries = mutableMapOf<GuideItemId, Entry>()

    /**
     * `snapshotFlow` がレイアウト更新を検知するためのリビジョンカウンタ。
     * コンポジション本体からは参照せず、スクロール毎フレームの再コンポーズを避ける。
     */
    var layoutRevision by mutableIntStateOf(0)
        private set

    fun updateViewport(coords: LayoutCoordinates?) {
        viewportCoords = coords?.takeIf { it.isAttached }
        layoutRevision++
    }

    fun updateDemo(itemId: GuideItemId, sessionId: Long, coords: LayoutCoordinates) {
        if (!coords.isAttached) {
            clearDemo(itemId, sessionId)
            return
        }
        demoEntries[itemId] = Entry(sessionId = sessionId, coords = coords)
        layoutRevision++
    }

    fun clearDemo(itemId: GuideItemId, sessionId: Long) {
        val current = demoEntries[itemId]
        if (current != null && current.sessionId == sessionId) {
            demoEntries.remove(itemId)
            layoutRevision++
        }
    }

    fun clearAll() {
        demoEntries.clear()
        layoutRevision++
    }

    /**
     * 指定項目・セッションのデモ描画領域のビューポート基準境界を返す。
     * 未アタッチ・サイズ 0・別セッションの場合は `null`。
     */
    fun measureDemoBoundsInViewport(
        itemId: GuideItemId,
        expectedSessionId: Long,
    ): DemoViewportBounds? {
        val viewport = viewportCoords?.takeIf { it.isAttached } ?: return null
        val entry = demoEntries[itemId] ?: return null
        if (entry.sessionId != expectedSessionId) return null
        val demo = entry.coords.takeIf { it.isAttached } ?: return null

        val viewportWidth = viewport.size.width.toFloat()
        val viewportHeight = viewport.size.height.toFloat()
        if (viewportWidth <= 0f || viewportHeight <= 0f) return null

        val rect = runCatching {
            viewport.localBoundingBoxOf(demo, clipBounds = false)
        }.getOrNull() ?: return null

        if (rect.width <= 0f || rect.height <= 0f) return null
        // 水平方向に全く重なっていない場合も非表示扱いとする
        if (rect.right <= 0f || rect.left >= viewportWidth) {
            return DemoViewportBounds(
                topPx = rect.top,
                bottomPx = rect.top,
                viewportHeightPx = viewportHeight,
            )
        }
        return DemoViewportBounds(
            topPx = rect.top,
            bottomPx = rect.bottom,
            viewportHeightPx = viewportHeight,
        )
    }

    /**
     * 指定項目・セッションの可視率（0..1）を返す。未測定・構成離脱時は `0f`。
     */
    fun measureVisibleFraction(
        itemId: GuideItemId,
        expectedSessionId: Long,
    ): Float {
        val bounds = measureDemoBoundsInViewport(itemId, expectedSessionId) ?: return 0f
        return computeDemoVisibleFraction(
            demoTopPx = bounds.topPx,
            demoBottomPx = bounds.bottomPx,
            viewportTopPx = 0f,
            viewportBottomPx = bounds.viewportHeightPx,
        )
    }
}
