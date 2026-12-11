package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.NicoWatchApiClient
import com.github.stm7128.hycohyco.data.model.WatchResponseRootDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 動画再生開始時の watch v3 API の短時間インメモリキャッシュ
 * (getVideoDetail / getStreamSession / getVideoComments の重複リクエストを 1 回に統合)
 *
 * ネットワーク通信中に Mutex をロックし続けない非ブロッキングな In-Flight 結合を採用。
 */
class WatchDataCache internal constructor(
    private val fetchWatchData: suspend (String, String) -> Pair<WatchResponseRootDto, String>,
    private val ttlMs: Long = 15_000L
) {
    constructor(apiClient: NicoWatchApiClient, ttlMs: Long = 15_000L) :
        this(apiClient::fetchWatchData, ttlMs)

    private val stateMutex = Mutex()
    private val inFlightMap = mutableMapOf<String, CompletableDeferred<Pair<WatchResponseRootDto, String>>>()

    private var cachedVideoId: String? = null
    private var cachedCookie: String? = null
    private var cachedTimestamp: Long = 0L
    private var cachedResult: Pair<WatchResponseRootDto, String>? = null

    /**
     * キャッシュがあればそれを返し、なければ watch v3 API を呼び出してキャッシュする
     */
    suspend fun getWatchData(
        videoId: String,
        userSessionCookie: String,
        forceRefresh: Boolean = false
    ): Pair<WatchResponseRootDto, String> {
        val cacheKey = "$videoId:$userSessionCookie"
        while (true) {
            currentCoroutineContext().ensureActive()
            val deferredToWait = stateMutex.withLock {
                val currentCached = cachedResult
                if (!forceRefresh &&
                    currentCached != null &&
                    cachedVideoId == videoId &&
                    cachedCookie == userSessionCookie &&
                    (System.currentTimeMillis() - cachedTimestamp) < ttlMs
                ) {
                    return currentCached
                }

                val existing = inFlightMap[cacheKey]
                if (existing == null) inFlightMap[cacheKey] = CompletableDeferred()
                existing
            }
            if (deferredToWait == null) return fetchAndPublish(cacheKey, videoId, userSessionCookie)
            try {
                return deferredToWait.await()
            } catch (_: CancellationException) {
                // 自身がまだ有効なら、先発が解放した共有枠を取り直す。
                currentCoroutineContext().ensureActive()
            }
        }
    }

    private suspend fun fetchAndPublish(
        cacheKey: String,
        videoId: String,
        userSessionCookie: String
    ): Pair<WatchResponseRootDto, String> =
        try {
            val result = fetchWatchData(videoId, userSessionCookie)
            currentCoroutineContext().ensureActive()
            stateMutex.withLock {
                // 有効な動画メタデータが存在する場合のみキャッシュに保存
                if (result.first.data?.video != null) {
                    cachedVideoId = videoId
                    cachedCookie = userSessionCookie
                    cachedTimestamp = System.currentTimeMillis()
                    cachedResult = result
                }
                val deferred = inFlightMap.remove(cacheKey)
                deferred?.complete(result)
            }
            result
        } catch (e: Throwable) {
            withContext(NonCancellable) {
                stateMutex.withLock {
                    val deferred = inFlightMap.remove(cacheKey)
                    deferred?.completeExceptionally(e)
                }
            }
            throw e
        }

    /**
     * キャッシュを明示的にクリアする
     */
    suspend fun invalidate() = stateMutex.withLock {
        cachedVideoId = null
        cachedCookie = null
        cachedTimestamp = 0L
        cachedResult = null
    }
}
