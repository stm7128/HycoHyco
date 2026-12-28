package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private const val DEFAULT_VISIBLE_CHANGELOG_ITEMS = 5

/**
 * 更新履歴タイムライン内のカテゴリ別カード（新機能 / 修正 / 最適化・改善）。
 * 項目数が [DEFAULT_VISIBLE_CHANGELOG_ITEMS] を超える場合は折りたたみ表示を提供する。
 */
@Composable
internal fun ChangelogCategoryCard(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    items: List<String>,
    releaseKey: String,
) {
    if (items.isEmpty()) return
    var isExpanded by remember(releaseKey, title) { mutableStateOf(false) }
    val visibleItems = if (isExpanded || items.size <= DEFAULT_VISIBLE_CHANGELOG_ITEMS) {
        items
    } else {
        items.take(DEFAULT_VISIBLE_CHANGELOG_ITEMS)
    }

    HycoCard(
        modifier = Modifier.fillMaxWidth(),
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

            if (items.size > DEFAULT_VISIBLE_CHANGELOG_ITEMS) {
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
                        imageVector = if (isExpanded) HycoIcons.KeyboardArrowUp else HycoIcons.KeyboardArrowDown,
                        contentDescription = null,
                        tint = HycoTheme.colors.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun ChangelogLoadingView() {
    Box(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HycoProgressIndicator()
            HycoText(
                text = "GitHub Releases から更新履歴を読み込んでいます...",
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ChangelogFooter(
    state: SettingsChangelogUiState.Success,
    onLoadMore: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when {
            state.isLoadingMore -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    HycoProgressIndicator()
                    HycoText(
                        text = "過去のリリースを読み込んでいます...",
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                }
            }
            state.loadMoreError != null -> {
                ChangelogErrorCard(
                    title = if (state.isLoadMoreRateLimited) "API レート制限に達しました" else "追加の更新履歴を取得できませんでした",
                    message = state.loadMoreError,
                    onRetry = onLoadMore,
                    onOpenExternalUrl = onOpenExternalUrl,
                )
            }
            state.hasNextPage -> HycoTextButton(text = "さらに読み込む", onClick = onLoadMore)
        }
        HycoHorizontalDivider()
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            HycoTextButton(
                text = "GitHub Releases を開く",
                onClick = { onOpenExternalUrl(IssueFeedbackHelper.RELEASES_URL) },
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
internal fun ChangelogErrorCard(
    title: String,
    message: String,
    onRetry: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    HycoCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HycoText(
                text = title,
                style = HycoTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = HycoTheme.colors.error,
            )
            HycoText(
                text = message,
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HycoButton(text = "再試行", onClick = onRetry)
                HycoTextButton(
                    text = "GitHub Releases を開く",
                    onClick = { onOpenExternalUrl(IssueFeedbackHelper.RELEASES_URL) },
                )
            }
        }
    }
}
