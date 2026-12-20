package com.github.stm7128.hycohyco.ui.setup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.ui.guide.OperationGuideTags

/**
 * 初回起動時のテーマ選択画面
 *
 * ユーザーに HyperOS スタイルと Material You スタイルの特徴を提示し、
 * 好みのデザインを選択させる。
 *
 * @param themeSettings 現在のテーマ設定
 * @param onSelectThemeMode テーマ選択時のコールバック
 * @param onConfirm 確定ボタン押下時のコールバック
 */
@Composable
fun ThemeSetupScreen(
    themeSettings: ThemeSettings,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    isSaving: Boolean = false,
    saveError: String? = null,
    secondaryActions: (@Composable () -> Unit)? = null,
) {
    HycoSurface(
        modifier = modifier.fillMaxSize(),
        color = HycoTheme.colors.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(24.dp))

                HycoText(
                    text = "ようこそ HycoHyco へ",
                    style = HycoTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                HycoText(
                    text = "アプリのデザインスタイルを選択してください。\n後から設定画面でいつでも切り替えられます。",
                    style = HycoTheme.typography.bodyMedium,
                    color = HycoTheme.colors.onBackgroundVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(32.dp))

                Column(modifier = Modifier.selectableGroup()) {
                    // HyperOS 選択カード
                    ThemeOptionCard(
                        title = "HyperOS スタイル",
                        subtitle = "Xiaomi HyperOS 風のスクワークル角丸と\nすりガラス質感のモダンなデザイン",
                        icon = HycoIcons.PhoneAndroid,
                        isSelected = themeSettings.themeMode == AppThemeMode.HYPER_OS,
                        enabled = !isSaving,
                        onClick = { onSelectThemeMode(AppThemeMode.HYPER_OS) }
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Material You 選択カード
                    ThemeOptionCard(
                        title = "Material You スタイル",
                        subtitle = "壁紙と連動する Dynamic Color と\nGoogle Pixel ライクなフラットデザイン",
                        icon = HycoIcons.ColorLens,
                        isSelected = themeSettings.themeMode == AppThemeMode.MATERIAL_YOU,
                        enabled = !isSaving,
                        onClick = { onSelectThemeMode(AppThemeMode.MATERIAL_YOU) }
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // ライブプレビューコンポーネント
                LiveThemePreview(themeMode = themeSettings.themeMode)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (saveError != null) {
                    HycoText(
                        text = saveError,
                        style = HycoTheme.typography.bodySmall,
                        color = HycoTheme.colors.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    )
                }
                HycoButton(
                    text = if (isSaving) "保存中..." else "このスタイルで始める",
                    onClick = onConfirm,
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag(OperationGuideTags.FIRST_LAUNCH_CONFIRM_BUTTON)
                )
                if (secondaryActions != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    secondaryActions()
                }
            }
        }
    }
}

/**
 * テーマ選択肢のカード
 */
@Composable
private fun ThemeOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isSelected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val borderColor = if (isSelected) {
        HycoTheme.colors.primary
    } else {
        HycoTheme.colors.outline
    }

    val cardShape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .border(
                border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
                shape = cardShape
            )
            .selectable(
                selected = isSelected,
                enabled = enabled,
                onClick = onClick,
                role = Role.RadioButton
            )
            .padding(20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            HycoIcon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) HycoTheme.colors.primary else HycoTheme.colors.onSurfaceVariant,
                modifier = Modifier.size(36.dp)
            )

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                HycoText(
                    text = title,
                    style = HycoTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                HycoText(
                    text = subtitle,
                    style = HycoTheme.typography.bodySmall,
                    color = HycoTheme.colors.onSurfaceVariant
                )
            }

            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                HycoIcon(
                    imageVector = HycoIcons.CheckCircle,
                    contentDescription = "選択中",
                    tint = HycoTheme.colors.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

/**
 * 選択中テーマのプレビュー表示
 */
@Composable
private fun LiveThemePreview(themeMode: AppThemeMode) {
    HycoCard(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HycoText(
                text = "プレビュー: ${if (themeMode == AppThemeMode.HYPER_OS) "HyperOS" else "Material You"}",
                style = HycoTheme.typography.labelMedium,
                color = HycoTheme.colors.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            HycoText(
                text = "公式アプリより軽く、あなたの好みにフィットするUI体験",
                style = HycoTheme.typography.bodyMedium
            )
        }
    }
}
