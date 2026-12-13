package com.github.stm7128.hycohyco.ui.common

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.data.api.HycoHttpClientProvider
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import java.util.concurrent.ConcurrentHashMap

private data class ImageCacheKey(val url: String, val width: Int, val height: Int)

/**
 * 端末の最大ヒープメモリの 1/8 を割り当てたサムネイル画像 LRU キャッシュ (16MB〜64MB)
 */
private val maxCacheMemory: Int = ((Runtime.getRuntime().maxMemory() / 8).toInt())
    .coerceIn(16 * 1024 * 1024, 64 * 1024 * 1024)

private val imageMemoryCache = object : LruCache<ImageCacheKey, ImageBitmap>(maxCacheMemory) {
    override fun sizeOf(key: ImageCacheKey, value: ImageBitmap): Int {
        return value.asAndroidBitmap().allocationByteCount
    }
}

/** LRU キャッシュが保持しているサムネイルのバイト数を返す。 */
fun getThumbnailMemoryCacheBytes(): Long = imageMemoryCache.size().toLong()

/** キャッシュの参照を解放する。表示中のサムネイルは引き続き利用できる。 */
fun clearThumbnailMemoryCache() = imageMemoryCache.evictAll()

private val imageRequestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
private val inFlightRequests = ConcurrentHashMap<ImageCacheKey, Deferred<ImageBitmap?>>()

private val imageHttpClient: HttpClient by lazy {
    HycoHttpClientProvider.sharedKtorClient.config {
        followRedirects = false
    }
}
private val imageDownloadGuard = HycoImageDownloadGuard()

/**
 * 外部ライブラリ非依存の軽量・高速・低メモリ非同期画像 Composable
 *
 * @param url 画像 URL
 * @param contentDescription アクセシビリティ説明
 * @param modifier 修飾子
 * @param contentScale 画像スケーリング方法
 * @param targetMaxWidth 最大デコード幅 (ダウンサンプリング用)
 * @param targetMaxHeight 最大デコード高さ (ダウンサンプリング用)
 */
@Composable
fun HycoAsyncImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    targetMaxWidth: Int = 720,
    targetMaxHeight: Int = 720
) {
    val cacheKey = remember(url, targetMaxWidth, targetMaxHeight) {
        ImageCacheKey(url, targetMaxWidth, targetMaxHeight)
    }
    val initiallyCached = remember(cacheKey) { if (url.isNotBlank()) imageMemoryCache.get(cacheKey) else null }
    var imageBitmap by remember(cacheKey) { mutableStateOf(initiallyCached) }
    var isLoading by remember(cacheKey) { mutableStateOf(imageBitmap == null && url.isNotBlank()) }
    var isError by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey) {
        if (url.isBlank() || initiallyCached != null) return@LaunchedEffect
        imageBitmap = fetchAndDecodeImage(cacheKey)
        isError = imageBitmap == null
        isLoading = false
    }

    Box(
        modifier = modifier.background(HycoTheme.colors.surfaceContainer),
        contentAlignment = Alignment.Center
    ) {
        if (initiallyCached != null && imageBitmap != null) {
            Image(
                bitmap = imageBitmap!!,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale
            )
        } else {
            Crossfade(
                targetState = Triple(imageBitmap, isLoading, isError),
                label = "AsyncImageCrossfade"
            ) { (bmp, loading, error) ->
                when {
                    bmp != null -> {
                        Image(
                            bitmap = bmp,
                            contentDescription = contentDescription,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = contentScale
                        )
                    }
                    loading -> {
                        HycoProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = HycoTheme.colors.primary.copy(alpha = 0.6f)
                        )
                    }
                    error -> {
                        HycoIcon(
                            imageVector = HycoIcons.BrokenImage,
                            contentDescription = "画像読み込みエラー",
                            tint = HycoTheme.colors.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    else -> {
                        Box(modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

/**
 * 重複排除を行いながら画像をダウンロードし、要求サイズへダウンサンプリングしてデコード
 */
private suspend fun fetchAndDecodeImage(cacheKey: ImageCacheKey): ImageBitmap? {
    imageMemoryCache.get(cacheKey)?.let { return it }

    var created = false
    val deferred = inFlightRequests.computeIfAbsent(cacheKey) {
        created = true
        imageRequestScope.async(start = CoroutineStart.LAZY) {
            // 先行タスクがキャッシュへ格納してから完了した場合は再取得しない。
            imageMemoryCache.get(cacheKey) ?: loadImage(cacheKey)?.also {
                imageMemoryCache.put(cacheKey, it)
            }
        }
    }
    if (created) {
        // マップへの登録後に、完了したタスク自身のエントリーだけを削除する。
        deferred.invokeOnCompletion {
            inFlightRequests.remove(cacheKey, deferred)
        }
    }
    return deferred.await()
}

private suspend fun loadImage(cacheKey: ImageCacheKey): ImageBitmap? {
    val bytes = imageDownloadGuard.downloadImageBytes(cacheKey.url, imageHttpClient) ?: return null
    return try {
        decodeSampledBitmap(bytes, cacheKey.width, cacheKey.height)
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        null
    }
}

/**
 * inSampleSize によるダウンサンプリングデコード
 */
private fun decodeSampledBitmap(
    bytes: ByteArray,
    reqWidth: Int,
    reqHeight: Int
): ImageBitmap? {
    if (bytes.isEmpty()) return null
    return try {
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        options.inSampleSize = calculateInSampleSize(options, reqWidth, reqHeight)
        options.inJustDecodeBounds = false
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    } catch (_: OutOfMemoryError) {
        null
    }
}

private fun calculateInSampleSize(
    options: BitmapFactory.Options,
    reqWidth: Int,
    reqHeight: Int
): Int {
    val height = options.outHeight
    val width = options.outWidth
    var inSampleSize = 1
    if (reqWidth > 0 && reqHeight > 0 && (height > reqHeight || width > reqWidth)) {
        val halfHeight = height / 2
        val halfWidth = width / 2
        while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
            inSampleSize *= 2
        }
    }
    return inSampleSize.coerceAtLeast(1)
}
