package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.overlay.OverlayDialog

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
                    CompositionLocalProvider(LocalInOverlaySheet provides true) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                        ) {
                            DatePicker(
                                state = datePickerState,
                                title = {
                                    Text(
                                        text = "過去ログの日付を選択",
                                        style = HycoTheme.typography.titleMedium,
                                        modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
