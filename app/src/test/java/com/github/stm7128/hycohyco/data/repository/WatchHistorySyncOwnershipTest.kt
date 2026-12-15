package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchHistorySyncOwnershipTest {
    @Test
    fun `旧実行と旧世代の停止要求は現在の同期を止めない`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(
                MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "cookieA")),
                CoroutineScope(backgroundScope.coroutineContext + dispatcher),
            )
        }
        val gate = CompletableDeferred<Unit>()
        val engine = MockEngine {
            gate.await()
            respond("", HttpStatusCode.OK)
        }
        HttpClient(engine).use { http ->
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = InMemoryWatchHistorySyncStorage(),
                libraryRepository = CountingSyncLibraryRepo(),
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(),
                ioDispatcher = dispatcher,
            )
            val job = async(dispatcher) { repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC) }
            val progress = repo.syncProgress.value
            assertTrue(progress.isRunning)
            assertNotNull(progress.runId)
            repo.cancelSync(progress.runId!! - 1)
            repo.cancelSessionSync(tracker.currentGuard().generation - 1)
            repo.cancelAutoSync(tracker.currentGuard().generation)
            assertTrue(job.isActive)
            repo.cancelSync(progress.runId)
            job.join()
            assertTrue(job.isCancelled)
            assertFalse(repo.syncProgress.value.isRunning)
        }
    }
}
