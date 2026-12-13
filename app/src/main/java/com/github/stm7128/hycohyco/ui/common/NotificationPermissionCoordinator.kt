package com.github.stm7128.hycohyco.ui.common

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog

/**
 * 通知権限（Android 13+ `POST_NOTIFICATIONS`）が必要となる機能別コンテキスト。
 */
enum class NotificationPermissionFeature(
    val title: String,
    val rationale: String,
) {
    PLAYBACK(
        title = "再生コントロール通知の許可",
        rationale = "バックグラウンド再生やピクチャー・イン・ピクチャー中に通知へ操作コントローラーを表示するには通知の許可が必要です。許可しない場合でも動画の閲覧・再生は継続できます。",
    ),
    DOWNLOAD(
        title = "保存進捗通知の許可",
        rationale = "オフライン保存の進行状況や完了通知を受け取るには通知の許可が必要です。許可しない場合でもアプリ内の保存と閲覧は継続できます。",
    ),
}

internal fun shouldPromptNotificationPermission(
    sdkInt: Int,
    isGranted: Boolean,
    alreadyPrompted: Boolean,
): Boolean = sdkInt >= Build.VERSION_CODES.TIRAMISU && !isGranted && !alreadyPrompted

internal fun Context.hasNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/**
 * セッション内で同じ機能に対して通知権限要求を重複させない純粋状態管理。
 */
internal class NotificationPermissionGateState {
    private val promptedFeatures = mutableSetOf<NotificationPermissionFeature>()

    fun tryAcquirePrompt(
        feature: NotificationPermissionFeature,
        sdkInt: Int,
        isGranted: Boolean,
    ): Boolean {
        if (!shouldPromptNotificationPermission(sdkInt, isGranted, feature in promptedFeatures)) {
            return false
        }
        promptedFeatures += feature
        return true
    }

    fun hasPrompted(feature: NotificationPermissionFeature): Boolean = feature in promptedFeatures
}

internal val LocalNotificationPermissionRequester =
    staticCompositionLocalOf<((NotificationPermissionFeature, () -> Unit) -> Unit)?> { null }

@Composable
internal fun rememberNotificationPermissionAction(): (NotificationPermissionFeature, () -> Unit) -> Unit {
    val requester = LocalNotificationPermissionRequester.current
    return { feature, action ->
        if (requester != null) requester(feature, action) else action()
    }
}

@Composable
internal fun NotificationPermissionRationaleDialog(
    feature: NotificationPermissionFeature?,
    onDismiss: () -> Unit,
    onConfirmRequest: () -> Unit,
) {
    HycoAlertDialog(
        visible = feature != null,
        onDismissRequest = onDismiss,
        title = feature?.title.orEmpty(),
        message = feature?.rationale.orEmpty(),
        confirmText = "許可へ進む",
        dismissText = "今はしない",
        onConfirm = {
            onDismiss()
            onConfirmRequest()
        },
        onDismiss = onDismiss,
    )
}
