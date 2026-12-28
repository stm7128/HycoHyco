package com.github.stm7128.hycohyco.ui.player

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.github.stm7128.hycohyco.domain.model.VideoStoryboard
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * ストーリーボードシート取得で HTTP 401/403 を検知した際に送出する内部例外。
 */
internal class StoryboardAuthException(
    val statusCode: Int,
    message: String? = null,
) : Exception(message)

/**
 * シークバーのストーリーボードプレビューに必要なメタデータと取得処理をまとめる。
 */
data class SeekBarPreviewController(
    val storyboard: VideoStoryboard? = null,
    val loadSheetBytes: suspend (sheetUrl: String, domandBidCookie: String) -> ByteArray? = { _, _ -> null },
    val onRefreshStoryboard: (suspend () -> VideoStoryboard?)? = null,
)

/**
 * オンライン再生開始後にストーリーボード情報をバックグラウンド取得する。
 */
internal fun PlayerViewModel.launchStoryboardLoad(
    ticket: PlaybackRequestTicket,
    guard: SessionRequestGuard,
) {
    storyboardLoadJob?.cancel()
    storyboardLoadJob = scope.launch {
        val storyboard = try {
            videoRepository.getVideoStoryboard(ticket.videoId, expectedSession = guard)
                .onFailure { e -> safeLogW("Storyboard", "取得失敗: ${ticket.videoId} (${e.javaClass.simpleName}: ${e.message})") }
                .getOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogW("Storyboard", "取得例外: ${ticket.videoId} (${e.javaClass.simpleName})")
            null
        } ?: return@launch
        if (!requestCoordinator.isPlaybackCurrent(ticket) || !isSessionCurrent(guard)) return@launch
        if (uiState.value.isOfflineMode) return@launch
        updatePlayerUiState { it.copy(storyboard = storyboard) }
    }
}

/**
 * 画素数上限を事前検証し、`RGB_565` で省メモリデコードする。
 */
internal fun decodeStoryboardSheetBitmap(bytes: ByteArray): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (!isStoryboardBitmapSizeAllowed(bounds.outWidth, bounds.outHeight)) {
        safeLogW("Storyboard", "シート寸法が上限超過のため拒否: ${bounds.outWidth}x${bounds.outHeight}")
        return@runCatching null
    }
    val decodeOptions = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)?.asImageBitmap()
}.getOrNull()

/**
 * ストーリーボードスプライトシートの寸法が画素数上限内かを検証する。
 */
internal fun isStoryboardBitmapSizeAllowed(
    width: Int,
    height: Int,
    maxPixels: Long = StoryboardSheetCache.MAX_SHEET_PIXELS,
): Boolean = width > 0 && height > 0 && width.toLong() * height.toLong() <= maxPixels

/**
 * 動画単位のスプライトシート LRU キャッシュ（最大 6 シート・重複通信抑止・IO デコード・再試行制御）。
 */
class StoryboardSheetCache(
    storyboard: VideoStoryboard,
    private val loadSheetBytes: suspend (sheetUrl: String, domandBidCookie: String) -> ByteArray?,
    private val scope: CoroutineScope,
    private val onRefreshStoryboard: (suspend () -> VideoStoryboard?)? = null,
    private val decodeSheet: (ByteArray) -> ImageBitmap? = ::decodeStoryboardSheetBitmap,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    @Volatile
    private var activeStoryboard: VideoStoryboard = storyboard

    private val lru = object : LinkedHashMap<Int, ImageBitmap>(MAX_CACHED_SHEETS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ImageBitmap>?): Boolean =
            size > MAX_CACHED_SHEETS
    }
    private val inFlight = mutableMapOf<Int, Job>()
    private val failedSheetTimestamps = mutableMapOf<Int, Long>()
    private val refreshMutex = Mutex()
    private var hasRefreshedManifest = false
    private var cleared = false

    /** 読込・失敗状態の変化を Compose へ通知するためのバージョンカウンタ。 */
    var version by mutableIntStateOf(0)
        private set

    /** 同一動画の新しい認可 Cookie・シート一覧へ更新する。 */
    fun updateStoryboard(next: VideoStoryboard) {
        if (cleared) return
        val prev = activeStoryboard
        if (prev == next) return
        activeStoryboard = next
        if (prev.domandBidCookie != next.domandBidCookie || prev.sheetUrls != next.sheetUrls) {
            failedSheetTimestamps.clear()
            version++
        }
    }

    /** 指定シートがキャッシュ済みなら返す。 */
    fun getSheet(sheetIndex: Int): ImageBitmap? {
        version
        return lru[sheetIndex]
    }

    /** 指定シートがクールダウン期間内の失敗状態かどうかを返す。 */
    fun isSheetFailed(sheetIndex: Int): Boolean {
        version
        val failedAt = failedSheetTimestamps[sheetIndex] ?: return false
        return (nowMs() - failedAt) < FAILED_SHEET_RETRY_COOLDOWN_MS
    }

    /**
     * 指定シートをオンデマンド取得し、必要に応じて前後 1 シートのみ控えめに先読みする。
     */
    fun requestSheet(sheetIndex: Int, prefetchNeighbors: Boolean = true) {
        if (cleared) return
        enqueueSheet(sheetIndex)
        if (prefetchNeighbors) {
            enqueueSheet(sheetIndex - 1)
            enqueueSheet(sheetIndex + 1)
        }
    }

    private fun enqueueSheet(sheetIndex: Int) {
        val currentStoryboard = activeStoryboard
        if (sheetIndex !in currentStoryboard.sheetUrls.indices) return
        if (lru.containsKey(sheetIndex) || inFlight.containsKey(sheetIndex)) return
        if (isSheetFailed(sheetIndex)) return

        val job = scope.launch {
            try {
                val bytes = fetchSheetWithSingleAuthRetry(sheetIndex, currentStoryboard)
                if (cleared) return@launch
                if (bytes == null || bytes.isEmpty()) {
                    markFailed(sheetIndex)
                    return@launch
                }
                val decoded = withContext(ioDispatcher) { decodeSheet(bytes) }
                if (cleared) return@launch
                if (decoded != null) {
                    failedSheetTimestamps.remove(sheetIndex)
                    lru[sheetIndex] = decoded
                } else {
                    markFailed(sheetIndex)
                    safeLogW("Storyboard", "シートデコード失敗 idx=$sheetIndex bytes=${bytes.size}")
                }
                version++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (!cleared) {
                    markFailed(sheetIndex)
                }
            } finally {
                inFlight.remove(sheetIndex)
            }
        }
        inFlight[sheetIndex] = job
    }

    private suspend fun fetchSheetWithSingleAuthRetry(
        sheetIndex: Int,
        initialStoryboard: VideoStoryboard,
    ): ByteArray? {
        val initialUrl = initialStoryboard.sheetUrls.getOrNull(sheetIndex) ?: return null
        val initialCookie = initialStoryboard.domandBidCookie
        return try {
            loadSheetBytes(initialUrl, initialCookie)
        } catch (ce: CancellationException) {
            throw ce
        } catch (authError: StoryboardAuthException) {
            if (authError.statusCode != HTTP_UNAUTHORIZED && authError.statusCode != HTTP_FORBIDDEN) {
                return null
            }
            val retryBoard = resolveRefreshedStoryboard(initialUrl, initialCookie, sheetIndex) ?: return null
            val retryUrl = retryBoard.sheetUrls.getOrNull(sheetIndex) ?: return null
            try {
                loadSheetBytes(retryUrl, retryBoard.domandBidCookie)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
        }
    }

    private suspend fun resolveRefreshedStoryboard(
        usedUrl: String,
        usedCookie: String,
        sheetIndex: Int,
    ): VideoStoryboard? = refreshMutex.withLock {
        if (cleared) return@withLock null
        val latest = activeStoryboard
        if (latest.domandBidCookie != usedCookie || latest.sheetUrls.getOrNull(sheetIndex) != usedUrl) {
            return@withLock latest
        }
        if (hasRefreshedManifest || onRefreshStoryboard == null) return@withLock null
        hasRefreshedManifest = true
        val refreshed = try {
            onRefreshStoryboard.invoke()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        } ?: return@withLock null
        if (cleared) return@withLock null
        activeStoryboard = refreshed
        refreshed
    }

    private fun markFailed(sheetIndex: Int) {
        failedSheetTimestamps[sheetIndex] = nowMs()
        version++
    }

    /** 進行中ジョブをすべてキャンセルし、保持中ビットマップを解放する。 */
    fun clear() {
        cleared = true
        inFlight.values.toList().forEach { it.cancel() }
        inFlight.clear()
        lru.clear()
        failedSheetTimestamps.clear()
        version++
    }

    companion object {
        const val MAX_CACHED_SHEETS = 6
        const val MAX_SHEET_PIXELS = 16_000_000L
        const val FAILED_SHEET_RETRY_COOLDOWN_MS = 30_000L
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
    }
}

/**
 * [SeekBarPreviewController] に紐づく [StoryboardSheetCache] を動画単位で生成・維持し、
 * 動画切替や画面破棄時に即座に解放する。
 */
@Composable
fun rememberStoryboardSheetCache(controller: SeekBarPreviewController?): StoryboardSheetCache? {
    val storyboard = controller?.storyboard ?: return null
    val scope = rememberCoroutineScope()
    val cache = remember(storyboard.videoId) {
        StoryboardSheetCache(
            storyboard = storyboard,
            loadSheetBytes = controller.loadSheetBytes,
            scope = scope,
            onRefreshStoryboard = controller.onRefreshStoryboard,
        )
    }
    LaunchedEffect(cache, storyboard) {
        cache.updateStoryboard(storyboard)
    }
    DisposableEffect(cache) {
        onDispose { cache.clear() }
    }
    return cache
}