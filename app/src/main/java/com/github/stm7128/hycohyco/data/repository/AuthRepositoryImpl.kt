package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.util.clearWebLoginCookies
import com.github.stm7128.hycohyco.data.api.NicoAuthApiClient
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * ニコニコアカウント認証リポジトリの実装クラス
 */
class AuthRepositoryImpl(
    private val authApiClient: NicoAuthApiClient,
    private val authPreferencesDataSource: AuthPreferencesDataSource,
    private val sessionTracker: AccountSessionTracker? = null,
) : AuthRepository {

    override val userSession: Flow<UserSession> = authPreferencesDataSource.userSession

    init {
        sessionTracker?.bindSessionFlow(userSession)
    }

    override suspend fun importSessionCookie(cookieValue: String): Result<UserSession> {
        val fullCookie = normalizeSessionCookie(cookieValue)
            ?: return Result.failure(IllegalArgumentException("有効な user_session Cookie を入力してください"))
        val profileResult = authApiClient.fetchMe(fullCookie)
        if (profileResult.isFailure) {
            return Result.failure(profileResult.exceptionOrNull() ?: Exception("セッションの検証に失敗しました"))
        }

        val profile = profileResult.getOrThrow()
        val session = UserSession(
            userId = profile.userId,
            nickname = profile.nickname,
            iconUrl = profile.iconUrl,
            isPremium = profile.isPremium,
            userSessionCookie = fullCookie
        )
        return persist(session).also { result ->
            if (result.isSuccess) {
                sessionTracker?.markExplicitSessionTransition()
            }
        }
    }

    override suspend fun refreshProfile(): Result<UserSession> {
        val current = authPreferencesDataSource.userSession.first()
        if (current.userSessionCookie.isBlank()) {
            return Result.failure(IllegalStateException("ログインしていません"))
        }

        val profileResult = authApiClient.fetchMe(current.userSessionCookie)
        if (profileResult.isFailure) {
            return Result.failure(profileResult.exceptionOrNull() ?: Exception("プロフィール更新失敗"))
        }

        val profile = profileResult.getOrThrow()
        val updated = current.copy(
            userId = profile.userId,
            nickname = profile.nickname,
            iconUrl = profile.iconUrl,
            isPremium = profile.isPremium
        )
        return persist(updated)
    }

    override suspend fun logout() {
        authPreferencesDataSource.clearSession()
        sessionTracker?.markExplicitSessionTransition()
        withContext(Dispatchers.Main.immediate) { clearWebLoginCookies() }
    }

    private suspend fun persist(session: UserSession): Result<UserSession> = try {
        authPreferencesDataSource.saveSession(session)
        Result.success(session)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        Result.failure(IllegalStateException("ログイン情報を保存できませんでした"))
    }
}
