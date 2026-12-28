package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private val CHANGELOG_FEATURE_ACCENT = Color(0xFF38BDF8)
private val CHANGELOG_FIX_ACCENT = Color(0xFFF59E0B)
private val CHANGELOG_IMPROVEMENT_ACCENT = Color(0xFF10B981)

/**
 * M91 の更新通知シートと統一した縦タイムライン形式のリリース履歴ノード。
 */
@Composable
internal fun ChangelogTimelineNode(
    release: AppReleaseInfo,
    isFirst: Boolean,
    isLast: Boolean,
    isCurrent: Boolean,
    onOpenReleasePage: () -> Unit,
) {
    val notes = release.notes
    val summaryParts = buildList {
        if (release.displayDate.isNotBlank()) add(release.displayDate)
        if (notes.features.isNotEmpty()) add("${notes.features.size} 件の新機能")
        if (notes.fixes.isNotEmpty()) add("${notes.fixes.size} 件の修正")
        if (notes.improvements.isNotEmpty()) add("${notes.improvements.size} 件の改善")
    }
    val lineColor = HycoTheme.colors.outline.copy(alpha = 0.25f)
    val dotSize = if (isFirst || isCurrent) 10.dp else 7.dp
    val dotColor = when {
        isCurrent -> HycoTheme.colors.primary
        isFirst -> HycoTheme.colors.primary.copy(alpha = 0.85f)
        else -> HycoTheme.colors.onSurfaceVariant.copy(alpha = 0.65f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        Column(
            modifier = Modifier
                .width(20.dp)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!isFirst) {
                Box(modifier = Modifier.width(1.5.dp).height(6.dp).background(lineColor))
            } else {
                Spacer(modifier = Modifier.height(6.dp))
            }
            Box(modifier = Modifier.size(dotSize).clip(CircleShape).background(dotColor))
            Box(
                modifier = Modifier
                    .width(1.5.dp)
                    .weight(1f)
                    .background(if (isLast) lineColor.copy(alpha = 0.15f) else lineColor),
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 8.dp else 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HycoText(
                        text = release.displayVersion,
                        style = HycoTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = HycoTheme.colors.onSurface,
                    )
                    if (isCurrent) {
                        ChangelogBadge(
                            label = "現在",
                            containerColor = HycoTheme.colors.primary.copy(alpha = 0.16f),
                            contentColor = HycoTheme.colors.primary,
                        )
                    }
                    if (notes.important) {
                        ChangelogBadge(
                            label = "重要",
                            containerColor = HycoTheme.colors.error.copy(alpha = 0.14f),
                            contentColor = HycoTheme.colors.error,
                        )
                    }
                }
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
                            tint = if (notes.important) HycoTheme.colors.error else HycoTheme.colors.primary,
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

            ChangelogCategoryCard(
                title = "新機能",
                icon = HycoIcons.Star,
                accentColor = CHANGELOG_FEATURE_ACCENT,
                items = notes.features,
                releaseKey = release.tagName,
            )
            ChangelogCategoryCard(
                title = "修正",
                icon = HycoIcons.Tune,
                accentColor = CHANGELOG_FIX_ACCENT,
                items = notes.fixes,
                releaseKey = release.tagName,
            )
            ChangelogCategoryCard(
                title = "最適化・改善",
                icon = HycoIcons.Bolt,
                accentColor = CHANGELOG_IMPROVEMENT_ACCENT,
                items = notes.improvements,
                releaseKey = release.tagName,
            )

            if (notes.totalItemCount == 0 && notes.notice.isBlank()) {
                HycoText(
                    text = "詳細は GitHub Releases ページで確認してください。",
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.onSurfaceVariant,
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                HycoTextButton(text = "GitHub で詳細を見る", onClick = onOpenReleasePage)
            }
        }
    }
}

@Composable
private fun ChangelogBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        HycoText(
            text = label,
            style = HycoTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
        )
    }
}
