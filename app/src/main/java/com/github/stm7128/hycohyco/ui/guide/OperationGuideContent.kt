package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 初回画面と設定画面で共通利用する操作ガイド一覧。
 *
 * 初期状態はすべて閉じ、同時に展開できるのは 1 項目まで。
 * 外部通信・設定保存・再生・IME などの副作用は一切持たない。
 */
@Composable
fun OperationGuideContent(
    entryContext: GuideEntryContext,
    gestureMode: PlayerGestureMode?,
    expandedItemId: GuideItemId?,
    onToggleItem: (GuideItemId) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    onViewportPositioned: ((LayoutCoordinates) -> Unit)? = null,
    demoSlot: @Composable (GuideItemSpec, Boolean) -> Unit = { spec, _ ->
        GuideDemoStaticPreview(spec = spec)
    },
) {
    val items = remember(entryContext, gestureMode) {
        buildGuideItemSpecs(entryContext = entryContext, gestureMode = gestureMode)
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onViewportPositioned != null) {
                    Modifier.onGloballyPositioned(onViewportPositioned)
                } else {
                    Modifier
                }
            )
            .testTag(OperationGuideTags.LIST),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "guide_intro") {
            HycoText(
                text = "知りたい項目をタップすると操作例と手順が開きます。すべて任意で閲覧でき、通信や設定変更は行いません。",
                style = HycoTheme.typography.bodySmall,
                color = HycoTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }

        items(items = items, key = { it.id.name }) { spec ->
            val isExpanded = expandedItemId == spec.id
            GuideAccordionCard(
                spec = spec,
                isExpanded = isExpanded,
                onToggle = { onToggleItem(spec.id) },
                demoContent = { demoSlot(spec, isExpanded) },
            )
        }
    }
}

@Composable
private fun GuideAccordionCard(
    spec: GuideItemSpec,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    demoContent: @Composable () -> Unit,
) {
    val colors = HycoTheme.colors
    HycoCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClick = onToggle,
                    )
                    .semantics {
                        heading()
                        stateDescription = if (isExpanded) "展開中" else "折りたたみ"
                    }
                    .padding(vertical = 4.dp)
                    .testTag(OperationGuideTags.itemHeader(spec.id)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    HycoText(
                        text = spec.title,
                        style = HycoTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isExpanded) colors.primary else colors.onSurface,
                    )
                    HycoText(
                        text = spec.summary,
                        style = HycoTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                HycoIcon(
                    imageVector = if (isExpanded) HycoIcons.KeyboardArrowUp else HycoIcons.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "閉じる" else "開く",
                    tint = if (isExpanded) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(10.dp))
                HycoHorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(OperationGuideTags.itemBody(spec.id)),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    demoContent()

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        spec.steps.forEachIndexed { index, step ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                HycoText(
                                    text = "${index + 1}.",
                                    style = HycoTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primary,
                                )
                                HycoText(
                                    text = step,
                                    style = HycoTheme.typography.bodySmall,
                                    color = colors.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    spec.note?.let { note ->
                        HycoText(
                            text = note,
                            style = HycoTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
