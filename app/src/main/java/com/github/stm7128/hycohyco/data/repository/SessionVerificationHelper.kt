package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionMismatchException
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.flow.first

/**
 * 実際の HTTP リクエスト送信直前に現在の認証セッションが期待されたセッションと一致するかを検証する共通ヘルパー。
 */
internal suspend fun resolveVerifiedSessionCookie(
    authPreferencesDataSource: AuthPreferencesDataSource?,
    sessionTracker: AccountSessionTracker?,
    expectedSession: SessionRequestGuard?,
    requireLoggedIn: Boolean = false,
    loginRequiredMessage: String = "ログインが必要です",
): String {
    val currentSession = authPreferencesDataSource?.userSession?.first()
        ?: sessionTracker?.currentState?.session
        ?: UserSession()

    if (expectedSession != null) {
        val currentGeneration = sessionTracker?.currentState?.generation
        if (!expectedSession.matches(currentSession, currentGeneration)) {
            throw SessionMismatchException()
        }
    }

    val cookie = currentSession.formattedCookieHeader
    if (requireLoggedIn && cookie.isBlank()) {
        throw IllegalStateException(loginRequiredMessage)
    }
    return cookie
}
