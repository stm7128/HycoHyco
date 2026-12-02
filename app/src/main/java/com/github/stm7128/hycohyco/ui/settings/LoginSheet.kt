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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextField
import kotlinx.coroutines.launch

private enum class LoginMode {
    WEB_LOGIN,
    COOKIE_IMPORT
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

    var mode by remember { mutableStateOf(LoginMode.WEB_LOGIN) }
    var cookieInput by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(visible) {
        if (!visible) {
            errorMessage = null
            isLoading = false
        }
    }

    fun processSessionCookie(cookieValue: String) {
        isLoading = true
        errorMessage = null
        scope.launch {
            val result = authRepository.importSessionCookie(cookieValue)
            isLoading = false
            result.onSuccess { session ->
                onLoginSuccess(session)
                onDismissRequest()
            }.onFailure { e ->
                errorMessage = "ログインセッションの取得に失敗しました: ${e.localizedMessage}"
            }
        }
    }

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        modifier = Modifier.fillMaxHeight(0.92f)
    ) {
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
                    Text(
                        text = if (mode == LoginMode.WEB_LOGIN) "ニコニコ公式ログイン" else "Cookie直接貼り付け",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        text = if (mode == LoginMode.WEB_LOGIN) {
                            "ログインが完了すると自動でセッションを保存して閉じます"
                        } else {
                            "ブラウザの user_session Cookie を入力してください"
                        },
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant
                    )
                }

                IconButton(onClick = onDismissRequest) {
                    Icon(Icons.Default.Close, contentDescription = "閉じる")
                }
            }

            AnimatedVisibility(visible = errorMessage != null) {
                HycoCard(
                    modifier = Modifier.padding(vertical = 8.dp),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Text(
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
                        Text(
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
                            NicoWebLoginView(
                                onSessionExtracted = { sessionCookie ->
                                    processSessionCookie(sessionCookie)
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            HycoTextButton(onClick = { errorMessage = null; mode = LoginMode.COOKIE_IMPORT }) {
                                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("Cookie直接貼り付けでログイン", fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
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
                            singleLine = false,
                            maxLines = 3,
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
                            Text("Cookie でログイン", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        HycoTextButton(
                            onClick = { errorMessage = null; mode = LoginMode.WEB_LOGIN },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Webログイン画面に戻る", fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
