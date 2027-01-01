package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.normalizeMaxVisibleComments

/**
 * `DanmakuCanvas` の描画ループ内で再利用するゼロアロケーション用スクラッチバッファ。
 * 1 フレーム内の表示対象インデックス列を保持し、定常時はヒープ確保を発生させない。
 */
internal class DanmakuFrameScratch(initialCapacity: Int = 64) {
    var indices: IntArray = IntArray(initialCapacity)
        private set
    var size: Int = 0
        internal set

    fun clear() {
        size = 0
    }

    fun add(index: Int) {
        if (size >= indices.size) {
            indices = indices.copyOf(indices.size * 2)
        }
        indices[size++] = index
    }
}

/**
 * 同時表示上限のカウント対象外となる優先コメント（投稿者コメント・自コメント）かを判定する。
 */
internal fun isPriorityDanmakuComment(item: DanmakuRenderItem): Boolean =
    item.comment.isMyComment || item.comment.fork == CommentFork.OWNER

/**
 * 固定コメント表示設定と同時表示上限に基づき、このフレームで描画すべきかを判定する。
 * 優先コメントは上限に達していても描画し、上限カウンタには含めない。
 */
internal fun shouldDrawDanmakuItem(
    item: DanmakuRenderItem,
    settings: DanmakuDisplaySettings,
    drawnNormalCount: Int,
): Boolean {
    if (!settings.showFixedComments && item.comment.position != CommentPosition.NAKA) {
        return false
    }
    val limit = normalizeMaxVisibleComments(settings.maxVisibleComments)
    if (limit > 0 && !isPriorityDanmakuComment(item) && drawnNormalCount >= limit) {
        return false
    }
    return true
}

/**
 * 公式 `nvpc_next` 準拠のフレーム表示対象選定・FIFO 押し出し・描画 Z 順整列を
 * `scratch` バッファ上でインプレース（定常時ゼロアロケーション）に実行する。
 *
 * 1. `startIndex` から `item.startMs <= currentPositionMs` の範囲で `[startMs, endMs)` 内の有効項目を抽出する。
 * 2. `maxVisibleComments > 0` かつ通常コメント数が上限超過時は、公式 `l_.getReserved()` 準拠で
 *    古い通常コメントから押し出して新しい上位 `limit` 件を残す（優先コメントは常に保持）。
 * 3. 残った項目を公式 Z 順（`OWNER` 背面 → `MAIN`/`EASY` 前面、同一レイヤー内は `vposMs` 昇順 → `no` 昇順）で
 *    インプレース挿入ソートする。
 */
internal fun selectVisibleFrameIndices(
    renderItems: List<DanmakuRenderItem>,
    startIndex: Int,
    currentPositionMs: Long,
    settings: DanmakuDisplaySettings,
    scratch: DanmakuFrameScratch,
) {
    scratch.clear()
    var normalCount = 0
    for (i in startIndex until renderItems.size) {
        val item = renderItems[i]
        if (item.startMs > currentPositionMs) break
        if (currentPositionMs >= item.endMs) continue
        if (!settings.showFixedComments && item.comment.position != CommentPosition.NAKA) continue
        scratch.add(i)
        if (!isPriorityDanmakuComment(item)) {
            normalCount++
        }
    }

    val limit = normalizeMaxVisibleComments(settings.maxVisibleComments)
    if (limit > 0 && normalCount > limit) {
        var toDrop = normalCount - limit
        var writeIdx = 0
        val buf = scratch.indices
        for (readIdx in 0 until scratch.size) {
            val itemIdx = buf[readIdx]
            if (toDrop > 0 && !isPriorityDanmakuComment(renderItems[itemIdx])) {
                toDrop--
                continue
            }
            buf[writeIdx++] = itemIdx
        }
        scratch.size = writeIdx
    }

    sortByOfficialZOrderInPlace(renderItems, scratch.indices, scratch.size)
}

private fun sortByOfficialZOrderInPlace(
    renderItems: List<DanmakuRenderItem>,
    indices: IntArray,
    size: Int,
) {
    for (i in 1 until size) {
        val keyIdx = indices[i]
        val keyItem = renderItems[keyIdx]
        var j = i - 1
        while (j >= 0 && compareOfficialZOrder(renderItems[indices[j]], keyItem) > 0) {
            indices[j + 1] = indices[j]
            j--
        }
        indices[j + 1] = keyIdx
    }
}

private fun compareOfficialZOrder(a: DanmakuRenderItem, b: DanmakuRenderItem): Int {
    val layerA = if (a.comment.fork == CommentFork.OWNER) 0 else 1
    val layerB = if (b.comment.fork == CommentFork.OWNER) 0 else 1
    if (layerA != layerB) return layerA.compareTo(layerB)
    val vposCmp = a.comment.vposMs.compareTo(b.comment.vposMs)
    if (vposCmp != 0) return vposCmp
    return a.comment.no.compareTo(b.comment.no)
}
