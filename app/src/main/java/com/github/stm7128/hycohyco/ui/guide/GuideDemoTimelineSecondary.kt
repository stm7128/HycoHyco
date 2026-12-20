package com.github.stm7128.hycohyco.ui.guide

/**
 * デモ 4：再生キュー「次に再生へ移動」の 1 フレーム状態。
 *
 * A(再生中) は不動のまま、C が B の前へ移動して A → C → B になる。
 */
data class QueueDemoFrame(
    val rowBSlot: Float,
    val rowCSlot: Float,
    val highlightNextButton: Float,
    val itemCLift: Float,
    val isReordered: Boolean,
    val fingerX: Float,
    val fingerY: Float,
    val fingerVisible: Boolean,
    val isPressing: Boolean,
    val statusLabel: String,
)

fun computeQueueDemoFrame(rawProgress: Float): QueueDemoFrame {
    val p = rawProgress.coerceIn(0f, 1f)
    val moveToBtn = easeInOutCubic(segmentProgress(p, 0.06f, 0.30f))
    val reorder = easeInOutCubic(segmentProgress(p, 0.44f, 0.78f))
    val isPressing = p in 0.30f..0.44f
    val lift = when {
        p < 0.42f -> 0f
        p < 0.58f -> easeInOutCubic(segmentProgress(p, 0.42f, 0.58f))
        p < 0.78f -> 1f - easeInOutCubic(segmentProgress(p, 0.64f, 0.78f))
        else -> 0f
    }
    val highlightBtn = when {
        p < 0.22f -> 0f
        p < 0.46f -> 1f
        else -> 1f - easeInOutCubic(segmentProgress(p, 0.46f, 0.60f))
    }
    val statusLabel = when {
        p < 0.30f -> "再生中 A のまま C を操作"
        p < 0.44f -> "「次に再生へ移動」をタップ"
        p < 0.80f -> "C が B の前へ移動"
        else -> "A → C → B の順に更新"
    }
    return QueueDemoFrame(
        rowBSlot = lerpFloat(1f, 2f, reorder),
        rowCSlot = lerpFloat(2f, 1f, reorder),
        highlightNextButton = highlightBtn,
        itemCLift = lift,
        isReordered = p >= 0.78f,
        fingerX = lerpFloat(0.45f, 0.80f, moveToBtn),
        fingerY = when {
            p < 0.44f -> lerpFloat(0.86f, 0.74f, moveToBtn)
            else -> lerpFloat(0.74f, 0.44f, reorder)
        },
        fingerVisible = p in 0.05f..0.90f,
        isPressing = isPressing,
        statusLabel = statusLabel,
    )
}

/**
 * デモ 5：オフライン保存の 1 フレーム状態（操作例であり実ダウンロードではない）。
 */
data class OfflineDemoFrame(
    val menuVisible: Boolean,
    val progressVisible: Boolean,
    val downloadFraction: Float,
    val isCompleted: Boolean,
    val destinationHighlight: Float,
    val fingerX: Float,
    val fingerY: Float,
    val fingerVisible: Boolean,
    val isPressing: Boolean,
    val statusLabel: String,
)

fun computeOfflineDemoFrame(rawProgress: Float): OfflineDemoFrame {
    val p = rawProgress.coerceIn(0f, 1f)
    val toGear = easeInOutCubic(segmentProgress(p, 0.04f, 0.18f))
    val toMenuItem = easeInOutCubic(segmentProgress(p, 0.24f, 0.38f))
    val downloadFraction = easeInOutCubic(segmentProgress(p, 0.46f, 0.76f))
    val isCompleted = p >= 0.76f
    val destHighlight = easeInOutCubic(segmentProgress(p, 0.78f, 0.94f))
    val menuVisible = p in 0.20f..0.46f
    val progressVisible = p >= 0.46f
    val fingerX = when {
        p < 0.22f -> lerpFloat(0.50f, 0.86f, toGear)
        else -> lerpFloat(0.86f, 0.56f, toMenuItem)
    }
    val fingerY = when {
        p < 0.22f -> lerpFloat(0.70f, 0.22f, toGear)
        else -> lerpFloat(0.22f, 0.50f, toMenuItem)
    }
    val statusLabel = when {
        p < 0.22f -> "再生画面の歯車をタップ"
        p < 0.46f -> "「オフライン保存」を選択"
        p < 0.76f -> "保存中（操作例）"
        else -> "完了 → ライブラリ ＞ ダウンロード"
    }
    return OfflineDemoFrame(
        menuVisible = menuVisible,
        progressVisible = progressVisible,
        downloadFraction = downloadFraction,
        isCompleted = isCompleted,
        destinationHighlight = destHighlight,
        fingerX = fingerX,
        fingerY = fingerY,
        fingerVisible = p in 0.04f..0.48f,
        isPressing = (p in 0.18f..0.24f) || (p in 0.38f..0.45f),
        statusLabel = statusLabel,
    )
}

/**
 * デモ 6：設定検索（IME なし・表示文字列のみ）の 1 フレーム状態。
 */
data class SettingsSearchDemoFrame(
    val showSearchSheet: Boolean,
    val queryText: String,
    val resultVisible: Boolean,
    val scrollFraction: Float,
    val targetHighlight: Float,
    val unchangedBadgeVisible: Boolean,
    val fingerX: Float,
    val fingerY: Float,
    val fingerVisible: Boolean,
    val isPressing: Boolean,
    val statusLabel: String,
)

fun computeSettingsSearchDemoFrame(rawProgress: Float): SettingsSearchDemoFrame {
    val p = rawProgress.coerceIn(0f, 1f)
    val toSearchBar = easeInOutCubic(segmentProgress(p, 0.04f, 0.18f))
    val toResult = easeInOutCubic(segmentProgress(p, 0.42f, 0.56f))
    val showSheet = p in 0.20f..0.64f
    val queryText = when {
        p < 0.26f -> ""
        p < 0.34f -> "ギ"
        else -> "ギガ"
    }
    val resultVisible = p >= 0.38f && showSheet
    val scrollFraction = easeInOutCubic(segmentProgress(p, 0.64f, 0.80f))
    val highlight = when {
        p < 0.78f -> 0f
        p < 0.90f -> easeInOutCubic(segmentProgress(p, 0.78f, 0.90f))
        else -> 1f - 0.15f * segmentProgress(p, 0.90f, 1.0f)
    }
    val fingerX = when {
        p < 0.24f -> lerpFloat(0.65f, 0.50f, toSearchBar)
        else -> lerpFloat(0.50f, 0.52f, toResult)
    }
    val fingerY = when {
        p < 0.24f -> lerpFloat(0.65f, 0.22f, toSearchBar)
        else -> lerpFloat(0.22f, 0.56f, toResult)
    }
    val statusLabel = when {
        p < 0.22f -> "「設定を検索」をタップ"
        p < 0.42f -> "「ギガ」と入力（表示例）"
        p < 0.64f -> "検索結果をタップ"
        p < 0.80f -> "該当項目までスクロール"
        else -> "強調表示（設定値は変わりません）"
    }
    return SettingsSearchDemoFrame(
        showSearchSheet = showSheet,
        queryText = queryText,
        resultVisible = resultVisible,
        scrollFraction = scrollFraction,
        targetHighlight = highlight,
        unchangedBadgeVisible = p >= 0.80f,
        fingerX = fingerX,
        fingerY = fingerY,
        fingerVisible = p in 0.04f..0.62f,
        isPressing = (p in 0.18f..0.24f) || (p in 0.56f..0.62f),
        statusLabel = statusLabel,
    )
}
