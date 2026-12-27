package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.player.SleepTimerManager
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField

/**
 * スリープタイマーのカスタム分数入力ダイアログ（1〜180 分、前回値を初期表示）。
 */
@Composable
internal fun SleepTimerCustomDialog(
    visible: Boolean,
    initialMinutes: Int,
    onDismissRequest: () -> Unit,
    onConfirmMinutes: (Int) -> Unit,
) {
    val safeInitial = initialMinutes.coerceIn(
        SleepTimerManager.MIN_CUSTOM_MINUTES,
        SleepTimerManager.MAX_CUSTOM_MINUTES,
    )
    var inputText by remember { mutableStateOf(safeInitial.toString()) }
    LaunchedEffect(visible, safeInitial) {
        if (visible) inputText = safeInitial.toString()
    }

    val parsed = inputText.trim().toIntOrNull()
    val isValid = parsed != null && parsed in SleepTimerManager.MIN_CUSTOM_MINUTES..SleepTimerManager.MAX_CUSTOM_MINUTES
    val submit: () -> Unit = {
        if (parsed != null && isValid) {
            onConfirmMinutes(parsed)
            onDismissRequest()
        }
    }

    HycoAlertDialog(
        visible = visible,
        onDismissRequest = onDismissRequest,
        title = "スリープタイマー（カスタム）",
        confirmText = "開始",
        confirmEnabled = isValid,
        onConfirm = submit,
        dismissText = "キャンセル",
        onDismiss = onDismissRequest,
        bodyContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HycoTextField(
                    value = inputText,
                    onValueChange = { next ->
                        if (next.length <= 3 && next.all { it.isDigit() }) inputText = next
                    },
                    label = "分数（${SleepTimerManager.MIN_CUSTOM_MINUTES}〜${SleepTimerManager.MAX_CUSTOM_MINUTES}分）",
                    singleLine = true,
                    isError = inputText.isNotEmpty() && !isValid,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
                val helperColor = if (inputText.isNotEmpty() && !isValid) {
                    HycoTheme.colors.error
                } else {
                    HycoTheme.colors.onSurfaceVariant
                }
                HycoText(
                    text = "${SleepTimerManager.MIN_CUSTOM_MINUTES}〜${SleepTimerManager.MAX_CUSTOM_MINUTES}分の整数で指定してください",
                    fontSize = 12.sp,
                    color = helperColor,
                )
            }
        },
    )
}
