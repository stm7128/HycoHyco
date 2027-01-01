package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentFont
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.CommentNgFilter

/**
 * 非同期弾幕レイアウト再計算の対象スナップショット
 */
data class DanmakuRecomputeTarget(
    val videoId: String?,
    val ngConfig: CommentNgConfig,
    val settings: DanmakuDisplaySettings,
)

/**
 * NG フィルタリングと弾幕レイアウト計算を全再生経路で統一するパイプライン
 */
object DanmakuRenderPipeline {

    /**
     * 動画 ID が縦型ショート形式（ss...）かどうかを判定する
     */
    fun isPortraitVideo(videoId: String?): Boolean =
        videoId?.startsWith("ss", ignoreCase = true) == true

    /**
     * NG フィルタ済みコメントリストから弾幕描画アイテムを生成する
     */
    fun buildFromFiltered(
        filteredComments: List<CommentItem>,
        settings: DanmakuDisplaySettings = DanmakuDisplaySettings(),
        isPortraitMode: Boolean = false,
        measureLineWidth: (String, Float, CommentFont) -> Float = DanmakuTextMeasurer.createPaintLineWidthMeasurer(),
        contentLengthMs: Long? = null,
    ): List<DanmakuRenderItem> =
        DanmakuLayoutEngine.buildRenderItems(
            comments = filteredComments,
            isPortraitMode = isPortraitMode,
            settings = settings,
            measureLineWidth = measureLineWidth,
            contentLengthMs = contentLengthMs,
        )

    /**
     * 生コメントへ NG フィルタと表示設定を適用し、描画アイテムのみを返す
     */
    fun filterAndBuild(
        rawComments: List<CommentItem>,
        ngConfig: CommentNgConfig,
        settings: DanmakuDisplaySettings = DanmakuDisplaySettings(),
        isPortraitMode: Boolean = false,
        measureLineWidth: (String, Float, CommentFont) -> Float = DanmakuTextMeasurer.createPaintLineWidthMeasurer(),
        contentLengthMs: Long? = null,
    ): List<DanmakuRenderItem> {
        val filtered = CommentNgFilter.filter(rawComments, ngConfig)
        return buildFromFiltered(
            filteredComments = filtered,
            settings = settings,
            isPortraitMode = isPortraitMode,
            measureLineWidth = measureLineWidth,
            contentLengthMs = contentLengthMs,
        )
    }

    /**
     * 生コメントへ NG フィルタと表示設定を適用し、抽出コメント配列と描画アイテムの両方を返す
     */
    fun filterAndBuildWithComments(
        rawComments: List<CommentItem>,
        ngConfig: CommentNgConfig,
        settings: DanmakuDisplaySettings = DanmakuDisplaySettings(),
        isPortraitMode: Boolean = false,
        measureLineWidth: (String, Float, CommentFont) -> Float = DanmakuTextMeasurer.createPaintLineWidthMeasurer(),
        contentLengthMs: Long? = null,
    ): Pair<List<CommentItem>, List<DanmakuRenderItem>> {
        val filtered = CommentNgFilter.filter(rawComments, ngConfig)
        val renderItems = buildFromFiltered(
            filteredComments = filtered,
            settings = settings,
            isPortraitMode = isPortraitMode,
            measureLineWidth = measureLineWidth,
            contentLengthMs = contentLengthMs,
        )
        return filtered to renderItems
    }

    /**
     * 非同期再計算の完了結果が現在の世代・動画・NG設定・レイアウト倍率仕様と一致するかを検証する
     */
    fun matchesRecomputeTarget(
        expectedGeneration: Long,
        currentGeneration: Long,
        expectedTarget: DanmakuRecomputeTarget,
        currentVideoId: String?,
        currentNgConfig: CommentNgConfig,
        currentSettings: DanmakuDisplaySettings,
    ): Boolean {
        if (expectedGeneration != currentGeneration) return false
        if (expectedTarget.videoId != currentVideoId) return false
        if (expectedTarget.ngConfig != currentNgConfig) return false
        return DanmakuScaleMetrics.fromSettings(expectedTarget.settings) ==
            DanmakuScaleMetrics.fromSettings(currentSettings)
    }
}
