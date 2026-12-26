package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentSize

/**
 * 弾幕エンジンの仮想座標系およびタイミング定数
 */
object DanmakuConfig {
    /** 16:9 仮想キャンバスの幅（公式 Web プレイヤー `nvpc_next` 準拠） */
    const val VIRTUAL_WIDTH = 683.0f

    /** 16:9 仮想キャンバスの高さ（公式 Web プレイヤー `nvpc_next` 準拠） */
    const val VIRTUAL_HEIGHT = 384.0f

    /** 16:9 通常（`full` 非指定）固定コメントの横幅上限 */
    const val NORMAL_FIXED_WIDTH_LIMIT = 512.0f

    /** 9:16 縦型ショート仮想キャンバスの幅 */
    const val PORTRAIT_VIRTUAL_WIDTH = 360.0f

    /** 9:16 縦型ショート仮想キャンバスの高さ */
    const val PORTRAIT_VIRTUAL_HEIGHT = 640.0f

    /** 縦型ショート時の上部安全マージン (閉じるボタン/ステータスバー回避) */
    const val PORTRAIT_SAFE_TOP_MARGIN = 52.0f

    /** 縦型ショート時の下部境界比率 (下部タイトル・本編バナー領域を回避) */
    const val PORTRAIT_SAFE_BOTTOM_RATIO = 0.72f

    /** 流れるコメント (NAKA) の基準時刻前の先行出現時間 (ミリ秒) */
    const val FLOW_PRE_APPEAR_MS = 1000L

    /** 流れるコメント (NAKA) の基準時刻後の表示継続時間 (ミリ秒) */
    const val FLOW_POST_APPEAR_MS = 3000L

    /** 流れるコメント (NAKA) の画面通過時間 (ミリ秒・公式互換を目指した描画タイミング) */
    const val FLOW_DURATION_MS = FLOW_PRE_APPEAR_MS + FLOW_POST_APPEAR_MS

    /** 固定コメント (UE / SHITA) の表示時間 (ミリ秒) */
    const val FIXED_DURATION_MS = 3000L

    /** 固定コメント (UE / SHITA) の終了前再利用猶予時間 (ミリ秒・公式 Web プレイヤー準拠) */
    const val FIXED_REUSE_GRACE_MS = 200L

    /** デフォルトのレーン数 (標準サイズ行高に基づく目安値) */
    const val DEFAULT_LANE_COUNT = 13

    /** 縦型ショート時のレーン数 */
    const val PORTRAIT_LANE_COUNT = 14

    /** 公式一次式における文字サイズから描画 fontSize への比率 */
    const val CHAR_TO_FONT_SIZE_RATIO = 0.8f

    /** 16:9 最小フォントサイズ保護下限 (仮想キャンバス px) */
    const val MIN_FONT_SIZE = 10.0f

    /** 公式 `LINE_COUNT_FOR_CHARACTER_SIZE` 定数 */
    const val LINE_COUNT_FOR_CHAR_SIZE_BIG = 7.8f
    const val LINE_COUNT_FOR_CHAR_SIZE_MEDIUM = 11.3f
    const val LINE_COUNT_FOR_CHAR_SIZE_SMALL = 16.6f

    /** 公式 `LINE_COUNT_FOR_LINE_HEIGHT` 定数 */
    const val LINE_COUNT_FOR_LINE_HEIGHT_BIG = 8.4f
    const val LINE_COUNT_FOR_LINE_HEIGHT_MEDIUM = 13.1f
    const val LINE_COUNT_FOR_LINE_HEIGHT_SMALL = 21.0f

    /** 公式 `LINE_COUNT_FOR_LINE_HEIGHT_AT_RESIZE` 定数 */
    const val LINE_COUNT_FOR_RESIZED_LINE_HEIGHT_BIG = 16.0f
    const val LINE_COUNT_FOR_RESIZED_LINE_HEIGHT_MEDIUM = 25.4f
    const val LINE_COUNT_FOR_RESIZED_LINE_HEIGHT_SMALL = 38.0f

    /** 公式 臨界改行行数しきい値 */
    const val CRITICAL_LINE_COUNT_BIG = 3
    const val CRITICAL_LINE_COUNT_MEDIUM = 5
    const val CRITICAL_LINE_COUNT_SMALL = 7

    /** 16:9 基準文字サイズ (`charSize * 0.8f`) */
    const val FONT_SIZE_BIG = (VIRTUAL_HEIGHT / LINE_COUNT_FOR_CHAR_SIZE_BIG) * CHAR_TO_FONT_SIZE_RATIO
    const val FONT_SIZE_MEDIUM = (VIRTUAL_HEIGHT / LINE_COUNT_FOR_CHAR_SIZE_MEDIUM) * CHAR_TO_FONT_SIZE_RATIO
    const val FONT_SIZE_SMALL = (VIRTUAL_HEIGHT / LINE_COUNT_FOR_CHAR_SIZE_SMALL) * CHAR_TO_FONT_SIZE_RATIO

    /** 縦型ショート時の基準文字サイズ (360x640 基準) */
    const val PORTRAIT_FONT_SIZE_BIG = 28.0f
    const val PORTRAIT_FONT_SIZE_MEDIUM = 21.0f
    const val PORTRAIT_FONT_SIZE_SMALL = 15.0f

    /** 16:9 基準行高 (`(VIRTUAL_HEIGHT - charSize) / (s - 1f)`) */
    const val LINE_HEIGHT_BIG = (VIRTUAL_HEIGHT - VIRTUAL_HEIGHT / LINE_COUNT_FOR_CHAR_SIZE_BIG) / (LINE_COUNT_FOR_LINE_HEIGHT_BIG - 1f)
    const val LINE_HEIGHT_MEDIUM = (VIRTUAL_HEIGHT - VIRTUAL_HEIGHT / LINE_COUNT_FOR_CHAR_SIZE_MEDIUM) / (LINE_COUNT_FOR_LINE_HEIGHT_MEDIUM - 1f)
    const val LINE_HEIGHT_SMALL = (VIRTUAL_HEIGHT - VIRTUAL_HEIGHT / LINE_COUNT_FOR_CHAR_SIZE_SMALL) / (LINE_COUNT_FOR_LINE_HEIGHT_SMALL - 1f)

    /** 縦型ショート時の基準行高 (360x640 基準) */
    const val PORTRAIT_LINE_HEIGHT_BIG = 31.0f
    const val PORTRAIT_LINE_HEIGHT_MEDIUM = 24.0f
    const val PORTRAIT_LINE_HEIGHT_SMALL = 17.0f

    /** コメントのアウトライン (黒縁取り) の太さ比率 */
    const val STROKE_WIDTH_RATIO = 0.12f

    /** 16:9 公式 `charSize` を取得する */
    fun getCharSize(size: CommentSize): Float = VIRTUAL_HEIGHT / when (size) {
        CommentSize.BIG -> LINE_COUNT_FOR_CHAR_SIZE_BIG
        CommentSize.MEDIUM -> LINE_COUNT_FOR_CHAR_SIZE_MEDIUM
        CommentSize.SMALL -> LINE_COUNT_FOR_CHAR_SIZE_SMALL
    }

    /** 16:9 臨界改行縮小を発動する行数を取得する */
    fun getCriticalLineCount(size: CommentSize): Int = when (size) {
        CommentSize.BIG -> CRITICAL_LINE_COUNT_BIG
        CommentSize.MEDIUM -> CRITICAL_LINE_COUNT_MEDIUM
        CommentSize.SMALL -> CRITICAL_LINE_COUNT_SMALL
    }

    /** 16:9 臨界改行縮小後の行高 (`(VIRTUAL_HEIGHT - (s / c) * charSize) / (c - 1f)`) を取得する */
    fun getResizedLineHeight(size: CommentSize): Float {
        val charSize = getCharSize(size)
        val s = getLineHeightCount(size)
        val c = getResizedLineHeightCount(size)
        return (VIRTUAL_HEIGHT - (s / c) * charSize) / (c - 1f)
    }

    /** 16:9 臨界改行縮小後の描画フォントサイズを取得する */
    fun getResizedFontSize(size: CommentSize): Float {
        val baseLineHeight = getLineHeight(size, isPortraitMode = false)
        val resizedLineHeight = getResizedLineHeight(size)
        return getFontSize(size, isPortraitMode = false) * (resizedLineHeight / baseLineHeight)
    }

    private fun getLineHeightCount(size: CommentSize): Float = when (size) {
        CommentSize.BIG -> LINE_COUNT_FOR_LINE_HEIGHT_BIG
        CommentSize.MEDIUM -> LINE_COUNT_FOR_LINE_HEIGHT_MEDIUM
        CommentSize.SMALL -> LINE_COUNT_FOR_LINE_HEIGHT_SMALL
    }

    private fun getResizedLineHeightCount(size: CommentSize): Float = when (size) {
        CommentSize.BIG -> LINE_COUNT_FOR_RESIZED_LINE_HEIGHT_BIG
        CommentSize.MEDIUM -> LINE_COUNT_FOR_RESIZED_LINE_HEIGHT_MEDIUM
        CommentSize.SMALL -> LINE_COUNT_FOR_RESIZED_LINE_HEIGHT_SMALL
    }

    /**
     * コメントサイズに応じた基準フォントサイズを取得する
     */
    fun getFontSize(size: CommentSize, isPortraitMode: Boolean = false): Float = when (size) {
        CommentSize.BIG -> if (isPortraitMode) PORTRAIT_FONT_SIZE_BIG else FONT_SIZE_BIG
        CommentSize.MEDIUM -> if (isPortraitMode) PORTRAIT_FONT_SIZE_MEDIUM else FONT_SIZE_MEDIUM
        CommentSize.SMALL -> if (isPortraitMode) PORTRAIT_FONT_SIZE_SMALL else FONT_SIZE_SMALL
    }

    /**
     * コメントサイズに応じた基準行高を取得する
     */
    fun getLineHeight(size: CommentSize, isPortraitMode: Boolean = false): Float = when (size) {
        CommentSize.BIG -> if (isPortraitMode) PORTRAIT_LINE_HEIGHT_BIG else LINE_HEIGHT_BIG
        CommentSize.MEDIUM -> if (isPortraitMode) PORTRAIT_LINE_HEIGHT_MEDIUM else LINE_HEIGHT_MEDIUM
        CommentSize.SMALL -> if (isPortraitMode) PORTRAIT_LINE_HEIGHT_SMALL else LINE_HEIGHT_SMALL
    }
}

/**
 * 弾幕の表示・描画設定 (ドメインモデルへのエイリアス)
 */
typealias DanmakuDisplaySettings = com.github.stm7128.hycohyco.domain.model.DanmakuDisplaySettings
