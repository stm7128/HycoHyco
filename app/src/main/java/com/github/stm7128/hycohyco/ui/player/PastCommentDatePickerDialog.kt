package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoDatePickerDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.MILLIS_PER_DAY
import com.github.stm7128.hycohyco.ui.designsystem.components.calculateCurrentJstYear
import com.github.stm7128.hycohyco.ui.designsystem.components.calculateTodayJstUtcEndMillis
import com.github.stm7128.hycohyco.ui.designsystem.components.convertUtcDateMillisToJstEndOfDay
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 過去ログコメント表示中であることを通知し、最新コメントへ戻す操作を提供するバナー
 */
@Composable
fun PastLogActiveBanner(
    dateLabel: String,
    onResetToLatest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val warningAccent = HycoTheme.colors.warningAccent
    HycoSurface(
        shape = RoundedCornerShape(10.dp),
        color = warningAccent.copy(alpha = 0.14f),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HycoIcon(
                    imageVector = HycoIcons.History,
                    contentDescription = null,
                    tint = warningAccent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                HycoText(
                    text = "$dateLabel 時点の過去ログを表示中",
                    color = warningAccent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            HycoText(
                text = "最新に戻す",
                color = HycoTheme.colors.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable { onResetToLatest() }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * 過去ログコメント取得のための日付選択ダイアログ（常駐 `visible` 契約）。
 *
 * 選択された日付の日本時間 (Asia/Tokyo) 23:59:59 の UNIX 秒を算出し、
 * nvcomment API の `additionals.when` パラメータ用に返す。
 */
@Composable
fun PastCommentDatePickerDialog(
    visible: Boolean,
    onDateSelected: (timestampSec: Long, dateLabel: String) -> Unit,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit = {}
) {
    val todayUtcEndMillis = remember { calculateTodayJstUtcEndMillis() }
    val currentYear = remember { calculateCurrentJstYear() }

    HycoDatePickerDialog(
        visible = visible,
        initialSelectedMillis = todayUtcEndMillis - MILLIS_PER_DAY,
        maxYear = currentYear,
        maxDateMillis = todayUtcEndMillis,
        onDateSelected = { selectedMillis ->
            val (timestampSec, label) = convertUtcDateMillisToJstEndOfDay(selectedMillis)
            onDateSelected(timestampSec, label)
        },
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished
    )
}
