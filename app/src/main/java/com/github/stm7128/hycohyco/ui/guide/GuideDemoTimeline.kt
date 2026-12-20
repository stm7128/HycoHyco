package com.github.stm7128.hycohyco.ui.guide

/**
 * 操作デモごとの再生時間（ms）と静止図表示時の代表進捗（0..1）。
 */
object GuideDemoConfig {
    fun durationMs(id: GuideItemId): Int = when (id) {
        GuideItemId.HOME_TABS -> 4200
        GuideItemId.LONG_PRESS -> 3800
        GuideItemId.FULLSCREEN_GESTURE -> 4200
        GuideItemId.PLAYBACK_QUEUE -> 4000
        GuideItemId.OFFLINE_DOWNLOAD -> 4400
        GuideItemId.SETTINGS_SEARCH -> 4400
    }

    fun restingProgress(id: GuideItemId): Float = when (id) {
        GuideItemId.HOME_TABS -> 0.90f
        GuideItemId.LONG_PRESS -> 0.55f
        GuideItemId.FULLSCREEN_GESTURE -> 0.52f
        GuideItemId.PLAYBACK_QUEUE -> 0.85f
        GuideItemId.OFFLINE_DOWNLOAD -> 0.92f
        GuideItemId.SETTINGS_SEARCH -> 0.92f
    }
}

internal fun segmentProgress(progress: Float, start: Float, end: Float): Float {
    if (end <= start) return if (progress >= end) 1f else 0f
    return ((progress - start) / (end - start)).coerceIn(0f, 1f)
}

internal fun easeInOutCubic(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return if (x < 0.5f) {
        4f * x * x * x
    } else {
        1f - ((-2f * x + 2f) * (-2f * x + 2f) * (-2f * x + 2f)) / 2f
    }
}

internal fun lerpFloat(start: Float, end: Float, fraction: Float): Float =
    start + (end - start) * fraction.coerceIn(0f, 1f)

/**
 * デモ 1：ホームタブ編集の 1 フレーム状態。
 *
 * 行 ID: 0=おすすめ, 1=ランキング, 2=フォロー新着, 3=ショート
 */
data class HomeTabDemoFrame(
    val rowOffsets: List<Float>,
    val rankingLift: Float,
    val fingerX: Float,
    val fingerY: Float,
    val fingerVisible: Boolean,
    val isPressing: Boolean,
    val saveHighlight: Float,
    val isSaved: Boolean,
    val statusLabel: String,
)

fun computeHomeTabDemoFrame(rawProgress: Float): HomeTabDemoFrame {
    val p = rawProgress.coerceIn(0f, 1f)
    val moveToHandle = easeInOutCubic(segmentProgress(p, 0.05f, 0.22f))
    val grab = segmentProgress(p, 0.22f, 0.32f)
    val dragUp = easeInOutCubic(segmentProgress(p, 0.32f, 0.65f))
    val release = segmentProgress(p, 0.65f, 0.75f)
    val moveToSave = easeInOutCubic(segmentProgress(p, 0.72f, 0.84f))

    // 初期順: おすすめ(0), ランキング(1), フォロー(2), ショート(3)
    // 移動後: ランキング(0), おすすめ(1), フォロー(2), ショート(3)
    val recommendSlot = lerpFloat(0f, 1f, dragUp)
    val rankingSlot = lerpFloat(1f, 0f, dragUp)
    val lift = when {
        p < 0.22f -> 0f
        p < 0.32f -> easeInOutCubic(grab)
        p < 0.65f -> 1f
        p < 0.75f -> 1f - easeInOutCubic(release)
        else -> 0f
    }

    val fingerX = when {
        p < 0.72f -> lerpFloat(0.55f, 0.14f, moveToHandle)
        else -> lerpFloat(0.14f, 0.80f, moveToSave)
    }
    val fingerY = when {
        p < 0.32f -> lerpFloat(0.75f, 0.36f, moveToHandle)
        p < 0.65f -> lerpFloat(0.36f, 0.14f, dragUp)
        p < 0.72f -> 0.14f
        else -> lerpFloat(0.14f, 0.88f, moveToSave)
    }
    val fingerVisible = p in 0.04f..0.96f
    val isPressing = (p in 0.24f..0.66f) || (p in 0.85f..0.92f)
    val isSaved = p >= 0.88f
    val saveHighlight = when {
        p < 0.78f -> 0f
        p < 0.90f -> easeInOutCubic(segmentProgress(p, 0.78f, 0.90f))
        else -> 1f - 0.25f * segmentProgress(p, 0.90f, 1.0f)
    }

    val statusLabel = when {
        p < 0.24f -> "ハンドルへ移動"
        p < 0.34f -> "ランキングを掴む"
        p < 0.66f -> "先頭へ移動"
        p < 0.84f -> "位置を確定"
        else -> "保存で反映"
    }

    return HomeTabDemoFrame(
        rowOffsets = listOf(recommendSlot, rankingSlot, 2f, 3f),
        rankingLift = lift,
        fingerX = fingerX,
        fingerY = fingerY,
        fingerVisible = fingerVisible,
        isPressing = isPressing,
        saveHighlight = saveHighlight,
        isSaved = isSaved,
        statusLabel = statusLabel,
    )
}

/**
 * デモ 2：動画長押し 2 倍速の 1 フレーム状態。
 *
 * 元の速度は 1.25× であり、離すと必ずしも 1× ではなく 1.25× へ復帰することを示す。
 */
data class LongPressDemoFrame(
    val fingerX: Float,
    val fingerY: Float,
    val fingerVisible: Boolean,
    val isHolding: Boolean,
    val rippleFraction: Float,
    val isSpeed2x: Boolean,
    val displayedSpeed: String,
    val statusLabel: String,
)

fun computeLongPressDemoFrame(rawProgress: Float): LongPressDemoFrame {
    val p = rawProgress.coerceIn(0f, 1f)
    val moveToCenter = easeInOutCubic(segmentProgress(p, 0.05f, 0.24f))
    val isHolding = p in 0.26f..0.72f
    val isSpeed2x = p in 0.34f..0.72f
    val ripple = when {
        p < 0.26f -> 0f
        p < 0.72f -> segmentProgress(p, 0.26f, 0.50f)
        else -> 0f
    }
    val statusLabel = when {
        p < 0.26f -> "元の速度：1.25×"
        p < 0.34f -> "動画を長押し..."
        p < 0.72f -> "長押し中：一時的に 2×"
        else -> "離して 1.25× に復帰"
    }
    return LongPressDemoFrame(
        fingerX = lerpFloat(0.76f, 0.52f, moveToCenter),
        fingerY = lerpFloat(0.84f, 0.52f, moveToCenter),
        fingerVisible = p in 0.04f..0.94f,
        isHolding = isHolding,
        rippleFraction = ripple,
        isSpeed2x = isSpeed2x,
        displayedSpeed = if (isSpeed2x) "2×" else "1.25×",
        statusLabel = statusLabel,
    )
}

/**
 * デモ 3：中央上下スワイプによる全画面切替の 1 フレーム状態。
 */
data class FullscreenDemoFrame(
    val expansionFraction: Float,
    val fingerX: Float,
    val fingerY: Float,
    val fingerVisible: Boolean,
    val swipeDirection: Int, // -1: 上（全画面へ）, +1: 下（通常へ）, 0: なし
    val isPressing: Boolean,
    val statusLabel: String,
)

fun computeFullscreenDemoFrame(rawProgress: Float): FullscreenDemoFrame {
    val p = rawProgress.coerceIn(0f, 1f)
    val swipeUp = easeInOutCubic(segmentProgress(p, 0.16f, 0.42f))
    val swipeDown = easeInOutCubic(segmentProgress(p, 0.62f, 0.88f))
    val expansion = when {
        p < 0.16f -> 0f
        p < 0.42f -> swipeUp
        p < 0.62f -> 1f
        p < 0.88f -> 1f - swipeDown
        else -> 0f
    }
    val swipeDirection = when {
        p in 0.14f..0.44f -> -1
        p in 0.60f..0.90f -> +1
        else -> 0
    }
    val fingerY = when {
        p < 0.16f -> lerpFloat(0.58f, 0.48f, easeInOutCubic(segmentProgress(p, 0.04f, 0.16f)))
        p < 0.42f -> lerpFloat(0.48f, 0.22f, swipeUp)
        p < 0.62f -> lerpFloat(0.22f, 0.34f, easeInOutCubic(segmentProgress(p, 0.42f, 0.62f)))
        p < 0.88f -> lerpFloat(0.34f, 0.64f, swipeDown)
        else -> 0.64f
    }
    val statusLabel = when {
        p < 0.16f -> "通常表示（中央 30%〜70%）"
        p < 0.44f -> "上へスワイプ → 全画面へ"
        p < 0.60f -> "全画面表示中"
        p < 0.90f -> "下へスワイプ → 通常表示へ"
        else -> "通常表示へ復帰"
    }
    return FullscreenDemoFrame(
        expansionFraction = expansion,
        fingerX = 0.50f,
        fingerY = fingerY,
        fingerVisible = p in 0.04f..0.94f,
        swipeDirection = swipeDirection,
        isPressing = swipeDirection != 0,
        statusLabel = statusLabel,
    )
}
