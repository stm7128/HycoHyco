package com.github.stm7128.hycohyco.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.api.NicoAuthApiClient
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.SessionCipher
import com.github.stm7128.hycohyco.data.local.SessionJsonCodec
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionMismatchException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthRepositoryConcurrencyTest {

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private class PlainEnvelopeCipher : SessionCipher {
        override fun encrypt(session: UserSession): String =
            SessionJsonCodec.packEnvelope(byteArrayOf(1, 2, 3, 4), SessionJsonCodec.encode(session))

        override fun decrypt(encoded: String): UserSession =
            SessionJsonCodec.decode(SessionJsonCodec.unpackEnvelope(encoded).second)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun usersMeJson(id: Long, nickname: String): String =
        """{"meta":{"status":200},"data":{"user":{"id":$id,"nickname":"$nickname","isPremium":false}}}"""

    private fun createRepository(
        engine: MockEngine,
        tracker: AccountSessionTracker? = null,
    ): Pair<AuthRepositoryImpl, AuthPreferencesDataSource> {
        val dataSource = AuthPreferencesDataSource(InMemoryPreferencesDataStore(), PlainEnvelopeCipher())
        val repo = AuthRepositoryImpl(
            authApiClient = NicoAuthApiClient(HttpClient(engine)),
            authPreferencesDataSource = dataSource,
            sessionTracker = tracker,
            clearWebCookies = {},
        )
        return repo to dataSource
    }

    @Test
    fun `古い認証応答が新しい認証完了後に返っても新セッションを上書きしない`() = runBlocking {
        val gateA = CompletableDeferred<Unit>()
        val startedA = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            val cookie = request.headers[HttpHeaders.Cookie].orEmpty()
            val body = if (cookie.contains("cookieA")) {
                startedA.complete(Unit)
                gateA.await()
                usersMeJson(100L, "userA")
            } else {
                usersMeJson(200L, "userB")
            }
            respond(
                content = body,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val (repo, dataSource) = createRepository(engine)

        val jobA = async { repo.importSessionCookie("user_session=cookieA") }
        startedA.await()
        val resultB = repo.importSessionCookie("user_session=cookieB")
        assertTrue(resultB.isSuccess)
        assertEquals(200L, dataSource.userSession.first().userId)

        gateA.complete(Unit)
        val resultA = jobA.await()
        assertTrue(resultA.isFailure)
        assertTrue(resultA.exceptionOrNull() is SessionMismatchException)
        assertEquals(200L, dataSource.userSession.first().userId)
        assertEquals("userB", dataSource.userSession.first().nickname)
    }

    @Test
    fun `アカウント切替後に旧プロフィール応答が返っても新セッションを上書きしない`() = runBlocking {
        val importStarted = CompletableDeferred<Unit>()
        val importGate = CompletableDeferred<Unit>()
        val refreshStarted = CompletableDeferred<Unit>()
        val refreshGate = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            val cookie = request.headers[HttpHeaders.Cookie].orEmpty()
            val body = if (cookie.contains("cookieA")) {
                refreshStarted.complete(Unit)
                refreshGate.await()
                usersMeJson(100L, "oldA")
            } else {
                importStarted.complete(Unit)
                importGate.await()
                usersMeJson(200L, "userB")
            }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }
        val (repo, dataSource) = createRepository(engine)
        dataSource.saveSession(UserSession(userId = 100L, nickname = "userA", userSessionCookie = "user_session=cookieA"))

        // B の認証と A の更新が同じ操作世代になる順序を固定する。
        val login = async { repo.importSessionCookie("user_session=cookieB") }
        importStarted.await()
        val refresh = async { repo.refreshProfile() }
        refreshStarted.await()
        importGate.complete(Unit)
        assertTrue(login.await().isSuccess)
        refreshGate.complete(Unit)

        val result = refresh.await()
        assertTrue(result.exceptionOrNull() is SessionMismatchException)
        assertEquals(200L, dataSource.userSession.first().userId)
        assertEquals("userB", dataSource.userSession.first().nickname)
    }

    @Test
    fun `ログアウト後に遅延完了した認証処理とプロフィール更新は保存しない`() = runBlocking {
        val gateImport = CompletableDeferred<Unit>()
        val startedImport = CompletableDeferred<Unit>()
        val gateRefresh = CompletableDeferred<Unit>()
        val startedRefresh = CompletableDeferred<Unit>()
        val engine = MockEngine { request ->
            val cookie = request.headers[HttpHeaders.Cookie].orEmpty()
            val body = when {
                cookie.contains("cookieOld") -> {
                    startedImport.complete(Unit)
                    gateImport.await()
                    usersMeJson(10L, "oldUser")
                }
                cookie.contains("cookieRefresh") -> {
                    startedRefresh.complete(Unit)
                    gateRefresh.await()
                    usersMeJson(20L, "refreshedUser")
                }
                else -> usersMeJson(20L, "initialUser")
            }
            respond(
                content = body,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val (repo, dataSource) = createRepository(engine)

        // 1. import 中に logout
        val importJob = async { repo.importSessionCookie("user_session=cookieOld") }
        startedImport.await()
        repo.logout()
        gateImport.complete(Unit)
        val importResult = importJob.await()
        assertTrue(importResult.exceptionOrNull() is SessionMismatchException)
        assertFalse(dataSource.userSession.first().isLoggedIn)

        // 2. refreshProfile 中に logout
        dataSource.saveSession(UserSession(userId = 20L, nickname = "initialUser", userSessionCookie = "user_session=cookieRefresh"))
        val refreshJob = async { repo.refreshProfile() }
        startedRefresh.await()
        repo.logout()
        gateRefresh.complete(Unit)
        val refreshResult = refreshJob.await()
        assertTrue(refreshResult.exceptionOrNull() is SessionMismatchException)
        assertFalse(dataSource.userSession.first().isLoggedIn)
    }

    @Test
    fun `認証処理がキャンセルされた場合は例外を再送出し永続化しない`() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val engine = MockEngine {
            started.complete(Unit)
            gate.await()
            respond(
                content = usersMeJson(55L, "cancelledUser"),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val (repo, dataSource) = createRepository(engine)

        val job = async { repo.importSessionCookie("user_session=cookieCancel") }
        started.await()
        job.cancel(CancellationException("離脱"))
        gate.complete(Unit)
        assertTrue(job.isCancelled)
        assertFalse(dataSource.userSession.first().isLoggedIn)
    }
}
