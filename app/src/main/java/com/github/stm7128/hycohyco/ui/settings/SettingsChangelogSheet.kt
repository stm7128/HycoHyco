package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.ParsedReleaseNotes
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton

/**
 * アプリ内更新履歴ボトムシートの表示状態。
 */
internal sealed interface SettingsChangelogUiState {
    data object Loading : SettingsChangelogUiState
    data class Success(val releases: List<AppReleaseInfo>) : SettingsChangelogUiState
    data class Error(val message: String) : SettingsChangelogUiState
}

/**
 * 取得処理と表示状態を内包した更新履歴ボトムシートのホスト。
 * 初回表示時と失敗後の再表示・再試行時に [AppUpdateRepository.fetchRecentReleases] を実行する。
 */
@Composable
internal fun SettingsChangelogSheetHost(
    visible: Boolean,
    appUpdateRepository: AppUpdateRepository,
    overlayTag: Any,
    onDismissRequest: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    var uiState by remember { mutableStateOf<SettingsChangelogUiState>(SettingsChangelogUiState.Loading) }
    var reloadToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(visible, reloadToken) {
        if (!visible) return@LaunchedEffect
        if (uiState is SettingsChangelogUiState.Success && reloadToken == 0) return@LaunchedEffect
        uiState = SettingsChangelogUiState.Loading
        val result = appUpdateRepository.fetchRecentReleases()
        uiState = result.fold(
            onSuccess = { releases -> SettingsChangelogUiState.Success(releases) },
            onFailure = { error ->
                SettingsChangelogUiState.Error(
                    error.message?.takeIf { it.isNotBlank() } ?: "更新履歴の取得に失敗しました"
                )
            }
        )
    }

    SettingsChangelogSheet(
        visible = visible,
        uiState = uiState,
        overlayTag = overlayTag,
        onDismissRequest = onDismissRequest,
        onRetry = { reloadToken += 1 },
        onOpenExternalUrl = onOpenExternalUrl,
    )
}

/**
 * 「設定 → アップデート → 更新履歴を見る」のボトムシート本体。
 *
 * 両テーマ（HyperOS / Material You）対応のため、`ui/designsystem/` の共通部品のみを使用する。
 */
@Composable
internal fun SettingsChangelogSheet(
    visible: Boolean,
    uiState: SettingsChangelogUiState,
    overlayTag: Any,
    onDismissRequest: () -> Unit,
    onRetry: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
) {
    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        title = "更新履歴",
        overlayTag = overlayTag,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (uiState) {
                SettingsChangelogUiState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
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

                is SettingsChangelogUiState.Error -> {
                    HycoCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HycoText(
                                text = "更新履歴を取得できませんでした",
                                style = HycoTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = HycoTheme.colors.error,
                            )
                            HycoText(
                                text = uiState.message,
                                style = HycoTheme.typography.bodySmall,
                                color = HycoTheme.colors.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                HycoButton(
                                    text = "再試行",
                                    onClick = onRetry,
                                )
                                HycoTextButton(
                                    text = "GitHub Releases を開く",
                                    onClick = { onOpenExternalUrl(IssueFeedbackHelper.RELEASES_URL) },
                                )
                            }
                        }
                    }
                }

                is SettingsChangelogUiState.Success -> {
                    if (uiState.releases.isEmpty()) {
                        HycoCard {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HycoText(
                                    text = "表示できる安定版リリースがありません",
                                    style = HycoTheme.typography.bodyMedium,
                                    color = HycoTheme.colors.onSurface,
                                )
                                HycoTextButton(
                                    text = "GitHub Releases を開く",
                                    onClick = { onOpenExternalUrl(IssueFeedbackHelper.RELEASES_URL) },
                                )
                            }
                        }
                    } else {
                        uiState.releases.forEach { release ->
                            ChangelogReleaseCard(
                                release = release,
                                onOpenReleasePage = { onOpenExternalUrl(release.htmlUrl) },
                            )
                        }
                        HycoHorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            HycoTextButton(
                                text = "GitHub Releases を開く",
                                onClick = { onOpenExternalUrl(IssueFeedbackHelper.RELEASES_URL) },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ChangelogReleaseCard(
    release: AppReleaseInfo,
    onOpenReleasePage: () -> Unit,
) {
    HycoCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoText(
                    text = release.displayVersion,
                    style = HycoTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = HycoTheme.colors.onSurface,
                )
                if (release.displayDate.isNotBlank()) {
                    HycoText(
                        text = release.displayDate,
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.onSurfaceVariant,
                    )
                }
            }

            ChangelogNotesBody(notes = release.notes)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                HycoTextButton(
                    text = "GitHub で詳細を見る",
                    onClick = onOpenReleasePage,
                )
            }
        }
    }
}

@Composable
private fun ChangelogNotesBody(notes: ParsedReleaseNotes) {
    if (notes.notice.isNotBlank()) {
        HycoText(
            text = notes.notice,
            style = HycoTheme.typography.bodySmall,
            color = if (notes.important) HycoTheme.colors.error else HycoTheme.colors.onSurface,
        )
    }
    ChangelogBulletGroup(label = "新機能", items = notes.features)
    ChangelogBulletGroup(label = "改善", items = notes.improvements)
    ChangelogBulletGroup(label = "修正", items = notes.fixes)
    if (notes.notice.isBlank() && notes.totalItemCount == 0) {
        HycoText(
            text = "詳細は GitHub Releases ページで確認してください。",
            style = HycoTheme.typography.bodySmall,
            color = HycoTheme.colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun ChangelogBulletGroup(
    label: String,
    items: List<String>,
) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HycoText(
            text = label,
            style = HycoTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = HycoTheme.colors.primary,
        )
        items.forEach { item ->
            HycoText(
                text = "・$item",
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
            )
        }
    }
}
