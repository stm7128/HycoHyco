package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * [LoginSheet] のログイン試行ライフサイクルを制御するコントローラ。
 * 離脱・再認証・連続送信時に古い試行をキャンセルし、遅延完了した応答が UI 状態やコールバックを上書きしないようにする。
 */
internal class LoginSheetAttemptController(
    private val scope: CoroutineScope,
    private val authRepository: AuthRepository,
) {
    private var activeJob: Job? = null
    private var activeAttemptId: Long = 0L

    /** 進行中の認証試行をキャンセルし、以降の遅延応答を無効化する。 */
    fun cancelActiveAttempt() {
        activeAttemptId += 1L
        activeJob?.cancel()
        activeJob = null
    }

    /** 新しいセッション Cookie 検証を開始する。前の試行は直ちにキャンセル・無効化する。 */
    fun submit(
        cookieValue: String,
        isSheetVisible: () -> Boolean,
        onStarted: () -> Unit,
        onSuccess: (UserSession) -> Unit,
        onFailure: (Throwable) -> Unit,
    ): Long? {
        if (!isSheetVisible()) return null
        val attemptId = ++activeAttemptId
        activeJob?.cancel()
        onStarted()
        activeJob = scope.launch {
            val result = try {
                authRepository.importSessionCookie(cookieValue)
            } catch (cancelled: CancellationException) {
                throw cancelled
            }
            if (attemptId != activeAttemptId || !isSheetVisible()) return@launch
            activeJob = null
            result.onSuccess { session ->
                onSuccess(session)
            }.onFailure { error ->
                if (error is CancellationException) throw error
                onFailure(error)
            }
        }
        return attemptId
    }
}
