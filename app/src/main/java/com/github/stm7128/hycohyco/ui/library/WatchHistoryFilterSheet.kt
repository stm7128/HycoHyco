package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.WatchHistoryDateFilter
import com.github.stm7128.hycohyco.domain.model.WatchHistoryDownloadFilter
import com.github.stm7128.hycohyco.domain.model.WatchHistoryOriginFilter
import com.github.stm7128.hycohyco.domain.model.WatchHistoryProgressFilter
import com.github.stm7128.hycohyco.domain.model.WatchHistoryQuery
import com.github.stm7128.hycohyco.domain.model.WatchHistoryTypeFilter
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDatePickerDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WatchHistoryFilterSheet(
    visible: Boolean,
    query: WatchHistoryQuery,
    onUpdateQuery: ((WatchHistoryQuery) -> WatchHistoryQuery) -> Unit,
    onClearFilters: () -> Unit,
    onDismiss: () -> Unit,
) {
    var pickingStartDate by remember { mutableStateOf(false) }
    var pickingEndDate by remember { mutableStateOf(false) }

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "絞り込み",
        endAction = if (query.activeFilterCount > 0) {
            { HycoTextButton(text = "すべて解除", onClick = onClearFilters) }
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FilterGroup("種類") {
                WatchHistoryTypeFilter.entries.forEach { option ->
                    HycoFilterChip(
                        selected = query.typeFilter == option,
                        onClick = { onUpdateQuery { it.copy(typeFilter = option) } },
                        label = option.label,
                    )
                }
            }
            FilterGroup("視聴進捗") {
                WatchHistoryProgressFilter.entries.forEach { option ->
                    HycoFilterChip(
                        selected = query.progressFilter == option,
                        onClick = { onUpdateQuery { it.copy(progressFilter = option) } },
                        label = option.label,
                    )
                }
            }
            FilterGroup("保存状況") {
                WatchHistoryDownloadFilter.entries.forEach { option ->
                    HycoFilterChip(
                        selected = query.downloadFilter == option,
                        onClick = { onUpdateQuery { it.copy(downloadFilter = option) } },
                        label = option.label,
                    )
                }
            }
            FilterGroup("期間") {
                WatchHistoryDateFilter.entries.forEach { option ->
                    HycoFilterChip(
                        selected = query.dateFilter == option,
                        onClick = {
                            onUpdateQuery {
                                it.copy(
                                    dateFilter = option,
                                    customStartDate = if (option == WatchHistoryDateFilter.CUSTOM_RANGE) it.customStartDate ?: LocalDate.now() else it.customStartDate,
                                    customEndDate = if (option == WatchHistoryDateFilter.CUSTOM_RANGE) it.customEndDate ?: LocalDate.now() else it.customEndDate,
                                )
                            }
                        },
                        label = option.label,
                    )
                }
            }
            if (query.dateFilter == WatchHistoryDateFilter.CUSTOM_RANGE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HycoTextButton(
                        text = "開始: ${query.customStartDate ?: "未指定"}",
                        onClick = { pickingStartDate = true },
                    )
                    HycoTextButton(
                        text = "終了: ${query.customEndDate ?: "未指定"}",
                        onClick = { pickingEndDate = true },
                    )
                }
            }
            FilterGroup("由来") {
                WatchHistoryOriginFilter.entries.forEach { option ->
                    HycoFilterChip(
                        selected = query.originFilter == option,
                        onClick = { onUpdateQuery { it.copy(originFilter = option) } },
                        label = option.label,
                    )
                }
            }
        }
    }

    val todayDate = remember { LocalDate.now() }
    val todayMillis = remember(todayDate) { todayDate.toEpochMillis() }
    HycoDatePickerDialog(
        visible = pickingStartDate,
        initialSelectedMillis = query.customStartDate?.toEpochMillis() ?: todayMillis,
        maxYear = todayDate.year,
        maxDateMillis = todayMillis,
        onDateSelected = { millis ->
            pickingStartDate = false
            val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
            onUpdateQuery { it.copy(dateFilter = WatchHistoryDateFilter.CUSTOM_RANGE, customStartDate = date) }
        },
        onDismissRequest = { pickingStartDate = false },
    )
    HycoDatePickerDialog(
        visible = pickingEndDate,
        initialSelectedMillis = query.customEndDate?.toEpochMillis() ?: todayMillis,
        maxYear = todayDate.year,
        maxDateMillis = todayMillis,
        onDateSelected = { millis ->
            pickingEndDate = false
            val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
            onUpdateQuery { it.copy(dateFilter = WatchHistoryDateFilter.CUSTOM_RANGE, customEndDate = date) }
        },
        onDismissRequest = { pickingEndDate = false },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HycoText(text = title, fontSize = 13.sp, color = HycoTheme.colors.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            content()
        }
    }
}

private fun LocalDate.toEpochMillis(): Long =
    atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
