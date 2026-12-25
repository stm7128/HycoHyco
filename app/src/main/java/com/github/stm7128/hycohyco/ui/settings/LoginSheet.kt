package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSecureWindowEffect
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private enum class LoginMode {
    WEB_LOGIN,
    COOKIE_IMPORT
}

/** 例外メッセージの生出力による Cookie 等の漏えいを防ぐため固定文言へ変換する。 */
internal fun resolveLoginErrorMessage(error: Throwable): String = when (error) {
    is IllegalArgumentException -> "有効な user_session Cookie を入力してください"
    is NicoApiException -> when (error.statusCode) {
        401, 403 -> "Cookie が無効または期限切れです（HTTP ${error.statusCode}）"
        429 -> "リクエストが制限されています。しばらく待ってから再試行してください"
        else -> "ログインセッションの検証に失敗しました（HTTP ${error.statusCode}）"
    }
    else -> "ログインセッションの取得に失敗しました"
}

/**
 * ニコニコログイン用ボトムシート（常駐 `visible` 契約）。
 * 公式ログイン画面 (WebView) による自動セッション取得、および Cookie 直接貼り付けに対応。
 */
@Composable
fun LoginSheet(
    visible: Boolean,
    authRepository: AuthRepository,
    onDismissRequest: () -> Unit,
    onLoginSuccess: (UserSession) -> Unit,
    onDismissFinished: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val colors = HycoTheme.colors
    val currentVisible by rememberUpdatedState(visible)
    val attemptController = remember(scope, authRepository) {
        LoginSheetAttemptController(scope = scope, authRepository = authRepository)
    }

    var mode by remember { mutableStateOf(LoginMode.WEB_LOGIN) }
    var cookieInput by remember { mutableStateOf("") }
    var isCookieVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun clearSensitiveInput() {
        cookieInput = ""
        isCookieVisible = false
    }

    DisposableEffect(visible, attemptController) {
        if (!visible) {
            attemptController.cancelActiveAttempt()
            clearSensitiveInput()
            mode = LoginMode.WEB_LOGIN
            errorMessage = null
            isLoading = false
        }
        onDispose {
            attemptController.cancelActiveAttempt()
            clearSensitiveInput()
        }
    }

    fun processSessionCookie(cookieValue: String) {
        attemptController.submit(
            cookieValue = cookieValue,
            isSheetVisible = { currentVisible },
            onStarted = {
                isLoading = true
                errorMessage = null
            },
            onSuccess = { session ->
                isLoading = false
                clearSensitiveInput()
                onLoginSuccess(session)
                onDismissRequest()
            },
            onFailure = { error ->
                isLoading = false
                errorMessage = resolveLoginErrorMessage(error)
            },
        )
    }

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        modifier = Modifier.fillMaxHeight(0.92f)
    ) {
        HycoSecureWindowEffect(enabled = visible)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    HycoText(
                        text = if (mode == LoginMode.WEB_LOGIN) "ニコニコ公式ログイン" else "Cookie直接貼り付け",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    HycoText(
                        text = if (mode == LoginMode.WEB_LOGIN) {
                            "ログインが完了すると自動でセッションを保存して閉じます"
                        } else {
                            "ブラウザの user_session Cookie を入力してください"
                        },
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant
                    )
                }

                HycoIconButton(onClick = onDismissRequest) {
                    HycoIcon(HycoIcons.Close, contentDescription = "閉じる")
                }
            }

            AnimatedVisibility(visible = errorMessage != null) {
                HycoCard(
                    modifier = Modifier.padding(vertical = 8.dp),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    HycoText(
                        text = errorMessage.orEmpty(),
                        color = colors.error,
                        fontSize = 13.sp
                    )
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        HycoProgressIndicator(color = colors.primary)
                        Spacer(modifier = Modifier.height(12.dp))
                        HycoText(
                            text = "アカウント情報を取得中...",
                            fontSize = 14.sp,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            } else {
                when (mode) {
                    LoginMode.WEB_LOGIN -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            if (visible) {
                                NicoWebLoginView(
                                    onSessionExtracted = { sessionCookie ->
                                        processSessionCookie(sessionCookie)
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            HycoTextButton(onClick = { errorMessage = null; mode = LoginMode.COOKIE_IMPORT }) {
                                HycoIcon(HycoIcons.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                HycoText("Cookie直接貼り付けでログイン", fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }

                    LoginMode.COOKIE_IMPORT -> {
                        Spacer(modifier = Modifier.height(16.dp))
                        HycoTextField(
                            value = cookieInput,
                            onValueChange = { cookieInput = it },
                            label = "user_session=...",
                            placeholder = "user_session_123456_abcdef...",
                            singleLine = true,
                            isObscured = !isCookieVisible,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                            ),
                            trailingIcon = {
                                HycoIconButton(onClick = { isCookieVisible = !isCookieVisible }) {
                                    HycoIcon(
                                        imageVector = if (isCookieVisible) HycoIcons.VisibilityOff else HycoIcons.Visibility,
                                        contentDescription = if (isCookieVisible) "Cookieを隠す" else "Cookieを表示",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                        HycoButton(
                            onClick = {
                                if (cookieInput.isBlank()) {
                                    errorMessage = "Cookie を入力してください"
                                    return@HycoButton
                                }
                                processSessionCookie(cookieInput)
                            },
                            enabled = !isLoading,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            HycoText("Cookie でログイン", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HycoTextButton(
                            onClick = {
                                errorMessage = null
                                clearSensitiveInput()
                                mode = LoginMode.WEB_LOGIN
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            HycoIcon(HycoIcons.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            HycoText("Webログイン画面に戻る", fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
