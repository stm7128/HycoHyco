package com.github.stm7128.hycohyco.domain.session

import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 通信・変更操作の開始時点における期待セッション識別情報。
 *
 * 実際の HTTP 送信直前に現在の認証セッションと一致するかを検証するために使用する。
 */
data class SessionRequestGuard(
    val userId: Long = 0L,
    val sessionCookie: String = "",
    val generation: Long = 0L,
) {
    /** ログイン済みセッションのガードか否か。 */
    val isLoggedIn: Boolean get() = sessionCookie.isNotBlank() && userId > 0L

    /** 現在の [UserSession] および [currentGeneration] が開始時と一致するか判定する。 */
    fun matches(current: UserSession, currentGeneration: Long? = null): Boolean {
        if (currentGeneration != null && generation != currentGeneration) return false
        return if (isLoggedIn) {
            current.isLoggedIn &&
                current.userId == userId &&
                current.formattedCookieHeader == sessionCookie
        } else {
            !current.isLoggedIn
        }
    }
}

/**
 * セッション切り替え（ログアウト・アカウント変更・再ログイン）により未送信操作を中止した際の例外。
 */
class SessionMismatchException(
    message: String = "アカウントセッションが変更されたため操作を中止しました",
) : IllegalStateException(message)

/**
 * 全 ViewModel・Repository で共有する現在のアカウントセッション状態と世代番号。
 */
data class AccountSessionState(
    val generation: Long = 0L,
    val session: UserSession = UserSession(),
) {
    fun toGuard(): SessionRequestGuard = SessionRequestGuard(
        userId = session.userId,
        sessionCookie = session.formattedCookieHeader,
        generation = generation,
    )

    fun matches(guard: SessionRequestGuard): Boolean = guard.matches(session, generation)
}

/**
 * アカウント切り替え・ログアウト・同一ユーザー再ログインを監視し、単調増加するセッション世代を発行する。
 */
class AccountSessionTracker(
    authRepository: AuthRepository? = null,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
) {
    private val stateLock = Any()
    private val bound = AtomicBoolean(false)
    private val explicitTransitionPending = AtomicBoolean(false)
    private var lastObservedIdentity: String? = null

    private val _state = MutableStateFlow(AccountSessionState())
    val state: StateFlow<AccountSessionState> = _state.asStateFlow()

    private val _explicitTransitionCount = MutableStateFlow(0L)

    /** 明示的なログイン・ログアウト・再ログインの実行回数（起動時の初回読込と区別する用途）。 */
    val explicitTransitionCount: StateFlow<Long> = _explicitTransitionCount.asStateFlow()

    val currentState: AccountSessionState get() = _state.value

    init {
        if (authRepository != null) {
            bindSessionFlow(authRepository.userSession, scope)
        }
    }

    /** 認証セッション Flow を 1 度だけ購読して世代管理と同期する。 */
    fun bindSessionFlow(
        sessionFlow: kotlinx.coroutines.flow.Flow<UserSession>,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    ) {
        if (!bound.compareAndSet(false, true)) return
        sessionFlow
            .onEach(::onSessionObserved)
            .launchIn(scope)
    }

    /** 明示的なログイン／ログアウト境界（同一 ID・Cookie での再ログイン含む）で世代を更新する。 */
    fun markExplicitSessionTransition() {
        synchronized(stateLock) {
            explicitTransitionPending.set(true)
            _explicitTransitionCount.update { it + 1L }
            _state.update { current ->
                current.copy(generation = current.generation + 1L)
            }
        }
    }

    /** 現在の操作開始時点ガードを取得する。 */
    fun currentGuard(): SessionRequestGuard = _state.value.toGuard()

    /** 指定ガードが現在のセッション・世代と一致するか判定する。 */
    fun matches(guard: SessionRequestGuard): Boolean = _state.value.matches(guard)

    private fun onSessionObserved(session: UserSession) {
        synchronized(stateLock) {
            val identity = session.identityKey()
            val prevIdentity = lastObservedIdentity
            val explicitPending = explicitTransitionPending.getAndSet(false)
            lastObservedIdentity = identity

            _state.update { current ->
                val nextGeneration = when {
                    prevIdentity == null -> {
                        if (session.isLoggedIn && current.generation == 0L) 1L else current.generation
                    }
                    identity != prevIdentity -> current.generation + 1L
                    explicitPending -> current.generation
                    else -> current.generation
                }
                AccountSessionState(generation = nextGeneration, session = session)
            }
        }
    }

    private fun UserSession.identityKey(): String =
        if (isLoggedIn) "$userId:${formattedCookieHeader}" else ""
}
