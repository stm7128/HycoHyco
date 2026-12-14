package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.repository.CloudCollectionReader
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CloudRateLimitTrackerF4Test {

    @Test
    fun `親一覧と単独詳細と投稿者内と所有確認で429待機を共有し期限前後と世代分離を守る`() = runTest {
        var nowMs = 10_000L
        val tracker = CloudRateLimitTracker(clockMs = { nowMs }, defaultCooldownSeconds = 60L)
        val sent = mutableListOf<String>()
        var failOwnedListWith429 = true
        var failPublicWith429 = true

        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    val path = request.url.encodedPath
                    sent += path
                    when {
                        path == "/v1/users/me/mylists" && failOwnedListWith429 -> respond(
                            content = "{}",
                            status = HttpStatusCode.TooManyRequests,
                            headers = headersOf(HttpHeaders.RetryAfter to listOf("20"), HttpHeaders.ContentType to listOf("application/json")),
                        )
                        path == "/v1/users/me/mylists" -> respond(
                            content = """{"meta":{"status":200},"data":{"totalCount":0,"hasNext":false,"mylists":[]}}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                        path == "/v1/users/me/mylists/24" -> respond("{}", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                        path == "/v2/mylists/24" && failPublicWith429 -> respond(
                            content = "{}",
                            status = HttpStatusCode.TooManyRequests,
                            headers = headersOf(HttpHeaders.RetryAfter to listOf("15"), HttpHeaders.ContentType to listOf("application/json")),
                        )
                        path == "/v2/mylists/24" -> respond(
                            content = """{"meta":{"status":200},"data":{"mylist":{"id":24,"name":"P","isPublic":true,"totalItemCount":0,"hasNext":false,"items":[]}}}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                        path == "/v1/series/50" -> respond(
                            content = """{"meta":{"status":200},"data":{"detail":{"id":50,"title":"S"},"totalCount":0,"items":[]}}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                        else -> error("unexpected: $path")
                    }
                }
            }
        }

        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val sessionTracker = AccountSessionTracker(
            AuthRepository::class.java.let { cls ->
                cls.cast(Proxy.newProxyInstance(cls.classLoader, arrayOf(cls)) { _, m, _ ->
                    if (m.name == "getUserSession") sessionFlow else error(m.name)
                })!!
            },
            CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
        )
        val gen1 = sessionTracker.state.value.generation
        val cloudApi = NicoCloudApiClient(client, tracker)
        val pageApi = NicoCollectionPageApi(client, tracker)
        val reader = CloudCollectionReader(pageApi, null, sessionTracker)

        // 1. 親一覧で 429 (Retry-After=20s -> until 30_000ms)
        val listErr = cloudApi.fetchMylists("user_session=A", sessionGeneration = gen1).exceptionOrNull() as NicoApiException
        assertEquals(429, listErr.statusCode)
        assertEquals(1, sent.size)

        // 2. 期限直前(29_999ms): 同じ親一覧系統の所有確認(UNKNOWN_OWNER)でも送信 0 件で 429 を返す
        nowMs = 29_999L
        val unknownErr = reader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.UNKNOWN_OWNER), expectedSession = sessionTracker.currentGuard()).exceptionOrNull() as NicoApiException
        assertEquals(429, unknownErr.statusCode)
        assertEquals(listOf("/v1/users/me/mylists", "/v1/users/me/mylists/24"), sent)

        // 3. 無関係な API 系統 (シリーズ) は巻き込まれず送信できる
        val seriesOk = reader.load(VideoCollectionTarget.Series(50L), expectedSession = sessionTracker.currentGuard())
        assertTrue(seriesOk.isSuccess)

        // 4. 公開マイリストで 429 (15s) -> 投稿者内と単独の同系統で送信 0 件
        val pubErr = reader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.PUBLIC), expectedSession = sessionTracker.currentGuard()).exceptionOrNull() as NicoApiException
        assertEquals(429, pubErr.statusCode)
        val countBeforeBlocked = sent.size
        val pubBlocked = reader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.PUBLIC), expectedSession = sessionTracker.currentGuard()).exceptionOrNull() as NicoApiException
        assertEquals(429, pubBlocked.statusCode)
        assertEquals(countBeforeBlocked, sent.size)

        // 5. 別セッション世代では巻き込まない
        sessionFlow.value = UserSession(userId = 2L, userSessionCookie = "user_session=B")
        val gen2 = sessionTracker.state.value.generation
        failOwnedListWith429 = false
        assertTrue(cloudApi.fetchMylists("user_session=B", sessionGeneration = gen2).isSuccess)

        // 6. 期限到達時は gen1 でも送信許可
        nowMs = 45_000L
        failPublicWith429 = false
        assertTrue(reader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.PUBLIC), expectedSession = sessionTracker.currentGuard()).isSuccess)
    }

    @Test
    fun `遅い応答で既存のより長い429待機期限を短縮しない`() {
        var nowMs = 1_000L
        val tracker = CloudRateLimitTracker(clockMs = { nowMs }, defaultCooldownSeconds = 60L)
        tracker.recordRateLimit(1L, CloudRateLimitGroup.WATCH_LATER, retryAfterSeconds = 60L) // until 61_000
        nowMs = 5_000L
        tracker.recordRateLimit(1L, CloudRateLimitGroup.WATCH_LATER, retryAfterSeconds = 10L) // candidate 15_000 < 61_000
        val err = runCatching { tracker.checkAllowed(1L, CloudRateLimitGroup.WATCH_LATER) }.exceptionOrNull() as NicoApiException
        assertEquals(56L, err.retryAfterSeconds)
    }
}
