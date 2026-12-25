package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoginSheetAttemptControllerTest {

    private class FakeAuthRepository(
        private val handler: suspend (String) -> Result<UserSession>,
    ) : AuthRepository {
        override val userSession: Flow<UserSession> = MutableStateFlow(UserSession())
        override suspend fun importSessionCookie(cookieValue: String): Result<UserSession> = handler(cookieValue)
        override suspend fun refreshProfile(): Result<UserSession> = Result.failure(UnsupportedOperationException())
        override suspend fun logout() {}
    }

    @Test
    fun `離脱時に進行中の認証試行をキャンセルし遅延応答でコールバックを呼ばない`() = runBlocking {
        val gate = CompletableDeferred<Result<UserSession>>()
        var visible = true
        val events = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())
        val controller = LoginSheetAttemptController(scope, FakeAuthRepository { gate.await() })

        controller.submit(
            cookieValue = "user_session=old",
            isSheetVisible = { visible },
            onStarted = { events += "start" },
            onSuccess = { events += "success:${it.userId}" },
            onFailure = { events += "failure" },
        )
        visible = false
        controller.cancelActiveAttempt()
        gate.complete(Result.success(UserSession(userId = 1L, userSessionCookie = "user_session=old")))

        assertEquals(listOf("start"), events)
    }

    @Test
    fun `再認証時に古い試行の結果が新しい試行を上書きしない`() = runBlocking {
        val gateA = CompletableDeferred<Result<UserSession>>()
        val gateB = CompletableDeferred<Result<UserSession>>()
        val events = mutableListOf<String>()
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())
        val controller = LoginSheetAttemptController(
            scope,
            FakeAuthRepository { cookie ->
                if (cookie.contains("A")) gateA.await() else gateB.await()
            },
        )

        controller.submit(
            cookieValue = "user_session=A",
            isSheetVisible = { true },
            onStarted = { events += "startA" },
            onSuccess = { events += "successA" },
            onFailure = { events += "failA" },
        )
        controller.submit(
            cookieValue = "user_session=B",
            isSheetVisible = { true },
            onStarted = { events += "startB" },
            onSuccess = { events += "successB" },
            onFailure = { events += "failB" },
        )

        gateB.complete(Result.success(UserSession(userId = 2L, userSessionCookie = "user_session=B")))
        gateA.complete(Result.failure(IllegalStateException("late A error")))

        assertEquals(listOf("startA", "startB", "successB"), events)
    }

    @Test
    fun `非表示中の送信要求は開始しない`() = runBlocking {
        var called = false
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())
        val controller = LoginSheetAttemptController(
            scope,
            FakeAuthRepository {
                called = true
                Result.success(UserSession(userId = 1L))
            },
        )

        val attemptId = controller.submit(
            cookieValue = "user_session=x",
            isSheetVisible = { false },
            onStarted = { called = true },
            onSuccess = { called = true },
            onFailure = { called = true },
        )

        assertEquals(null, attemptId)
        assertTrue(!called)
    }
}
