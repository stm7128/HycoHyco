package com.github.stm7128.hycohyco.domain.session

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.api.NicoCloudApiClient
import com.github.stm7128.hycohyco.data.api.NicoInteractionApiClient
import com.github.stm7128.hycohyco.data.api.NicoMylistMutationApiClient
import com.github.stm7128.hycohyco.data.api.NicoRecommendApiClient
import com.github.stm7128.hycohyco.data.api.NicoTagApiClient
import com.github.stm7128.hycohyco.data.api.NicoUserApiClient
import com.github.stm7128.hycohyco.data.api.NicoWatchApiClient
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.SessionCipher
import com.github.stm7128.hycohyco.data.local.SessionJsonCodec
import com.github.stm7128.hycohyco.data.repository.CloudLibraryRepositoryImpl
import com.github.stm7128.hycohyco.data.repository.InteractionRepositoryImpl
import com.github.stm7128.hycohyco.data.repository.VideoRepositoryImpl
import com.github.stm7128.hycohyco.domain.model.TagMutationOperation
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoTag
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

@OptIn(ExperimentalCoroutinesApi::class)
class AccountSessionRepositoryGuardTest {

    @Test
    fun `AccountSessionTrackerは切替と再ログインで世代を進めプロフィール更新のみでは進めない`() = runTest {
        val sessionFlow = MutableStateFlow(session(100L, "cookie_a1"))
        val tracker = AccountSessionTracker()
        val collectorScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        tracker.bindSessionFlow(sessionFlow, collectorScope)

        val genA1 = tracker.currentState.generation
        assertTrue(genA1 > 0L)

        // 同一アカウントのプロフィール表示名更新では世代を維持
        sessionFlow.value = session(100L, "cookie_a1").copy(nickname = "改名A")
        assertEquals(genA1, tracker.currentState.generation)

        // ログアウト -> 別アカウント B -> 再び A へ切替
        sessionFlow.value = UserSession()
        val genGuest = tracker.currentState.generation
        assertTrue(genGuest > genA1)

        sessionFlow.value = session(200L, "cookie_b")
        val genB = tracker.currentState.generation
        assertTrue(genB > genGuest)

        sessionFlow.value = session(100L, "cookie_a2")
        val genA2 = tracker.currentState.generation
        assertTrue(genA2 > genB)

        // 同一 Cookie 明示再ログインも世代を更新
        tracker.markExplicitSessionTransition()
        assertTrue(tracker.currentState.generation > genA2)
    }

    @Test
    fun `送信前に別アカウントへ切り替わった変更やおすすめ取得はHTTP送信せず中止する`() = runTest {
        val authDataSource = createAuthDataSource()
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(
                authDataSource.userSession,
                CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
            )
        }
        authDataSource.saveSession(session(100L, "cookie_a"))
        val guardA = tracker.currentGuard()

        val recordedRequests = mutableListOf<Request>()
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    recordedRequests += chain.request()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("""{"meta":{"status":200}}""".toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }
        }

        // 実行直前にアカウント B へ交代
        authDataSource.saveSession(session(200L, "cookie_b"))

        val cloudRepo = CloudLibraryRepositoryImpl(
            cloudApiClient = NicoCloudApiClient(client),
            userApiClient = NicoUserApiClient(client),
            authPreferencesDataSource = authDataSource,
            mylistMutationApiClient = NicoMylistMutationApiClient(client),
            sessionTracker = tracker,
        )
        val interactionRepo = InteractionRepositoryImpl(
            interactionApiClient = NicoInteractionApiClient(client),
            authPreferencesDataSource = authDataSource,
            sessionTracker = tracker,
        )
        val videoRepo = VideoRepositoryImpl(
            apiClient = NicoWatchApiClient(client),
            authPreferencesDataSource = authDataSource,
            recommendApiClient = NicoRecommendApiClient(client),
            tagApiClient = NicoTagApiClient(client),
            sessionTracker = tracker,
        )

        val addRes = cloudRepo.addMylistItem(10L, "sm9", expectedSession = guardA)
        val likeRes = interactionRepo.likeVideo("sm9", expectedSession = guardA)
        val recRes = videoRepo.getHomeRecommendFeed(expectedSession = guardA)

        assertTrue(addRes.exceptionOrNull() is SessionMismatchException)
        assertTrue(likeRes.exceptionOrNull() is SessionMismatchException)
        assertTrue(recRes.exceptionOrNull() is SessionMismatchException)
        assertTrue(recordedRequests.isEmpty())
        client.close()
    }

    @Test
    fun `コメント投稿キー取得後とバッチタグ編集中のアカウント交代で後続送信を中止する`() = runTest {
        val authDataSource = createAuthDataSource()
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(
                authDataSource.userSession,
                CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)),
            )
        }
        authDataSource.saveSession(session(100L, "cookie_a"))
        val guardA = tracker.currentGuard()

        val recorded = mutableListOf<Pair<String, String>>()
        lateinit var onFirstRequestSent: () -> Unit
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val req = chain.request()
                    val url = req.url.toString()
                    val cookie = req.header("Cookie").orEmpty()
                    recorded += url to cookie
                    // 1回目の通信（postkey 取得 / タグ1件目）の応答生成時に別アカウントへ切替
                    if (recorded.size == 1 || url.contains("tags")) {
                        onFirstRequestSent()
                    }
                    val body = when {
                        url.contains("postkey") -> """{"meta":{"status":200},"data":{"postKey":"pk_1"}}"""
                        else -> """{"data":{"tags":[{"name":"tag1"}]}}"""
                    }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            }
        }

        val interactionRepo = InteractionRepositoryImpl(
            interactionApiClient = NicoInteractionApiClient(client),
            authPreferencesDataSource = authDataSource,
            sessionTracker = tracker,
        )
        var switched = false
        onFirstRequestSent = {
            if (!switched) {
                switched = true
                kotlinx.coroutines.runBlocking { authDataSource.saveSession(session(200L, "cookie_b")) }
            }
        }
        val postResult = interactionRepo.postComment(
            videoId = "sm9",
            threadId = 1L,
            serverUrl = "https://public.nvcomment.nicovideo.jp",
            body = "テスト",
            commands = emptyList(),
            vposMs = 0L,
            expectedSession = guardA,
        )
        assertTrue(postResult.exceptionOrNull() is SessionMismatchException)
        assertEquals(1, recorded.size)
        assertFalse(recorded.any { it.second.contains("cookie_b") })

        // タグバッチ編集でも1件目後に B へ切替えたら2件目を送信しない
        recorded.clear()
        switched = false
        authDataSource.saveSession(session(100L, "cookie_a"))
        val tagGuardA = tracker.currentGuard()
        val videoRepo = VideoRepositoryImpl(
            apiClient = NicoWatchApiClient(client),
            authPreferencesDataSource = authDataSource,
            tagApiClient = NicoTagApiClient(client),
            sessionTracker = tracker,
        )
        val batchRes = videoRepo.executeVideoTagOperations(
            videoId = "sm9",
            operations = listOf(TagMutationOperation.Add("tag1"), TagMutationOperation.Add("tag2")),
            initialTags = listOf(VideoTag("既存")),
            tagEditKey = "edit-key-1",
            expectedSession = tagGuardA,
        ).getOrThrow()

        assertEquals(1, batchRes.completedCount)
        assertTrue(batchRes.failureMessage != null)
        assertEquals(1, recorded.size)
        assertTrue(recorded.single().second.contains("cookie_a"))
        client.close()
    }

    private fun session(userId: Long, cookie: String) = UserSession(
        userId = userId,
        nickname = "User$userId",
        userSessionCookie = "user_session=$cookie",
    )

    private fun createAuthDataSource(): AuthPreferencesDataSource {
        val store = object : DataStore<Preferences> {
            private val state = MutableStateFlow(emptyPreferences())
            override val data: Flow<Preferences> = state
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                val next = transform(state.value)
                state.value = next
                return next
            }
        }
        val cipher = object : SessionCipher {
            override fun encrypt(session: UserSession): String =
                Base64.getEncoder().encodeToString(SessionJsonCodec.encode(session))

            override fun decrypt(encoded: String): UserSession =
                SessionJsonCodec.decode(Base64.getDecoder().decode(encoded))
        }
        return AuthPreferencesDataSource(store, cipher)
    }
}
