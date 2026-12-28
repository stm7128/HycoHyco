package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPreferenceSection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.hycoPreferenceSegmentSurface
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.ui.settings.search.SettingId
import com.github.stm7128.hycohyco.ui.settings.search.SettingsAnchorRegistry
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchEntryRow
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchTarget
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchAnchor
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchContainer

/**
 * 設定画面 2 階層構成のトップ画面（検索入口・アカウント・視聴統計・6 グループ一覧）。
 */
@Composable
internal fun SettingsRootList(
    scrollState: ScrollState,
    contentPadding: PaddingValues,
    anchorRegistry: SettingsAnchorRegistry,
    userSession: UserSession,
    hasUpdateAvailable: Boolean,
    onSearchClick: () -> Unit,
    onLoginClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onProfileClick: (Long) -> Unit,
    onOpenPlaybackStats: () -> Unit,
    onSelectGroup: (SettingsGroupId) -> Unit,
    registerSearchContainer: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val layoutDirection = LocalLayoutDirection.current
    val currentTopPadding = contentPadding.calculateTopPadding()
    var stableTopPadding by remember { mutableStateOf(currentTopPadding) }
    if (registerSearchContainer && currentTopPadding > 0.dp) {
        stableTopPadding = currentTopPadding
    }
    val effectiveTopPadding = if (registerSearchContainer) currentTopPadding else stableTopPadding
    val searchContainerModifier = if (registerSearchContainer) {
        Modifier.settingsSearchContainer(anchorRegistry)
    } else {
        Modifier
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = contentPadding.calculateStartPadding(layoutDirection) + 16.dp,
                end = contentPadding.calculateEndPadding(layoutDirection) + 16.dp,
                top = effectiveTopPadding + 16.dp,
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            )
            .then(searchContainerModifier),
    ) {
        SettingsSearchEntryRow(onClick = onSearchClick)
        Spacer(modifier = Modifier.height(16.dp))

        SettingsAccountSection(
            userSession = userSession,
            onLoginClick = onLoginClick,
            onLogoutClick = onLogoutClick,
            onProfileClick = onProfileClick,
        )
        Spacer(modifier = Modifier.height(12.dp))

        SettingsPlaybackStatsEntry(
            onOpenStats = onOpenPlaybackStats,
            modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.PLAYBACK_STATS)),
        )
        Spacer(modifier = Modifier.height(16.dp))

        HycoPreferenceSection(title = "設定") {
            SettingsGroupId.entries.forEachIndexed { index, group ->
                if (index > 0) HycoPreferenceDivider()
                SettingsGroupRow(
                    group = group,
                    icon = settingsGroupIcon(group),
                    showUpdateBadge = group == SettingsGroupId.UPDATES && hasUpdateAvailable,
                    onClick = { onSelectGroup(group) },
                )
            }
        }
    }
}

@Composable
private fun SettingsGroupRow(
    group: SettingsGroupId,
    icon: ImageVector,
    showUpdateBadge: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hycoPreferenceSegmentSurface()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(HycoTheme.colors.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            HycoIcon(
                imageVector = icon,
                contentDescription = null,
                tint = HycoTheme.colors.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            HycoText(
                text = group.title,
                style = HycoTheme.typography.bodyLarge,
                color = HycoTheme.colors.onSurface,
            )
            HycoText(
                text = group.subtitle,
                style = HycoTheme.typography.bodyMedium,
                color = HycoTheme.colors.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (showUpdateBadge) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(HycoTheme.colors.primary.copy(alpha = 0.16f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                HycoText(
                    text = "新バージョン",
                    style = HycoTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = HycoTheme.colors.primary,
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
        }
        HycoIcon(
            imageVector = HycoIcons.KeyboardArrowRight,
            contentDescription = null,
            tint = HycoTheme.colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun settingsGroupIcon(group: SettingsGroupId): ImageVector = when (group) {
    SettingsGroupId.APPEARANCE_HOME -> HycoIcons.ColorLens
    SettingsGroupId.PLAYBACK_QUALITY -> HycoIcons.PlayCircleOutline
    SettingsGroupId.COMMENTS_DANMAKU -> HycoIcons.Comment
    SettingsGroupId.DATA_SYNC_SHARE -> HycoIcons.Folder
    SettingsGroupId.UPDATES -> HycoIcons.Download
    SettingsGroupId.ABOUT -> HycoIcons.Info
}
