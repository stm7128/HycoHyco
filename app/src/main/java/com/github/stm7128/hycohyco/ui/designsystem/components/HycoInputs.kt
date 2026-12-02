package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * デュアル・デザインシステム対応共通テキスト入力フィールド
 *
 * HyperOS: Xiaomi 純正風の枠線なし・角丸フラット塗りつぶし入力バー
 * Material You: Material 3 のアウトライン入力バー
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
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false
) {
    val themeMode = LocalAppThemeMode.current
    val primaryColor = HycoTheme.colors.primary

    when (themeMode) {
        AppThemeMode.HYPER_OS -> {
            val bg = MiuixTheme.colorScheme.surfaceContainer
            val textColor = MiuixTheme.colorScheme.onSurface
            val placeholderColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
            val errorBorderModifier = if (isError) {
                Modifier.border(1.dp, HycoTheme.colors.error, RoundedCornerShape(22.dp))
            } else {
                Modifier
            }

            Column(modifier = modifier.fillMaxWidth()) {
                if (!label.isNullOrEmpty()) {
                    MiuixText(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isError) HycoTheme.colors.error else placeholderColor,
                        modifier = Modifier.padding(start = 6.dp, bottom = 4.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(bg)
                        .then(errorBorderModifier)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (leadingIcon != null) {
                        leadingIcon()
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            MiuixText(
                                text = placeholder,
                                color = placeholderColor,
                                fontSize = 15.sp
                            )
                        }
                        BasicTextField(
                            value = value,
                            onValueChange = onValueChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = singleLine,
                            maxLines = maxLines,
                            visualTransformation = visualTransformation,
                            textStyle = LocalTextStyle.current.copy(
                                color = textColor,
                                fontSize = 15.sp
                            ),
                            cursorBrush = SolidColor(primaryColor),
                            keyboardOptions = keyboardOptions,
                            keyboardActions = keyboardActions
                        )
                    }

                    if (trailingIcon != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        trailingIcon()
                    }
                }
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier.fillMaxWidth(),
                label = label?.let { labelText -> { Text(labelText) } },
                placeholder = { Text(placeholder) },
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
                singleLine = singleLine,
                maxLines = maxLines,
                visualTransformation = visualTransformation,
                isError = isError,
                shape = RoundedCornerShape(20.dp),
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
    modifier: Modifier = Modifier
) {
    val themeMode = LocalAppThemeMode.current

    when (themeMode) {
        AppThemeMode.HYPER_OS -> {
            val bgColor = if (selected) {
                HycoTheme.colors.primary
            } else {
                MiuixTheme.colorScheme.surfaceContainer
            }
            val textColor = if (selected) {
                Color.White
            } else {
                MiuixTheme.colorScheme.onSurface
            }

            Box(
                modifier = modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(bgColor)
                    .hycoBounceClick(onClick = onClick)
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
                label = { Text(label) },
                modifier = modifier,
                colors = FilterChipDefaults.filterChipColors()
            )
        }
    }
}
