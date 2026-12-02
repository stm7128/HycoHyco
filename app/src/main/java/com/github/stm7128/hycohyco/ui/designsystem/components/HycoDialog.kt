package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.overlay.OverlayDialog

/**
 * デュアル・デザインシステム対応の標準確認ダイアログ（常駐 `visible` 契約）。
 */
@Composable
fun HycoAlertDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    dismissText: String? = null,
    onDismiss: (() -> Unit)? = null,
    isDestructive: Boolean = false,
    confirmEnabled: Boolean = true,
    onDismissFinished: () -> Unit = {},
    bodyContent: (@Composable () -> Unit)? = null
) {
    TrackOverlayPresence(visible = visible)
    val handleDismiss = onDismiss ?: onDismissRequest
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            OverlayDialog(
                show = visible,
                modifier = modifier,
                title = title,
                summary = if (bodyContent == null) message else null,
                backgroundColor = HycoTheme.colors.surface,
                onDismissRequest = onDismissRequest,
                onDismissFinished = onDismissFinished,
                renderInRootScaffold = true
            ) {
                SurfaceContentColorBridge {
                    if (bodyContent != null) {
                        bodyContent()
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (dismissText != null) {
                            HycoTextButton(
                                text = dismissText,
                                onClick = handleDismiss,
                                modifier = Modifier.weight(1f),
                                contentColor = HycoTheme.colors.onSurfaceVariant
                            )
                        }
                        HycoTextButton(
                            text = confirmText,
                            onClick = onConfirm,
                            modifier = Modifier.weight(1f),
                            enabled = confirmEnabled,
                            contentColor = if (isDestructive) HycoTheme.colors.error else HycoTheme.colors.primary
                        )
                    }
                }
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialOverlayDismissObserver(visible = visible, onDismissFinished = onDismissFinished)
            if (visible) {
                AlertDialog(
                    onDismissRequest = onDismissRequest,
                    modifier = modifier,
                    title = { Text(text = title, fontWeight = FontWeight.Bold) },
                    text = bodyContent ?: message?.let { msg -> { Text(text = msg) } },
                    confirmButton = {
                        TextButton(onClick = onConfirm, enabled = confirmEnabled) {
                            Text(
                                text = confirmText,
                                color = if (isDestructive) HycoTheme.colors.error else HycoTheme.colors.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    dismissButton = dismissText?.let { label ->
                        {
                            TextButton(onClick = handleDismiss) {
                                Text(text = label)
                            }
                        }
                    }
                )
            }
        }
    }
}

/**
 * 自由レイアウトのカスタムダイアログ（`LikeThanksDialog` 等向け・常駐 `visible` 契約）。
 */
@Composable
fun HycoCustomDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {},
    content: @Composable () -> Unit
) {
    TrackOverlayPresence(visible = visible)
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            OverlayDialog(
                show = visible,
                modifier = modifier,
                backgroundColor = HycoTheme.colors.surfaceContainer,
                onDismissRequest = onDismissRequest,
                onDismissFinished = onDismissFinished,
                renderInRootScaffold = true
            ) {
                SurfaceContentColorBridge(content)
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialOverlayDismissObserver(visible = visible, onDismissFinished = onDismissFinished)
            if (visible) {
                Dialog(onDismissRequest = onDismissRequest) {
                    Surface(
                        modifier = modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp)),
                        shape = RoundedCornerShape(16.dp),
                        color = HycoTheme.colors.surfaceContainer,
                        tonalElevation = 6.dp
                    ) {
                        SurfaceContentColorBridge(content)
                    }
                }
            }
        }
    }
}

/**
 * 過去ログ日付ピッカー隔離ラッパー（M3 `DatePicker` / `DatePickerDialog` を `ui/designsystem/` 内へ閉鎖）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HycoDatePickerDialog(
    visible: Boolean,
    initialSelectedMillis: Long?,
    minYear: Int = NICONICO_MIN_YEAR,
    maxYear: Int,
    maxDateMillis: Long,
    onDateSelected: (Long) -> Unit,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit = {}
) {
    TrackOverlayPresence(visible = visible)
    val selectableDates = remember(minYear, maxYear, maxDateMillis) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                isSelectableNiconicoDate(utcTimeMillis, maxDateMillis)

            override fun isSelectableYear(year: Int): Boolean =
                isSelectableNiconicoYear(year, maxYear = maxYear, minYear = minYear)
        }
    }

    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            OverlayDialog(
                show = visible,
                backgroundColor = HycoTheme.colors.surface,
                outsideMargin = DpSize(12.dp, 16.dp),
                insideMargin = DpSize(8.dp, 12.dp),
                defaultWindowInsetsPadding = false,
                renderInRootScaffold = true,
                maxWidth = 380.dp,
                onDismissRequest = onDismissRequest,
                onDismissFinished = onDismissFinished
            ) {
                SurfaceContentColorBridge {
                    val datePickerState = rememberDatePickerState(
                        initialSelectedDateMillis = initialSelectedMillis,
                        yearRange = minYear..maxYear,
                        selectableDates = selectableDates
                    )
                    Column(modifier = Modifier.widthIn(max = 364.dp)) {
                        DatePicker(
                            state = datePickerState,
                            colors = DatePickerDefaults.colors(containerColor = HycoTheme.colors.surface),
                            title = {
                                MiuixText(
                                    text = "過去ログの日付を選択",
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp)
                                )
                            }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            HycoTextButton(
                                text = "キャンセル",
                                onClick = onDismissRequest,
                                contentColor = HycoTheme.colors.onSurfaceVariant
                            )
                            HycoTextButton(
                                text = "この日のコメントを表示",
                                onClick = {
                                    val selected = datePickerState.selectedDateMillis
                                    if (selected != null) onDateSelected(selected) else onDismissRequest()
                                },
                                enabled = datePickerState.selectedDateMillis != null,
                                contentColor = HycoTheme.colors.primary
                            )
                        }
                    }
                }
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialOverlayDismissObserver(visible = visible, onDismissFinished = onDismissFinished)
            if (visible) {
                val datePickerState = rememberDatePickerState(
                    initialSelectedDateMillis = initialSelectedMillis,
                    yearRange = minYear..maxYear,
                    selectableDates = selectableDates
                )
                DatePickerDialog(
                    onDismissRequest = onDismissRequest,
                    confirmButton = {
                        TextButton(
                            onClick = {
                                val selected = datePickerState.selectedDateMillis
                                if (selected != null) onDateSelected(selected) else onDismissRequest()
                            },
                            enabled = datePickerState.selectedDateMillis != null
                        ) {
                            Text("この日のコメントを表示")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = onDismissRequest) {
                            Text("キャンセル")
                        }
                    }
                ) {
                    DatePicker(
                        state = datePickerState,
                        title = {
                            Text(
                                text = "過去ログの日付を選択",
                                modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}
