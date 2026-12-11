package com.github.stm7128.hycohyco.ui.main

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.InstallMethodAvailability
import com.github.stm7128.hycohyco.ui.common.AppUpdatePhase
import com.github.stm7128.hycohyco.ui.common.formatUpdateProgressText
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoLinearProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * [AppUpdateSheet] 下部に表示するインストール方式選択・進捗・アクション操作領域
 */
@Composable
internal fun AppUpdateInstallControls(
    hasDirectApk: Boolean,
    installMethod: AppInstallMethod,
    methodAvailabilities: List<InstallMethodAvailability>,
    updatePhase: AppUpdatePhase,
    onSelectInstallMethod: (AppInstallMethod) -> Unit,
    onSkipVersion: () -> Unit,
    onOpenGitHub: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onFallbackToNativeInstall: () -> Unit,
    onOpenUnknownAppSourcesSettings: () -> Unit,
) {
    val isBusy = updatePhase is AppUpdatePhase.Downloading || updatePhase is AppUpdatePhase.Installing
    val isWaitingForPermission = updatePhase is AppUpdatePhase.WaitingUnknownAppPermission
    val selectedAvailability = methodAvailabilities.firstOrNull { it.method == installMethod }

    if (hasDirectApk && !isWaitingForPermission) {
        MethodSelectorRow(
            selectedMethod = installMethod,
            selectedAvailability = selectedAvailability,
            enabled = !isBusy,
            onSelectInstallMethod = onSelectInstallMethod,
        )
        Spacer(modifier = Modifier.height(8.dp))
    }

    UpdatePhaseBanner(
        updatePhase = updatePhase,
        onFallbackToNativeInstall = onFallbackToNativeInstall,
        onOpenUnknownAppSourcesSettings = onOpenUnknownAppSourcesSettings,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HycoButton(
            text = "この版をスキップ",
            onClick = onSkipVersion,
            isOutlined = true,
            enabled = !isBusy,
            modifier = Modifier.weight(1f),
        )
        HycoButton(
            onClick = onOpenGitHub,
            isOutlined = true,
            modifier = Modifier.weight(1f),
        ) {
            HycoIcon(
                imageVector = HycoIcons.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            HycoText(text = "GitHub")
        }
    }
    Spacer(modifier = Modifier.height(10.dp))

    when {
        updatePhase is AppUpdatePhase.Downloading -> {
            HycoButton(
                text = "ダウンロードを中止",
                onClick = onCancelDownload,
                isOutlined = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        updatePhase is AppUpdatePhase.Installing -> {
            HycoButton(
                onClick = {},
                enabled = false,
                modifier = Modifier.fillMaxWidth(),
            ) {
                HycoProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                HycoText(text = "${updatePhase.method.displayName} で適用中…", fontWeight = FontWeight.SemiBold)
            }
        }
        isWaitingForPermission -> {
            HycoButton(
                text = "インストールを再試行",
                onClick = onFallbackToNativeInstall,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        hasDirectApk && selectedAvailability?.isAvailable == false -> {
            HycoButton(
                text = "利用状況を再確認",
                onClick = { onSelectInstallMethod(installMethod) },
                isOutlined = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        else -> {
            val buttonLabel = if (hasDirectApk) {
                "ダウンロードして更新 (${installMethod.displayName})"
            } else {
                "ダウンロード"
            }
            HycoButton(
                onClick = onDownload,
                modifier = Modifier.fillMaxWidth(),
            ) {
                HycoIcon(
                    imageVector = HycoIcons.Download,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                HycoText(text = buttonLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun MethodSelectorRow(
    selectedMethod: AppInstallMethod,
    selectedAvailability: InstallMethodAvailability?,
    enabled: Boolean,
    onSelectInstallMethod: (AppInstallMethod) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppInstallMethod.entries.forEach { method ->
                HycoFilterChip(
                    selected = selectedMethod == method,
                    onClick = { onSelectInstallMethod(method) },
                    label = method.displayName,
                    enabled = enabled,
                )
            }
        }
        if (selectedAvailability != null) {
            Spacer(modifier = Modifier.height(4.dp))
            val statusColor = if (selectedAvailability.isAvailable) {
                HycoTheme.colors.onSurfaceVariant
            } else {
                HycoTheme.colors.error
            }
            HycoText(
                text = "適用方式: ${selectedMethod.displayName}（${selectedAvailability.statusLabel}）",
                style = HycoTheme.typography.bodySmall,
                color = statusColor,
            )
            if (!selectedAvailability.isAvailable) {
                HycoText(
                    text = "利用できる状態にして再確認するか、別の方式を選んでください",
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun UpdatePhaseBanner(
    updatePhase: AppUpdatePhase,
    onFallbackToNativeInstall: () -> Unit,
    onOpenUnknownAppSourcesSettings: () -> Unit,
) {
    when (updatePhase) {
        is AppUpdatePhase.Idle -> Unit
        is AppUpdatePhase.Downloading -> {
            Column(modifier = Modifier.fillMaxWidth()) {
                val fraction = updatePhase.progress.fraction
                if (fraction != null) {
                    HycoLinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    HycoLinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(modifier = Modifier.height(4.dp))
                HycoText(
                    text = formatUpdateProgressText(updatePhase.progress),
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
        is AppUpdatePhase.Installing -> {
            Column(modifier = Modifier.fillMaxWidth()) {
                HycoLinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
        is AppUpdatePhase.WaitingUnknownAppPermission -> {
            Column(modifier = Modifier.fillMaxWidth()) {
                HycoText(
                    text = "APK をダウンロード済みです。「不明なアプリのインストール」を許可すると更新できます。",
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.primary,
                )
                Spacer(modifier = Modifier.height(6.dp))
                HycoButton(
                    text = "許可設定を開く",
                    onClick = onOpenUnknownAppSourcesSettings,
                    isOutlined = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
        is AppUpdatePhase.Completed -> {
            Column(modifier = Modifier.fillMaxWidth()) {
                HycoText(
                    text = updatePhase.message,
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
        is AppUpdatePhase.Error -> {
            Column(modifier = Modifier.fillMaxWidth()) {
                HycoText(
                    text = updatePhase.message,
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.error,
                )
                if (updatePhase.canFallbackToNative) {
                    Spacer(modifier = Modifier.height(6.dp))
                    HycoButton(
                        text = "標準インストーラーで開く",
                        onClick = onFallbackToNativeInstall,
                        isOutlined = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}
