package com.github.stm7128.hycohyco.ui.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.R
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.InstallMethodAvailability
import com.github.stm7128.hycohyco.domain.model.SemanticVersion
import com.github.stm7128.hycohyco.ui.common.AppUpdatePhase
import com.github.stm7128.hycohyco.ui.common.hasImportantRelease
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private val ICON_BG_COLOR = Color(0xFF0F172A)

/**
 * Morphe スタイルのタイムライン＆カテゴリ別カード形式アプリ更新案内ボトムシート（常駐 `visible` 契約）。
 */
@Composable
fun AppUpdateSheet(
    visible: Boolean,
    release: AppReleaseInfo,
    currentVersion: String,
    onDismissRequest: () -> Unit,
    onSkipVersion: () -> Unit,
    onOpenGitHub: () -> Unit,
    onDownload: () -> Unit,
    onDismissFinished: () -> Unit = {},
    hasDirectApk: Boolean = false,
    installMethod: AppInstallMethod = AppInstallMethod.NATIVE,
    methodAvailabilities: List<InstallMethodAvailability> = emptyList(),
    updatePhase: AppUpdatePhase = AppUpdatePhase.Idle,
    onSelectInstallMethod: (AppInstallMethod) -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onFallbackToNativeInstall: () -> Unit = {},
    onOpenUnknownAppSourcesSettings: () -> Unit = {},
    unappliedReleases: List<AppReleaseInfo> = emptyList(),
) {
    val isBusy = updatePhase is AppUpdatePhase.Downloading || updatePhase is AppUpdatePhase.Installing
    val timelineScrollState = rememberScrollState()
    var sheetPresentation by remember { mutableIntStateOf(0) }
    val timelineReleases = remember(release, unappliedReleases) {
        unappliedReleases.ifEmpty { listOf(release) }
    }
    val showImportantBadge = remember(release, unappliedReleases) {
        hasImportantRelease(release, unappliedReleases)
    }

    key(sheetPresentation) {
        HycoModalBottomSheet(
            visible = visible,
            onDismissRequest = {
                if (isBusy) {
                    // 閉じ要求の通知前にシートが隠れるテーマでも、進捗を引き継いで再表示する。
                    if (visible) sheetPresentation++
                } else {
                    onDismissRequest()
                }
            },
            onDismissFinished = onDismissFinished,
            title = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.86f)
                    .padding(horizontal = 16.dp),
            ) {
                UpdateSheetHeader(
                    release = release,
                    currentVersion = currentVersion,
                    isImportant = showImportantBadge,
                    dismissEnabled = !isBusy,
                    onDismissRequest = onDismissRequest,
                )
                Spacer(modifier = Modifier.height(12.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(timelineScrollState),
                ) {
                    UpdateTimelineBody(releases = timelineReleases)
                    Spacer(modifier = Modifier.height(12.dp))
                }

                HycoHorizontalDivider(color = HycoTheme.colors.outline.copy(alpha = 0.2f))
                Spacer(modifier = Modifier.height(12.dp))

                AppUpdateInstallControls(
                    hasDirectApk = hasDirectApk,
                    installMethod = installMethod,
                    methodAvailabilities = methodAvailabilities,
                    updatePhase = updatePhase,
                    onSelectInstallMethod = onSelectInstallMethod,
                    onSkipVersion = onSkipVersion,
                    onOpenGitHub = onOpenGitHub,
                    onDownload = onDownload,
                    onCancelDownload = onCancelDownload,
                    onFallbackToNativeInstall = onFallbackToNativeInstall,
                    onOpenUnknownAppSourcesSettings = onOpenUnknownAppSourcesSettings,
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun UpdateSheetHeader(
    release: AppReleaseInfo,
    currentVersion: String,
    isImportant: Boolean,
    dismissEnabled: Boolean,
    onDismissRequest: () -> Unit,
) {
    val currentDisplay = SemanticVersion.normalizeDisplay(currentVersion)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ICON_BG_COLOR),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = "HycoHyco",
                modifier = Modifier.size(54.dp),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            HycoText(
                text = "アップデートが利用可能です",
                style = HycoTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = HycoTheme.colors.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HycoText(
                    text = "HycoHyco • $currentDisplay → ${release.displayVersion}",
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.onSurfaceVariant,
                )
                if (isImportant) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(HycoTheme.colors.primary.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        HycoText(
                            text = "推奨更新",
                            style = HycoTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = HycoTheme.colors.primary,
                        )
                    }
                }
            }
        }
        HycoIconButton(onClick = onDismissRequest, enabled = dismissEnabled) {
            HycoIcon(
                imageVector = HycoIcons.Close,
                contentDescription = "閉じる",
                tint = HycoTheme.colors.onSurfaceVariant,
            )
        }
    }
}
