package com.github.stm7128.hycohyco.ui.widget

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import com.github.stm7128.hycohyco.player.PlaybackCommandDispatcher
import com.github.stm7128.hycohyco.player.PlaybackSnapshotStore
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 状態配信と強制同期を単一コルーチン上で直列実行し、重複排除・待機を管理する同期エンジン。
 */
internal class HycoWidgetSyncEngine(
    private val scope: CoroutineScope,
    private val snapshotProvider: () -> PlaybackSnapshot,
    private val publisher: suspend (PlaybackSnapshot) -> Boolean,
) {
    private val triggerFlow = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val forceRequested = AtomicBoolean(false)
    private val observerStarted = AtomicBoolean(false)
    private val workerStarted = AtomicBoolean(false)
    private val waiterLock = Any()
    private val pendingWaiters = mutableListOf<CompletableDeferred<Boolean>>()
    private var lastPublishedSnapshot: PlaybackSnapshot? = null

    /** 再生状態フローの監視と直列配信ループを 1 回だけ開始する。 */
    fun startObserving(snapshotFlow: Flow<PlaybackSnapshot>) {
        ensureWorkerStarted()
        if (!observerStarted.compareAndSet(false, true)) return
        snapshotFlow
            .onEach { triggerFlow.tryEmit(Unit) }
            .launchIn(scope)
    }

    /** 現在の最新スナップショットで更新を要求し、完了まで待機する。 */
    suspend fun requestSyncAndAwait(force: Boolean): Boolean {
        ensureWorkerStarted()
        val waiter = CompletableDeferred<Boolean>()
        synchronized(waiterLock) {
            pendingWaiters.add(waiter)
        }
        if (force) {
            forceRequested.set(true)
        }
        triggerFlow.tryEmit(Unit)
        return waiter.await()
    }

    private fun ensureWorkerStarted() {
        if (!workerStarted.compareAndSet(false, true)) return
        scope.launch {
            triggerFlow.collect {
                val waiters = drainWaiters()
                val force = forceRequested.getAndSet(false)
                val latest = snapshotProvider()
                if (!force && latest == lastPublishedSnapshot) {
                    waiters.forEach { it.complete(true) }
                    return@collect
                }
                val succeeded = try {
                    publisher(latest)
                } catch (e: CancellationException) {
                    waiters.forEach { it.cancel(e) }
                    throw e
                } catch (e: Exception) {
                    false
                }
                if (succeeded) {
                    lastPublishedSnapshot = latest
                }
                waiters.forEach { it.complete(succeeded) }
            }
        }
    }

    private fun drainWaiters(): List<CompletableDeferred<Boolean>> =
        synchronized(waiterLock) {
            if (pendingWaiters.isEmpty()) emptyList()
            else pendingWaiters.toList().also { pendingWaiters.clear() }
        }
}

/**
 * ホーム画面プレイヤーウィジェットの単一・直列状態同期ユーティリティ。
 */
object HycoWidgetUpdater {
    private const val TAG = "HycoWidgetUpdater"
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val storeLock = Any()

    @Volatile
    private var observedStore: PlaybackSnapshotStore? = null

    private val syncEngine = HycoWidgetSyncEngine(
        scope = scope,
        snapshotProvider = { observedStore?.snapshot?.value ?: PlaybackSnapshot.Empty },
        publisher = { snapshot -> publishSnapshotToAllWidgets(appContextOrNull, snapshot) },
    )

    @Volatile
    private var appContextOrNull: Context? = null

    /** プロセス起動時に [PlaybackSnapshotStore] の単一購読を開始する。 */
    fun startObserving(context: Context, snapshotStore: PlaybackSnapshotStore) {
        appContextOrNull = context.applicationContext
        synchronized(storeLock) {
            if (observedStore !== snapshotStore) {
                observedStore = snapshotStore
            }
        }
        Log.i(TAG, "ウィジェット再生状態ストアの監視を開始しました")
        syncEngine.startObserving(snapshotStore.snapshot)
    }

    /** 現在状態（必要ならプレイヤー実状態を再取得）を全ウィジェットへ強制同期する。 */
    suspend fun syncNow(context: Context, force: Boolean = true, syncFromPlayer: Boolean = false): Boolean {
        val appContext = context.applicationContext
        appContextOrNull = appContext
        val koin = GlobalContext.getOrNull()
        val store = observedStore ?: koin?.getOrNull<PlaybackSnapshotStore>()?.also {
            startObserving(appContext, it)
        }
        if (syncFromPlayer && store?.isPlayerAttached == true) {
            koin?.getOrNull<PlaybackCommandDispatcher>()?.syncSnapshotFromPlayer()
        }
        return syncEngine.requestSyncAndAwait(force = force)
    }

    /** Receiver (`onUpdate` 等) の `goAsync()` 完了通知付きで非同期強制同期を実行する。 */
    fun launchForceSyncFromReceiver(context: Context, onFinished: () -> Unit) {
        val appContext = context.applicationContext
        appContextOrNull = appContext
        scope.launch {
            try {
                syncNow(appContext, force = true, syncFromPlayer = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Receiver 経由のウィジェット同期に失敗しました: ${e.message}", e)
            } finally {
                onFinished()
            }
        }
    }

    /** 指定スナップショットを直列エンジンを介さず（またはストア整合と合わせて）即時適用する。 */
    suspend fun applySnapshotDirect(context: Context, snapshot: PlaybackSnapshot) {
        val appContext = context.applicationContext
        appContextOrNull = appContext
        val store = observedStore ?: GlobalContext.getOrNull()?.getOrNull<PlaybackSnapshotStore>()
        store?.update(snapshot)
        syncEngine.requestSyncAndAwait(force = true)
    }

    private suspend fun publishSnapshotToAllWidgets(
        context: Context?,
        snapshot: PlaybackSnapshot,
    ): Boolean {
        val appContext = context ?: return false
        val manager = GlanceAppWidgetManager(appContext)
        val glanceIds = try {
            manager.getGlanceIds(HycoPlayerWidget::class.java)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "配置済みウィジェット ID の取得に失敗しました: ${e.message}", e)
            return false
        }
        if (glanceIds.isEmpty()) {
            Log.d(TAG, "配置済みウィジェットが存在しないため更新をスキップしました")
            return true
        }

        var allSucceeded = true
        for (glanceId in glanceIds) {
            try {
                updateAppWidgetState(appContext, glanceId) { prefs ->
                    prefs[HycoPlayerWidgetKeys.KEY_IS_PLAYING] = snapshot.isActiveOrBuffering
                    prefs[HycoPlayerWidgetKeys.KEY_HAS_MEDIA] = snapshot.hasMedia
                    prefs[HycoPlayerWidgetKeys.KEY_TITLE] = snapshot.title
                    prefs[HycoPlayerWidgetKeys.KEY_ARTIST] = snapshot.artist
                    prefs[HycoPlayerWidgetKeys.KEY_VIDEO_ID] = snapshot.videoId
                }
                HycoPlayerWidget().update(appContext, glanceId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                allSucceeded = false
                Log.w(TAG, "個別ウィジェット更新に失敗しました (glanceId=$glanceId): ${e.message}", e)
            }
        }
        Log.i(TAG, "ウィジェット状態配信完了 (件数=${glanceIds.size}, allSucceeded=$allSucceeded, hasMedia=${snapshot.hasMedia}, isPlaying=${snapshot.isActiveOrBuffering})")
        return allSucceeded
    }
}
