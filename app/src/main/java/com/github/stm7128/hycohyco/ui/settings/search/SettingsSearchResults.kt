package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 設定画面先頭の検索入口行（単一ボタン）。
 * 初期表示でキーボードを出さないよう入力欄ではなくボタンとして構成する。
 */
@Composable
fun SettingsSearchEntryRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    HycoCard(
        onClick = onClick,
        cornerRadius = 16.dp,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("settings_search_entry"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoIcon(
                imageVector = HycoIcons.Search,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            HycoText(
                text = "設定を検索",
                style = HycoTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 検索シート未入力時のカテゴリ一覧（通常表示順）。
 */
@Composable
internal fun SettingsSearchCategoryList(
    categories: List<SettingsCategoryId>,
    listState: LazyListState,
    onSelectCategory: (SettingsCategoryId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
    ) {
        item(key = "category_header") {
            HycoText(
                text = "カテゴリから移動",
                style = HycoTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
        }
        items(categories, key = { it.name }) { category ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { onSelectCategory(category) }
                    .padding(horizontal = 8.dp, vertical = 12.dp)
                    .testTag("settings_search_category_${category.name}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoText(
                    text = category.title,
                    style = HycoTheme.typography.bodyLarge,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                HycoIcon(
                    imageVector = HycoIcons.ArrowForwardIos,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
            HycoHorizontalDivider(color = colors.outline.copy(alpha = 0.16f))
        }
    }
}

/**
 * 検索語入力中の一致項目一覧（移動専用・スイッチなし）。
 */
@Composable
internal fun SettingsSearchResultsList(
    results: List<SettingsSearchResult>,
    listState: LazyListState,
    onSelectResult: (SettingsSearchResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
    ) {
        item(key = "result_count") {
            HycoText(
                text = "${results.size} 件見つかりました",
                style = HycoTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 4.dp, vertical = 8.dp)
                    .testTag("settings_search_count"),
            )
        }
        items(results, key = { it.key }) { result ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { onSelectResult(result) }
                    .padding(horizontal = 8.dp, vertical = 10.dp)
                    .testTag("settings_search_result_${result.key}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    HycoText(
                        text = result.title,
                        style = HycoTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    HycoText(
                        text = result.categoryTitle,
                        style = HycoTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    if (!result.availabilityNote.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        HycoText(
                            text = result.availabilityNote,
                            style = HycoTheme.typography.bodySmall,
                            color = colors.primary,
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                HycoIcon(
                    imageVector = HycoIcons.ArrowForwardIos,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
            HycoHorizontalDivider(color = colors.outline.copy(alpha = 0.16f))
        }
    }
}

/**
 * 検索結果0件時の案内表示と消去操作。
 */
@Composable
internal fun SettingsSearchEmptyState(
    onClearQuery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp)
            .testTag("settings_search_empty"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        HycoText(
            text = "一致する設定がありません",
            style = HycoTheme.typography.bodyLarge,
            color = HycoTheme.colors.onSurfaceVariant,
        )
        HycoTextButton(
            text = "検索語を消去",
            onClick = onClearQuery,
            modifier = Modifier.testTag("settings_search_empty_clear"),
        )
    }
}
