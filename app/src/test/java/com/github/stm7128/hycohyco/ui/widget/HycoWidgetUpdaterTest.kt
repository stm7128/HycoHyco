package com.github.stm7128.hycohyco.ui.widget

import androidx.media3.common.Player
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext

class HycoWidgetUpdaterTest {

    @Test(timeout = 5_000)
    fun `高速遷移時は途中の状態に上書きされず最終停止状態が配信される`() = runBlocking {
        val stateFlow = MutableStateFlow(PlaybackSnapshot.Empty)
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val published = mutableListOf<PlaybackSnapshot>()

        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val engine = HycoWidgetSyncEngine(
            scope = engineScope,
            snapshotProvider = { stateFlow.value },
            publisher = { snap ->
                published.add(snap)
                if (published.size == 1) {
                    firstStarted.complete(Unit)
                    releaseFirst.await()
                }
                true
            },
        )

        engine.startObserving(stateFlow)
        firstStarted.await()

        val videoA = PlaybackSnapshot.create(true, true, 1, Player.STATE_READY, "動画A", "投稿者A", "sm1")
        val videoB = PlaybackSnapshot.create(true, true, 1, Player.STATE_READY, "動画B", "投稿者B", "sm2")
        stateFlow.value = videoA
        stateFlow.value = videoB
        stateFlow.value = PlaybackSnapshot.Empty

        releaseFirst.complete(Unit)
        assertTrue(engine.requestSyncAndAwait(force = false))

        assertEquals(PlaybackSnapshot.Empty, published.last())
        engineScope.cancel()
    }

    @Test(timeout = 5_000)
    fun `同一スナップショットは重複排除されforce要求時のみ再描画される`() = runBlocking {
        val stateFlow = MutableStateFlow(PlaybackSnapshot.Empty)
        val published = mutableListOf<PlaybackSnapshot>()
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val engine = HycoWidgetSyncEngine(
            scope = engineScope,
            snapshotProvider = { stateFlow.value },
            publisher = { snap ->
                published.add(snap)
                true
            },
        )

        engine.startObserving(stateFlow)
        assertTrue(engine.requestSyncAndAwait(force = false))
        assertEquals(1, published.size)

        // 同一スナップショット・force=false はスキップされる。
        assertTrue(engine.requestSyncAndAwait(force = false))
        assertEquals(1, published.size)

        // 新規配置等の force=true は重複排除をバイパスする。
        assertTrue(engine.requestSyncAndAwait(force = true))
        assertEquals(2, published.size)
        engineScope.cancel()
    }

    @Test(timeout = 5_000)
    fun `一部失敗時は確定せず再送可能でCancellationExceptionは再送出される`() = runBlocking {
        val video = PlaybackSnapshot.create(true, true, 1, Player.STATE_READY, "動画", "投稿者", "sm3")
        val stateFlow = MutableStateFlow(video)
        var shouldFail = true
        var callCount = 0

        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val engine = HycoWidgetSyncEngine(
            scope = engineScope,
            snapshotProvider = { stateFlow.value },
            publisher = {
                callCount++
                !shouldFail
            },
        )

        engine.startObserving(stateFlow)
        assertEquals(1, callCount)

        // 前回失敗しているため lastPublished に確定されず、force=false でも再試行される。
        shouldFail = false
        assertTrue(engine.requestSyncAndAwait(force = false))
        assertEquals(2, callCount)
        assertTrue(engine.requestSyncAndAwait(force = false))
        assertEquals(2, callCount)
        engineScope.cancel()

        // CancellationException が握りつぶされないこと、かつ親スコープ有効時は次回同期でワーカーが再起動すること。
        var caughtCancel = false
        var shouldCancel = true
        var cancelRunCount = 0
        val cancelScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val cancelEngine = HycoWidgetSyncEngine(
            scope = cancelScope,
            snapshotProvider = { stateFlow.value },
            publisher = {
                cancelRunCount++
                if (shouldCancel) {
                    throw CancellationException("キャンセルテスト")
                }
                true
            },
        )
        try {
            cancelEngine.requestSyncAndAwait(force = true)
        } catch (_: CancellationException) {
            caughtCancel = true
        }
        assertTrue(caughtCancel)
        assertEquals(1, cancelRunCount)

        shouldCancel = false
        assertTrue(cancelEngine.requestSyncAndAwait(force = true))
        assertEquals(2, cancelRunCount)
        cancelScope.cancel()
    }

    @Test(timeout = 5_000)
    fun `ワーカー起動前に発行された初回同期要求とフロー通知が消失せず完了する`() = runBlocking {
        val queuedDispatcher = QueuedSyncDispatcher()
        val videoA = PlaybackSnapshot.create(true, true, 1, Player.STATE_READY, "動画A", "投稿者A", "sm11")
        val stateFlow = MutableStateFlow(PlaybackSnapshot.Empty)
        val published = mutableListOf<PlaybackSnapshot>()
        val engineScope = CoroutineScope(SupervisorJob() + queuedDispatcher)
        val engine = HycoWidgetSyncEngine(
            scope = engineScope,
            snapshotProvider = { stateFlow.value },
            publisher = { snap ->
                published.add(snap)
                true
            },
        )

        // ワーカーコルーチンがまだ 1 ステップも動いていない状態で購読開始・状態変化・同期待機を先に発火させる。
        engine.startObserving(stateFlow)
        stateFlow.value = videoA
        val syncDeferred = async(Dispatchers.Unconfined) {
            engine.requestSyncAndAwait(force = true)
        }

        // ここでワーカーのキューを実行したとき、Channel(CONFLATED) 上のトリガーが失われず完了すること。
        queuedDispatcher.runAllPending()
        assertTrue(syncDeferred.isCompleted)
        assertTrue(syncDeferred.await())
        assertEquals(videoA, published.last())
        engineScope.cancel()
    }

    @Test(timeout = 5_000)
    fun `キャンセル発生後に明示同期なしでも後続のStateFlow変化で自動同期が復帰する`() = runBlocking {
        val videoA = PlaybackSnapshot.create(true, true, 1, Player.STATE_READY, "動画A", "投稿者A", "sm21")
        val videoB = PlaybackSnapshot.create(true, true, 1, Player.STATE_READY, "動画B", "投稿者B", "sm22")
        val videoC = PlaybackSnapshot.create(true, true, 1, Player.STATE_READY, "動画C", "投稿者C", "sm23")
        val stateFlow = MutableStateFlow(videoA)
        val published = mutableListOf<PlaybackSnapshot>()
        val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val engine = HycoWidgetSyncEngine(
            scope = engineScope,
            snapshotProvider = { stateFlow.value },
            publisher = { snap ->
                if (snap.videoId == "sm22") {
                    throw CancellationException("切り替え時キャンセル模擬")
                }
                published.add(snap)
                true
            },
        )

        engine.startObserving(stateFlow)
        assertEquals(videoA, published.last())

        // 動画Bでワーカーがキャンセルされた後、明示同期を呼ばず動画CのStateFlow通知だけで復帰すること。
        stateFlow.value = videoB
        stateFlow.value = videoC
        assertEquals(videoC, published.last())
        engineScope.cancel()
    }

    @Test(timeout = 5_000)
    fun `ワーカー起動前に親スコープがキャンセルされても待機中の要求が解放される`() = runBlocking {
        val queuedDispatcher = QueuedSyncDispatcher()
        val stateFlow = MutableStateFlow(PlaybackSnapshot.Empty)
        val engineScope = CoroutineScope(SupervisorJob() + queuedDispatcher)
        val engine = HycoWidgetSyncEngine(
            scope = engineScope,
            snapshotProvider = { stateFlow.value },
            publisher = { true },
        )

        val syncDeferred = async(Dispatchers.Unconfined) {
            engine.requestSyncAndAwait(force = true)
        }
        // ワーカーがキューに入ったまま未実行の状態で親スコープをキャンセルしても、
        // キュー消化時に invokeOnCompletion 経由で待機要求がキャンセル解放されること。
        engineScope.cancel()
        queuedDispatcher.runAllPending()
        assertTrue(syncDeferred.isCompleted)
        assertTrue(syncDeferred.isCancelled)
    }

    @Test(timeout = 10_000)
    fun `並行同期要求が重なってもワーカーは二重起動せずpublisherは常に直列実行される`() = runBlocking {
        repeat(80) { round ->
            val stateFlow = MutableStateFlow(
                PlaybackSnapshot.create(true, true, 1, Player.STATE_READY, "動画$round", "投稿者", "sm$round"),
            )
            val activePublishers = AtomicInteger(0)
            val maxConcurrentPublishers = AtomicInteger(0)
            val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val engine = HycoWidgetSyncEngine(
                scope = engineScope,
                snapshotProvider = { stateFlow.value },
                publisher = {
                    val current = activePublishers.incrementAndGet()
                    maxConcurrentPublishers.accumulateAndGet(current, ::maxOf)
                    try {
                        yield()
                        true
                    } finally {
                        activePublishers.decrementAndGet()
                    }
                },
            )

            val results = (0 until 8).map {
                async(Dispatchers.Default) {
                    engine.requestSyncAndAwait(force = true)
                }
            }.awaitAll()

            assertTrue(results.all { it })
            assertEquals(1, maxConcurrentPublishers.get())
            engineScope.cancel()
        }
    }

    private class QueuedSyncDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            synchronized(queue) {
                queue.addLast(block)
            }
        }

        fun runAllPending() {
            while (true) {
                val next = synchronized(queue) {
                    if (queue.isEmpty()) null else queue.removeFirst()
                } ?: break
                next.run()
            }
        }
    }
}
