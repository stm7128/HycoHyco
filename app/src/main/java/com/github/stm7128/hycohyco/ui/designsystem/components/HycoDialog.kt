package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.overlay.OverlayDialog

/**
 * デュアル・デザインシステム対応の標準確認ダイアログ（常駐 `visible` 契約）。
 */
@Composable
fun HycoAlertDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    dismissText: String? = null,
    onDismiss: (() -> Unit)? = null,
    isDestructive: Boolean = false,
    confirmEnabled: Boolean = true,
    onDismissFinished: () -> Unit = {},
    bodyContent: (@Composable () -> Unit)? = null
) {
    TrackOverlayPresence(visible = visible)
    val handleDismiss = onDismiss ?: onDismissRequest
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            OverlayDialog(
                show = visible,
                modifier = modifier,
                title = title,
                summary = if (bodyContent == null) message else null,
                onDismissRequest = onDismissRequest,
                onDismissFinished = onDismissFinished,
                renderInRootScaffold = true
            ) {
                CompositionLocalProvider(LocalInOverlaySheet provides true) {
                    SurfaceContentColorBridge {
                        if (bodyContent != null) {
                            bodyContent()
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (dismissText != null) {
                                HycoTextButton(
                                    text = dismissText,
                                    onClick = handleDismiss,
                                    modifier = Modifier.weight(1f),
                                    contentColor = HycoTheme.colors.onSurfaceVariant
                                )
                            }
                            HycoTextButton(
                                text = confirmText,
                                onClick = onConfirm,
                                modifier = Modifier.weight(1f),
                                enabled = confirmEnabled,
                                contentColor = if (isDestructive) HycoTheme.colors.error else HycoTheme.colors.primary
                            )
                        }
                    }
                }
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialOverlayDismissObserver(visible = visible, onDismissFinished = onDismissFinished)
            if (visible) {
                AlertDialog(
                    onDismissRequest = onDismissRequest,
                    modifier = modifier,
                    title = { Text(text = title, fontWeight = FontWeight.Bold) },
                    text = bodyContent?.let { contentBlock ->
                        {
                            CompositionLocalProvider(LocalInOverlaySheet provides true) {
                                contentBlock()
                            }
                        }
                    } ?: message?.let { msg -> { Text(text = msg) } },
                    confirmButton = {
                        TextButton(
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = if (isDestructive) HycoTheme.colors.error else HycoTheme.colors.primary
                            )
                        ) {
                            Text(
                                text = confirmText,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    dismissButton = dismissText?.let { label ->
                        {
                            TextButton(onClick = handleDismiss) {
                                Text(text = label)
                            }
                        }
                    }
                )
            }
        }
    }
}

/**
 * 自由レイアウトのカスタムダイアログ（`LikeThanksDialog` 等向け・常駐 `visible` 契約）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HycoCustomDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {},
    content: @Composable () -> Unit
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            TrackOverlayPresence(visible = visible)
            OverlayDialog(
                show = visible,
                modifier = modifier,
                onDismissRequest = onDismissRequest,
                onDismissFinished = onDismissFinished,
                renderInRootScaffold = true
            ) {
                CompositionLocalProvider(LocalInOverlaySheet provides true) {
                    SurfaceContentColorBridge(content)
                }
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            var isMounted by remember { mutableStateOf(visible) }
            val transitionState = remember { MutableTransitionState(false) }
            TrackOverlayPresence(visible = visible || isMounted)

            LaunchedEffect(visible) {
                if (visible) {
                    isMounted = true
                    transitionState.targetState = true
                } else if (isMounted) {
                    transitionState.targetState = false
                }
            }

            LaunchedEffect(visible, isMounted, transitionState.isIdle, transitionState.currentState) {
                if (!visible && isMounted && transitionState.isIdle && !transitionState.currentState) {
                    isMounted = false
                    onDismissFinished()
                }
            }

            if (isMounted) {
                BasicAlertDialog(onDismissRequest = onDismissRequest) {
                    AnimatedVisibility(
                        visibleState = transitionState,
                        enter = fadeIn() + scaleIn(initialScale = 0.94f),
                        exit = fadeOut() + scaleOut(targetScale = 0.94f),
                    ) {
                        Surface(
                            modifier = modifier.fillMaxWidth(),
                            shape = AlertDialogDefaults.shape,
                            color = AlertDialogDefaults.containerColor,
                            tonalElevation = AlertDialogDefaults.TonalElevation,
                        ) {
                            CompositionLocalProvider(LocalInOverlaySheet provides true) {
                                SurfaceContentColorBridge(content)
                            }
                        }
                    }
                }
            }
        }
    }
}
