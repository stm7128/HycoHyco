package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoQualityOption
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * プレイヤー設定シート内の画質選択セクション
 */
@Composable
fun PlayerSettingsQualitySection(
    availableQualities: List<VideoQualityOption>,
    selectedQualityId: String?,
    onQualitySelected: (String) -> Unit
) {
    if (availableQualities.isEmpty()) return

    Spacer(modifier = Modifier.height(20.dp))
    HycoText(
        text = "画質",
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = HycoTheme.colors.onSurface
    )
    Spacer(modifier = Modifier.height(8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        availableQualities.forEach { quality ->
            val isSelected = quality.id == selectedQualityId
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onQualitySelected(quality.id) }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText(
                    text = quality.label,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) HycoTheme.colors.primary else HycoTheme.colors.onSurface
                )
                if (isSelected) {
                    HycoIcon(
                        imageVector = HycoIcons.Check,
                        contentDescription = "選択中",
                        tint = HycoTheme.colors.primary
                    )
                }
            }
        }
    }
}
