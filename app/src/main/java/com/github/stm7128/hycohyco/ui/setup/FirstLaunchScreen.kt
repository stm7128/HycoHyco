package com.github.stm7128.hycohyco.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.ui.guide.GuideEntryContext
import com.github.stm7128.hycohyco.ui.guide.OperationGuideSheet
import com.github.stm7128.hycohyco.ui.guide.OperationGuideTags

/**
 * 初回セットアップ画面（テーマ選択＋任意のホームタブ編集・操作ガイド入口）。
 *
 * 主操作「このスタイルで始める」を最下部に維持しつつ、
 * 任意の補助導線として「ホームのタブを編集」「使い方を見る」を提供する。
 * HyperOS / Material You 双方でシートを描画できるよう内部で [HycoOverlayHost] を配置する。
 */
@Composable
fun FirstLaunchScreen(
    themeSettings: ThemeSettings,
    gestureMode: PlayerGestureMode?,
    isSaving: Boolean,
    saveError: String?,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenHomeTabEditor: (() -> Unit)? = null,
    isHomeTabEditorVisible: Boolean = false,
    homeTabEditorOverlay: @Composable (overlayTag: Any) -> Unit = {},
) {
    var isGuideVisible by remember { mutableStateOf(false) }
    var isGuideDismissing by remember { mutableStateOf(false) }
    val guideOverlayTag = remember { Any() }
    val homeEditorOverlayTag = remember { Any() }

    LaunchedEffect(isSaving, isHomeTabEditorVisible) {
        if (isSaving || isHomeTabEditorVisible) {
            isGuideVisible = false
        }
    }

    HycoOverlayHost(modifier = modifier.fillMaxSize()) { hasActiveOverlay ->
        ThemeSetupScreen(
            themeSettings = themeSettings,
            isSaving = isSaving,
            saveError = saveError,
            onSelectThemeMode = { mode ->
                if (!hasActiveOverlay && !isGuideDismissing) {
                    onSelectThemeMode(mode)
                }
            },
            onConfirm = {
                if (!hasActiveOverlay && !isGuideDismissing) {
                    onConfirm()
                }
            },
            secondaryActions = {
                if (onOpenHomeTabEditor != null) {
                    HycoButton(
                        onClick = {
                            if (!hasActiveOverlay && !isGuideDismissing && !isSaving) {
                                onOpenHomeTabEditor()
                            }
                        },
                        enabled = !isSaving && !isGuideVisible && !isGuideDismissing,
                        isOutlined = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(OperationGuideTags.FIRST_LAUNCH_HOME_TABS_BUTTON),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HycoIcon(
                                imageVector = HycoIcons.Tune,
                                contentDescription = null,
                                tint = HycoTheme.colors.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            HycoText(
                                text = "ホームのタブを編集",
                                style = HycoTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
                HycoTextButton(
                    text = "使い方を見る",
                    enabled = !isSaving && !isHomeTabEditorVisible && !isGuideDismissing,
                    onClick = {
                        if (!hasActiveOverlay && !isGuideDismissing && !isSaving) {
                            isGuideVisible = true
                        }
                    },
                    modifier = Modifier.testTag(OperationGuideTags.FIRST_LAUNCH_GUIDE_BUTTON),
                )
            },
        )

        OperationGuideSheet(
            visible = isGuideVisible,
            entryContext = GuideEntryContext.FIRST_LAUNCH,
            gestureMode = gestureMode,
            onDismissRequest = {
                isGuideDismissing = true
                isGuideVisible = false
            },
            onDismissFinished = {
                isGuideDismissing = false
            },
            overlayTag = guideOverlayTag,
        )

        homeTabEditorOverlay(homeEditorOverlayTag)
    }
}
