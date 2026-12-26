package com.github.stm7128.hycohyco.ui.common

/**
 * 弾幕設定画面・プレイヤー設定パネルで共有する選択肢定数
 */
object DanmakuSettingsOptions {
    val FONT_SCALES: List<Pair<Float, String>> = listOf(
        0.75f to "小 (75%)",
        1.0f to "標準",
        1.25f to "大 (125%)",
    )
    val FONT_SCALE_VALUES: List<Float> = FONT_SCALES.map { it.first }
    val FONT_SCALE_LABELS: List<String> = FONT_SCALES.map { it.second }

    val SPEED_SCALES: List<Pair<Float, String>> = listOf(
        0.8f to "0.8x",
        1.0f to "1.0x (標準)",
        1.25f to "1.25x",
    )
    val SPEED_SCALE_VALUES: List<Float> = SPEED_SCALES.map { it.first }
    val SPEED_SCALE_LABELS: List<String> = SPEED_SCALES.map { it.second }

    val MAX_VISIBLE_OPTIONS: List<Pair<Int, String>> = listOf(
        0 to "無制限",
        40 to "40",
        80 to "80",
        120 to "120",
    )
    val MAX_VISIBLE_LABELS: List<String> = MAX_VISIBLE_OPTIONS.map { it.second }
}
