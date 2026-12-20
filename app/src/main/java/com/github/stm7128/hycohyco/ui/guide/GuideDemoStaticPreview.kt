package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 操作ガイドの静止図プレースホルダー（M73-1a）。
 *
 * 内部の疑似要素はすべてフォーカス対象外（`clearAndSetSemantics`）にし、
 * 読み上げと操作の誤認を防ぐ。
 */
@Composable
internal fun GuideDemoStaticPreview(
    spec: GuideItemSpec,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outline.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.primary.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                HycoText(
                    text = "操作例",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                )
            }
            HycoText(
                text = "静止図",
                fontSize = 11.sp,
                color = colors.onSurfaceVariant,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surface)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            when (spec.id) {
                GuideItemId.HOME_TABS -> StaticHomeTabDiagram()
                GuideItemId.LONG_PRESS -> StaticBadgeVideoDiagram("1.25× → 長押し 2× → 1.25×")
                GuideItemId.FULLSCREEN_GESTURE -> StaticFullscreenDiagram()
                GuideItemId.PLAYBACK_QUEUE -> StaticBadgeVideoDiagram("再生中 A  →  次 C  →  B")
                GuideItemId.OFFLINE_DOWNLOAD -> StaticBadgeVideoDiagram("歯車 → オフライン保存 → 完了")
                GuideItemId.SETTINGS_SEARCH -> StaticBadgeVideoDiagram("「ギガ」→ モバイルデータ通信時の画質")
            }
        }

        HycoText(
            text = spec.staticCaption,
            style = HycoTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun StaticHomeTabDiagram() {
    val colors = HycoTheme.colors
    Row(
        modifier = Modifier.padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HycoIcon(HycoIcons.DragHandle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
        HycoText("ランキング", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.primary)
        HycoIcon(HycoIcons.ArrowForward, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
        HycoText("先頭へ・保存", fontSize = 12.sp, color = colors.onSurface)
    }
}

@Composable
private fun StaticFullscreenDiagram() {
    val colors = HycoTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HycoIcon(HycoIcons.KeyboardArrowUp, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
        HycoText("中央（30%〜70%）上下スワイプ", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
        Spacer(modifier = Modifier.height(2.dp))
        HycoText("左：輝度 ／ 右：音量", fontSize = 11.sp, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun StaticBadgeVideoDiagram(label: String) {
    val colors = HycoTheme.colors
    Box(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.primary.copy(alpha = 0.1f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        HycoText(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
    }
}
