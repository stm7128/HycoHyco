package com.github.stm7128.hycohyco.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTabRow
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton

internal object HomeScreenTags {
    const val TAB_BAR = "home_tab_bar"
    const val LAYOUT_ERROR_BANNER = "home_tab_layout_error_banner"
    const val LAYOUT_RETRY_BUTTON = "home_tab_layout_retry_button"
}

/**
 * ホーム上部タブ列と配置読込エラー時の再試行バナー。
 *
 * 表示タブが1件のみのときはタブ列自体を省略し、同一の [tabsState] からラベルと選択添字を解決する。
 */
@Composable
internal fun HomeTabBar(
    tabsState: HomeTabsUiState,
    onSelectMode: (HomeMode) -> Unit,
    onRetryLayout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        val errorMessage = tabsState.layoutError
        if (errorMessage != null) {
            HycoCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag(HomeScreenTags.LAYOUT_ERROR_BANNER),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HycoText(
                        text = errorMessage,
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.error,
                        modifier = Modifier.weight(1f),
                    )
                    HycoTextButton(
                        text = if (tabsState.isLayoutRetrying) "再試行中" else "再試行",
                        onClick = onRetryLayout,
                        enabled = !tabsState.isLayoutRetrying,
                        modifier = Modifier.testTag(HomeScreenTags.LAYOUT_RETRY_BUTTON),
                    )
                }
            }
        }

        if (tabsState.showTabBar) {
            // タブの並び順や表示件数が変化したときだけ内部 TabRow の幅計算を再生成する
            key(tabsState.visibleModes) {
                HycoTabRow(
                    tabs = tabsState.visibleModes.map { it.title },
                    selectedTabIndex = tabsState.selectedTabIndex,
                    onTabSelected = { index ->
                        tabsState.visibleModes.getOrNull(index)?.let(onSelectMode)
                    },
                    scrollable = true,
                    edgePadding = 16.dp,
                    modifier = Modifier
                        .padding(vertical = 6.dp)
                        .testTag(HomeScreenTags.TAB_BAR),
                )
            }
        }
    }
}
