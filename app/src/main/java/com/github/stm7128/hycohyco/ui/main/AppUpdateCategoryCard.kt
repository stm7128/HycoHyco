package com.github.stm7128.hycohyco.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private const val DEFAULT_VISIBLE_ITEMS = 5
private val FEATURE_ACCENT_COLOR = Color(0xFF38BDF8)
private val FIX_ACCENT_COLOR = Color(0xFFF59E0B)
private val IMPROVEMENT_ACCENT_COLOR = Color(0xFF10B981)

/**
 * タイムライン縦線＋日付/件数サマリー＋重要お知らせ＋カテゴリ別カード群を複数未適用バージョン分連結描画する本文領域
 */
@Composable
internal fun UpdateTimelineBody(releases: List<AppReleaseInfo>) {
    Column(modifier = Modifier.fillMaxWidth()) {
        releases.forEachIndexed { index, release ->
            UpdateTimelineReleaseNode(
                release = release,
                isLatest = index == 0,
                isLast = index == releases.lastIndex,
            )
        }
    }
}

@Composable
private fun UpdateTimelineReleaseNode(
    release: AppReleaseInfo,
    isLatest: Boolean,
    isLast: Boolean,
) {
    val notes = release.notes
    val summaryParts = buildList {
        if (release.displayDate.isNotBlank()) add(release.displayDate)
        if (notes.features.isNotEmpty()) add("${notes.features.size} 件の新機能")
        if (notes.fixes.isNotEmpty()) add("${notes.fixes.size} 件の修正")
        if (notes.improvements.isNotEmpty()) add("${notes.improvements.size} 件の改善")
    }
    val lineColor = HycoTheme.colors.outline.copy(alpha = 0.25f)
    val dotSize = if (isLatest) 10.dp else 7.dp
    val dotColor = if (isLatest) HycoTheme.colors.primary else HycoTheme.colors.onSurfaceVariant.copy(alpha = 0.65f)

    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(modifier = Modifier.width(20.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!isLatest) Box(modifier = Modifier.width(1.5.dp).height(6.dp).background(lineColor))
            else Spacer(modifier = Modifier.height(6.dp))
            Box(modifier = Modifier.size(dotSize).clip(CircleShape).background(dotColor))
            if (!isLast) Box(modifier = Modifier.width(1.5.dp).weight(1f).background(lineColor))
            else Box(modifier = Modifier.width(1.5.dp).weight(1f).background(lineColor.copy(alpha = 0.15f)))
        }
        Spacer(modifier = Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f).padding(bottom = if (isLast) 0.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                HycoText(
                    text = release.displayVersion,
                    style = HycoTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = HycoTheme.colors.onSurface,
                )
                if (summaryParts.isNotEmpty()) {
                    HycoText(
                        text = summaryParts.joinToString(" • "),
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                }
            }

            if (notes.notice.isNotBlank()) {
                HycoCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
                    contentPadding = PaddingValues(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        HycoIcon(
                            imageVector = HycoIcons.Info,
                            contentDescription = null,
                            tint = HycoTheme.colors.primary,
                            modifier = Modifier.padding(top = 2.dp).size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        HycoText(
                            text = notes.notice,
                            style = HycoTheme.typography.bodySmall,
                            color = HycoTheme.colors.onSurface,
                        )
                    }
                }
            }

            AppUpdateCategoryCard(
                title = "新機能",
                icon = HycoIcons.Star,
                accentColor = FEATURE_ACCENT_COLOR,
                items = notes.features,
                releaseKey = release.tagName,
            )
            AppUpdateCategoryCard(
                title = "修正",
                icon = HycoIcons.Tune,
                accentColor = FIX_ACCENT_COLOR,
                items = notes.fixes,
                releaseKey = release.tagName,
            )
            AppUpdateCategoryCard(
                title = "最適化・改善",
                icon = HycoIcons.Bolt,
                accentColor = IMPROVEMENT_ACCENT_COLOR,
                items = notes.improvements,
                releaseKey = release.tagName,
            )

            if (notes.totalItemCount == 0 && notes.notice.isBlank()) {
                AppUpdateCategoryCard(
                    title = "更新内容",
                    icon = HycoIcons.Info,
                    accentColor = HycoTheme.colors.primary,
                    items = listOf("最新の安定版リリースが GitHub Releases で公開されています。"),
                    releaseKey = release.tagName,
                )
            }
        }
    }
}

/**
 * Morphe スタイルのカテゴリ別リリースノートカード（新機能 / 修正 / 最適化・改善）。
 * 項目数が [DEFAULT_VISIBLE_ITEMS] を超える場合は折りたたみ表示と「すべて表示」トグルを提供する。
 */
@Composable
internal fun AppUpdateCategoryCard(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    items: List<String>,
    releaseKey: String,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    var isExpanded by remember(releaseKey, title) { mutableStateOf(false) }
    val visibleItems = if (isExpanded || items.size <= DEFAULT_VISIBLE_ITEMS) {
        items
    } else {
        items.take(DEFAULT_VISIBLE_ITEMS)
    }

    HycoCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    HycoIcon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                HycoText(
                    text = title,
                    style = HycoTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = HycoTheme.colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(HycoTheme.colors.surfaceContainer)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    HycoText(
                        text = items.size.toString(),
                        style = HycoTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            visibleItems.forEachIndexed { index, item ->
                if (index > 0) {
                    HycoHorizontalDivider(
                        thickness = 0.5.dp,
                        color = HycoTheme.colors.outline.copy(alpha = 0.18f),
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentColor),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    HycoText(
                        text = item,
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (items.size > DEFAULT_VISIBLE_ITEMS) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { isExpanded = !isExpanded }
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    HycoText(
                        text = if (isExpanded) "折りたたむ" else "すべて表示 (${items.size})",
                        style = HycoTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = HycoTheme.colors.primary,
                    )
                    HycoIcon(
                        imageVector = if (isExpanded) {
                            HycoIcons.KeyboardArrowUp
                        } else {
                            HycoIcons.KeyboardArrowDown
                        },
                        contentDescription = null,
                        tint = HycoTheme.colors.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}
