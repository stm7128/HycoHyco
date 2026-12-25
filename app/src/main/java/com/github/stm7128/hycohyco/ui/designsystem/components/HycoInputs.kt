package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.LocalIsDarkTheme
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults as MiuixTextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * デュアル・デザインシステム対応共通テキスト入力フィールド
 *
 * HyperOS: Miuix `0.9.4` 純正の `TextField`（角丸フラット背景・ラベルアニメーション・フォーカス枠線）
 * Material You: Material 3 の `OutlinedTextField`
 */
@Composable
fun HycoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    label: String? = null,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    isError: Boolean = false,
    isObscured: Boolean = false
) {
    val themeMode = LocalAppThemeMode.current
    @Suppress("DEPRECATION")
    val resolvedVisualTransformation = if (isObscured) {
        PasswordVisualTransformation()
    } else {
        VisualTransformation.None
    }

    when (themeMode) {
        AppThemeMode.HYPER_OS -> {
            val inSheet = LocalInOverlaySheet.current
            val resolvedBg = if (inSheet) {
                MiuixTheme.colorScheme.secondaryContainer
            } else {
                MiuixTheme.colorScheme.surfaceContainer
            }
            val resolvedLabel = label?.takeIf { it.isNotBlank() } ?: placeholder
            val useAsPlaceholder = label.isNullOrBlank()
            val fieldColors = MiuixTextFieldDefaults.textFieldColors(
                backgroundColor = resolvedBg,
                labelColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                borderColor = if (isError) HycoTheme.colors.error else MiuixTheme.colorScheme.primary
            )
            val paddedLeading: (@Composable () -> Unit)? = leadingIcon?.let { icon ->
                { Box(modifier = Modifier.padding(start = 12.dp, end = 6.dp)) { icon() } }
            }
            val paddedTrailing: (@Composable () -> Unit)? = trailingIcon?.let { icon ->
                { Box(modifier = Modifier.padding(end = 8.dp)) { icon() } }
            }

            MiuixTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier.fillMaxWidth(),
                insideMargin = DpSize(16.dp, 12.dp),
                colors = fieldColors,
                label = resolvedLabel,
                useLabelAsPlaceholder = useAsPlaceholder,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                leadingIcon = paddedLeading,
                trailingIcon = paddedTrailing,
                singleLine = singleLine,
                maxLines = maxLines,
                visualTransformation = resolvedVisualTransformation
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier.fillMaxWidth(),
                label = label?.let { labelText -> { Text(labelText) } },
                placeholder = placeholder.takeIf { it.isNotEmpty() }?.let { ph -> { Text(ph) } },
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
                singleLine = singleLine,
                maxLines = maxLines,
                isError = isError,
                visualTransformation = resolvedVisualTransformation,
                shape = OutlinedTextFieldDefaults.shape,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions
            )
        }
    }
}

/**
 * デュアル・デザインシステム対応共通フィルタチップ
 *
 * HyperOS: Xiaomi カプセルピルスタイル（選択時は青塗りつぶし、非選択時は控えめなサーフェス）
 * Material You: Material 3 の FilterChip
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HycoFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val themeMode = LocalAppThemeMode.current

    when (themeMode) {
        AppThemeMode.HYPER_OS -> {
            val inSheet = LocalInOverlaySheet.current
            val isDark = LocalIsDarkTheme.current
            val unselectedBg = when {
                inSheet && isDark -> MiuixTheme.colorScheme.surfaceContainerHighest
                inSheet -> MiuixTheme.colorScheme.secondaryContainer
                else -> MiuixTheme.colorScheme.surfaceContainer
            }
            val baseBg = if (selected) HycoTheme.colors.primary else unselectedBg
            val bgColor = if (enabled) baseBg else baseBg.copy(alpha = 0.38f)
            val baseText = if (selected) Color.White else MiuixTheme.colorScheme.onSurface
            val textColor = if (enabled) baseText else baseText.copy(alpha = 0.38f)

            Box(
                modifier = modifier
                    .then(if (enabled) Modifier.hycoBounceClick(onClick = onClick) else Modifier)
                    .clip(RoundedCornerShape(18.dp))
                    .background(bgColor)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                MiuixText(
                    text = label,
                    color = textColor,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                )
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            FilterChip(
                selected = selected,
                onClick = onClick,
                enabled = enabled,
                label = { Text(label) },
                leadingIcon = if (selected) {
                    {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(FilterChipDefaults.IconSize)
                        )
                    }
                } else {
                    null
                },
                modifier = modifier,
                colors = FilterChipDefaults.filterChipColors()
            )
        }
    }
}
