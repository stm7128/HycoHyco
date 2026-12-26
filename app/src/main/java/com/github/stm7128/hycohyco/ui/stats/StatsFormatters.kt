package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsAnalyticsBuilder
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsChronotype
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsGenreSlice
import com.github.stm7128.hycohyco.ui.designsystem.HycoColorScheme
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** ライト/ダーク別に明度調整したジャンルドーナツ用 6 色パレット。 */
private val GenrePaletteLight = listOf(
    Color(0xFF2563EB),
    Color(0xFF0D9488),
    Color(0xFFD97706),
    Color(0xFFDC2626),
    Color(0xFF7C3AED),
    Color(0xFF64748B),
)

private val GenrePaletteDark = listOf(
    Color(0xFF60A5FA),
    Color(0xFF2DD4BF),
    Color(0xFFFBBF24),
    Color(0xFFF87171),
    Color(0xFFA78BFA),
    Color(0xFF94A3B8),
)

/** 表彰台メダルカラー（金・銀・銅）。 */
internal object StatsMedalColors {
    val Gold = Color(0xFFD4A017)
    val Silver = Color(0xFF9CA3AF)
    val Bronze = Color(0xFFB87333)
}

internal fun statsGenreColor(
    slice: PlaybackStatsGenreSlice,
    index: Int,
    isDark: Boolean,
    outlineColor: Color,
): Color {
    if (slice.isUnclassified) return outlineColor
    val palette = if (isDark) GenrePaletteDark else GenrePaletteLight
    if (slice.isOther) return palette.last()
    return palette[index.coerceIn(0, palette.size - 2)]
}

/** 強度レベル（0..4）を現在テーマの primary / surfaceContainer から補間する。 */
internal fun statsHeatColor(level: Int, colors: HycoColorScheme): Color = when (level) {
    0 -> colors.surfaceContainer
    1 -> lerp(colors.surfaceContainer, colors.primary, 0.28f)
    2 -> lerp(colors.surfaceContainer, colors.primary, 0.50f)
    3 -> lerp(colors.surfaceContainer, colors.primary, 0.74f)
    else -> colors.primary
}

internal fun formatStatsDuration(durationMs: Long): String =
    PlaybackStatsAnalyticsBuilder.formatWatchDuration(durationMs)

internal fun formatStatsPercent(ratio: Double): String =
    "${(ratio.coerceIn(0.0, 1.0) * 100.0).roundToInt()}%"

internal fun formatStatsDateShort(date: LocalDate): String =
    "${date.monthValue}月${date.dayOfMonth}日"

internal fun formatStatsDateFull(date: LocalDate): String =
    String.format(Locale.ROOT, "%04d/%02d/%02d", date.year, date.monthValue, date.dayOfMonth)

internal fun statsWeekdayLabel(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
    DayOfWeek.MONDAY -> "月"
    DayOfWeek.TUESDAY -> "火"
    DayOfWeek.WEDNESDAY -> "水"
    DayOfWeek.THURSDAY -> "木"
    DayOfWeek.FRIDAY -> "金"
    DayOfWeek.SATURDAY -> "土"
    DayOfWeek.SUNDAY -> "日"
}

internal fun statsChronotypeLabel(type: PlaybackStatsChronotype): String = when (type) {
    PlaybackStatsChronotype.MORNING -> "朝型"
    PlaybackStatsChronotype.DAYTIME -> "昼型"
    PlaybackStatsChronotype.EVENING -> "夜型"
    PlaybackStatsChronotype.LATE_NIGHT -> "深夜型"
}

internal fun statsChronotypeRangeText(type: PlaybackStatsChronotype): String =
    "${type.hours.first}〜${type.hours.last}時"

internal fun statsDeltaText(percent: Double): String {
    val rounded = percent.roundToInt()
    return when {
        rounded > 0 -> "前期比 +${rounded}%"
        rounded < 0 -> "前期比 ${rounded}%"
        else -> "前期比 ±0%"
    }
}

/** 各統計カード共通の見出し行。 */
@Composable
internal fun StatsCardHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoText(
                text = title,
                style = HycoTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = HycoTheme.colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                HycoText(
                    text = subtitle,
                    style = HycoTheme.typography.labelSmall,
                    color = HycoTheme.colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

/** 棒・マス選択時に表示するコンパクト詳細吹き出し。 */
@Composable
internal fun StatsDetailBanner(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(HycoTheme.colors.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        HycoText(
            text = text,
            style = HycoTheme.typography.labelMedium,
            color = HycoTheme.colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
