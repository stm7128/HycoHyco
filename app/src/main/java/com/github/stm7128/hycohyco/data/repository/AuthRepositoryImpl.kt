package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.util.clearWebLoginCookies
import com.github.stm7128.hycohyco.data.api.NicoAuthApiClient
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionMismatchException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * ニコニコアカウント認証リポジトリの実装クラス。
 * 認証操作の世代番号とロックで、古いログイン・プロフィール更新が新しいセッションやログアウト状態を上書きするのを防ぐ。
 */
class AuthRepositoryImpl(
    private val authApiClient: NicoAuthApiClient,
    private val authPreferencesDataSource: AuthPreferencesDataSource,
    private val sessionTracker: AccountSessionTracker? = null,
    private val clearWebCookies: () -> Unit = ::clearWebLoginCookies,
) : AuthRepository {

    private val authOperationEpoch = AtomicLong(0L)
    private val stateMutex = Mutex()

    override val userSession: Flow<UserSession> = authPreferencesDataSource.userSession

    init {
        sessionTracker?.bindSessionFlow(userSession)
    }

    override suspend fun importSessionCookie(cookieValue: String): Result<UserSession> {
        val fullCookie = normalizeSessionCookie(cookieValue)
            ?: return Result.failure(IllegalArgumentException("有効な user_session Cookie を入力してください"))
        val epoch = authOperationEpoch.incrementAndGet()
        val profileResult = authApiClient.fetchMe(fullCookie)
        currentCoroutineContext().ensureActive()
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
        return stateMutex.withLock {
            currentCoroutineContext().ensureActive()
            if (authOperationEpoch.get() != epoch) {
                return@withLock Result.failure(SessionMismatchException("別の認証操作が開始されたため保存を中止しました"))
            }
            persist(session).also { result ->
                if (result.isSuccess) {
                    sessionTracker?.markExplicitSessionTransition()
                }
            }
        }
    }

    override suspend fun refreshProfile(): Result<UserSession> {
        val epoch = authOperationEpoch.get()
        val current = authPreferencesDataSource.userSession.first()
        if (current.userSessionCookie.isBlank()) {
            return Result.failure(IllegalStateException("ログインしていません"))
        }

        val profileResult = authApiClient.fetchMe(current.userSessionCookie)
        currentCoroutineContext().ensureActive()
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
        return stateMutex.withLock {
            currentCoroutineContext().ensureActive()
            if (authOperationEpoch.get() != epoch) {
                return@withLock Result.failure(SessionMismatchException("アカウントセッションが変更されたため更新を中止しました"))
            }
            val latest = authPreferencesDataSource.userSession.first()
            if (latest.userSessionCookie != current.userSessionCookie || latest.userId != current.userId) {
                return@withLock Result.failure(SessionMismatchException("アカウントセッションが変更されたため更新を中止しました"))
            }
            persist(updated)
        }
    }

    override suspend fun logout() {
        authOperationEpoch.incrementAndGet()
        stateMutex.withLock {
            authPreferencesDataSource.clearSession()
            sessionTracker?.markExplicitSessionTransition()
        }
        withContext(Dispatchers.Main.immediate) { clearWebCookies() }
    }

    private suspend fun persist(session: UserSession): Result<UserSession> = try {
        currentCoroutineContext().ensureActive()
        authPreferencesDataSource.saveSession(session)
        Result.success(session)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        Result.failure(IllegalStateException("ログイン情報を保存できませんでした"))
    }
}
