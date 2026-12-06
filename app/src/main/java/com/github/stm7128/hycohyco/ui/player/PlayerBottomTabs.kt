package com.github.stm7128.hycohyco.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTabRow

/**
 * 視聴画面下部の「コメント」／「関連動画」タブ切り替えバー
 *
 * @param selectedTab 現在選択されているタブ
 * @param commentCount コメント総件数
 * @param recommendCount 関連動画件数
 * @param onTabSelected タブ選択コールバック
 */
@Composable
fun PlayerBottomTabs(
    selectedTab: PlayerBottomTab,
    commentCount: Int,
    recommendCount: Int,
    onTabSelected: (PlayerBottomTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        if (commentCount > 0) "コメント ($commentCount)" else "コメント",
        if (recommendCount > 0) "関連動画 ($recommendCount)" else "関連動画"
    )
    val selectedIndex = if (selectedTab == PlayerBottomTab.COMMENTS) 0 else 1
    HycoTabRow(
        tabs = tabs,
        selectedTabIndex = selectedIndex,
        onTabSelected = { index ->
            onTabSelected(if (index == 0) PlayerBottomTab.COMMENTS else PlayerBottomTab.RECOMMENDS)
        },
        scrollable = false,
        contour = true,
        modifier = modifier
    )
}
