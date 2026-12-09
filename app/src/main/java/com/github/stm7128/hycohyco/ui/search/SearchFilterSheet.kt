package com.github.stm7128.hycohyco.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.MinViewCountFilter
import com.github.stm7128.hycohyco.domain.model.PostedDateRange
import com.github.stm7128.hycohyco.domain.model.SearchFilterCriteria
import com.github.stm7128.hycohyco.domain.model.VideoDurationRange
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

@Composable
internal fun SearchFilterButton(filter: SearchFilterCriteria, onClick: () -> Unit) {
    val colors = HycoTheme.colors
    val tint = if (filter.isActive) colors.primary else colors.onSurface
    val shape = RoundedCornerShape(20.dp)
    HycoSurface(
        shape = shape,
        color = if (filter.isActive) colors.primary.copy(alpha = 0.12f) else colors.surfaceContainer.copy(alpha = 0.7f),
        modifier = Modifier.clip(shape).clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HycoIcon(HycoIcons.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = tint)
            HycoText(
                text = if (filter.isActive) "絞り込み (${filter.activeCount})" else "絞り込み",
                fontSize = 12.sp,
                color = tint,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun SearchFilterSheet(
    visible: Boolean,
    appliedFilter: SearchFilterCriteria,
    onDismiss: () -> Unit,
    onApply: (SearchFilterCriteria) -> Unit
) {
    var draft by remember(visible, appliedFilter) { mutableStateOf(appliedFilter) }
    HycoModalBottomSheet(visible = visible, onDismissRequest = onDismiss, title = "検索結果の絞り込み") {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SearchFilterOptions("投稿日時", PostedDateRange.entries, draft.postedDate, { it.label }) {
                draft = draft.copy(postedDate = it)
            }
            SearchFilterOptions("動画時間", VideoDurationRange.entries, draft.duration, { it.label }) {
                draft = draft.copy(duration = it)
            }
            SearchFilterOptions("最低再生数", MinViewCountFilter.entries, draft.minViewCount, { it.label }) {
                draft = draft.copy(minViewCount = it)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                HycoButton(
                    text = "リセット",
                    onClick = { draft = SearchFilterCriteria() },
                    enabled = draft.isActive,
                    isOutlined = true
                )
                HycoButton(text = "適用", onClick = { onApply(draft) })
            }
        }
    }
}

@Composable
private fun <T> SearchFilterOptions(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    HycoText(text = title, color = HycoTheme.colors.onSurface)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            HycoFilterChip(selected = option == selected, onClick = { onSelect(option) }, label = label(option))
        }
    }
}
