package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CollectionVideoEntry
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 自分用クラウド一覧（あとで見る／所有マイリスト）における削除済み行の管理専用カード。
 * 再生・キュー・一括保存・共有の対象にせず、登録の単体・一括削除のみを許可する。
 */
@Composable
internal fun DeletedCollectionItemCard(
    entry: CollectionVideoEntry,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: (() -> Unit)?,
    onDeleteClick: (() -> Unit)?,
    onEnterSelection: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val cardModifier = if (isSelectionMode) {
        modifier.fillMaxWidth().semantics {
            role = Role.Checkbox
            selected = isSelected
        }
    } else {
        modifier.fillMaxWidth()
    }
    val titleText = entry.video.title.takeIf { it.isNotBlank() } ?: "削除された動画"
    val idText = entry.video.contentId.takeIf { it.isNotBlank() } ?: "ID 不明"

    HycoCard(
        modifier = cardModifier,
        onClick = {
            if (isSelectionMode) {
                onToggleSelect?.invoke()
            }
        },
        onLongClick = if (!isSelectionMode) onEnterSelection else null,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSelectionMode) {
                HycoIcon(
                    imageVector = HycoIcons.CheckCircle,
                    contentDescription = if (isSelected) "選択済み" else "未選択",
                    tint = if (isSelected) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                HycoText(
                    text = "削除済み",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.error,
                )
                HycoText(
                    text = titleText,
                    fontSize = 13.5.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                HycoText(
                    text = idText,
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (!isSelectionMode && onDeleteClick != null) {
                HycoIconButton(onClick = onDeleteClick) {
                    HycoIcon(
                        imageVector = HycoIcons.DeleteOutline,
                        contentDescription = "登録から削除",
                        tint = colors.error,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
