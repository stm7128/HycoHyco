package com.github.stm7128.hycohyco.ui.player

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * シークバーのストーリーボードプレビューに必要なメタデータと取得処理をまとめる。
 */
data class SeekBarPreviewController(
    val storyboard: VideoStoryboard? = null,
    val loadSheetBytes: suspend (sheetUrl: String, domandBidCookie: String) -> ByteArray? = { _, _ -> null },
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
 * 動画単位のスプライトシート LRU キャッシュ（最大 6 シート・重複通信抑止・IO デコード）。
 * シーク操作されるまでダウンロードを行わない。
 */
class StoryboardSheetCache(
    private val storyboard: VideoStoryboard,
    private val loadSheetBytes: suspend (sheetUrl: String, domandBidCookie: String) -> ByteArray?,
    private val scope: CoroutineScope,
) {
    private val lru = object : LinkedHashMap<Int, ImageBitmap>(MAX_CACHED_SHEETS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ImageBitmap>?): Boolean =
            size > MAX_CACHED_SHEETS
    }
    private val inFlight = mutableMapOf<Int, Job>()
    private val failedSheets = mutableSetOf<Int>()
    private var cleared = false

    /** 読込・失敗状態の変化を Compose へ通知するためのバージョンカウンタ。 */
    var version by mutableIntStateOf(0)
        private set

    /** 指定シートがキャッシュ済みなら返す。 */
    fun getSheet(sheetIndex: Int): ImageBitmap? {
        version
        return lru[sheetIndex]
    }

    /** 指定シートの取得に失敗済みかどうかを返す。 */
    fun isSheetFailed(sheetIndex: Int): Boolean {
        version
        return sheetIndex in failedSheets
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
        if (sheetIndex !in storyboard.sheetUrls.indices) return
        if (lru.containsKey(sheetIndex) || sheetIndex in failedSheets || inFlight.containsKey(sheetIndex)) return

        val sheetUrl = storyboard.sheetUrls[sheetIndex]
        val job = scope.launch {
            try {
                val bytes = loadSheetBytes(sheetUrl, storyboard.domandBidCookie)
                if (cleared) return@launch
                if (bytes == null || bytes.isEmpty()) {
                    failedSheets.add(sheetIndex)
                    version++
                    return@launch
                }
                val decoded = withContext(Dispatchers.IO) {
                    runCatching {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }.getOrNull()
                }
                if (cleared) return@launch
                if (decoded != null) {
                    lru[sheetIndex] = decoded
                } else {
                    failedSheets.add(sheetIndex)
                    safeLogW("Storyboard", "シートデコード失敗 idx=$sheetIndex bytes=${bytes.size}")
                }
                version++
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (!cleared) {
                    failedSheets.add(sheetIndex)
                    version++
                }
            } finally {
                inFlight.remove(sheetIndex)
            }
        }
        inFlight[sheetIndex] = job
    }

    /** 進行中ジョブをすべてキャンセルし、保持中ビットマップを解放する。 */
    fun clear() {
        cleared = true
        inFlight.values.toList().forEach { it.cancel() }
        inFlight.clear()
        lru.clear()
        failedSheets.clear()
        version++
    }

    companion object {
        const val MAX_CACHED_SHEETS = 6
    }
}

/**
 * [SeekBarPreviewController] に紐づく [StoryboardSheetCache] を生成し、
 * `videoId` やシート一覧の変化・画面破棄時に即座に解放する。
 */
@Composable
fun rememberStoryboardSheetCache(controller: SeekBarPreviewController?): StoryboardSheetCache? {
    val storyboard = controller?.storyboard ?: return null
    val scope = rememberCoroutineScope()
    val cache = remember(storyboard.videoId, storyboard.sheetUrls, storyboard.domandBidCookie) {
        StoryboardSheetCache(
            storyboard = storyboard,
            loadSheetBytes = controller.loadSheetBytes,
            scope = scope,
        )
    }
    DisposableEffect(cache) {
        onDispose { cache.clear() }
    }
    return cache
}
