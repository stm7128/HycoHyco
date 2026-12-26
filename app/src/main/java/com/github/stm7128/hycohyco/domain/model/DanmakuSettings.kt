package com.github.stm7128.hycohyco.domain.model

/**
 * 弾幕の表示領域モード
 */
enum class DanmakuAreaMode(val label: String) {
    /** 画面全体に表示 (100%) */
    ALL("全画面"),

    /** 画面上半分のみに表示 (50%) */
    TOP_HALF("上半分"),

    /** 下部字幕部分を空けて上80%に表示 */
    AVOID_SUBTITLE("下部字幕空け");

    companion object {
        fun fromName(name: String?): DanmakuAreaMode = entries.find { it.name == name } ?: ALL
    }
}

/** 弾幕の同時表示コメント上限の最小値 (0 = 無制限) */
const val MIN_DANMAKU_MAX_VISIBLE_COMMENTS = 0

/** 弾幕の同時表示コメント上限の最大値 */
const val MAX_DANMAKU_MAX_VISIBLE_COMMENTS = 500

/** 同時表示コメント上限を許容範囲 (0..500) へ正規化する */
fun normalizeMaxVisibleComments(value: Int): Int =
    value.coerceIn(MIN_DANMAKU_MAX_VISIBLE_COMMENTS, MAX_DANMAKU_MAX_VISIBLE_COMMENTS)

/**
 * 弾幕の表示・描画設定ドメインモデル
 *
 * @property isEnabled コメント表示が有効かどうか
 * @property alpha コメントの全体不透明度 (0.0f 〜 1.0f)
 * @property scale フォント倍率 (0.5f 〜 2.0f)
 * @property speedScale 流れる速度倍率 (0.5f 〜 2.0f)
 * @property areaMode 弾幕の表示領域モード
 * @property maxVisibleComments 通常コメントの同時表示上限 (0 = 無制限、許容範囲 0..500)
 * @property showFixedComments 固定コメント (UE / SHITA) を表示するかどうか
 */
data class DanmakuDisplaySettings(
    val isEnabled: Boolean = true,
    val alpha: Float = 0.90f,
    val scale: Float = 1.0f,
    val speedScale: Float = 1.0f,
    val areaMode: DanmakuAreaMode = DanmakuAreaMode.ALL,
    val maxVisibleComments: Int = 0,
    val showFixedComments: Boolean = true
)
