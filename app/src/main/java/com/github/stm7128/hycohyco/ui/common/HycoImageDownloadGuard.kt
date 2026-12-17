package com.github.stm7128.hycohyco.ui.common

import com.github.stm7128.hycohyco.data.api.parseHttpsUrl
import com.github.stm7128.hycohyco.data.api.isHostInDomain
import com.github.stm7128.hycohyco.data.api.readBoundedResponse
import com.github.stm7128.hycohyco.util.safeLogW
import io.ktor.client.HttpClient
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable
import java.util.Collections
import java.util.WeakHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal const val MAX_ASYNC_IMAGE_BYTES = 8 * 1024 * 1024
internal const val MAX_CONCURRENT_IMAGE_FETCHES = 6

/**
 * サムネイル・アイコン画像の同時取得数と受信バイト数上限を制限するガード。
 */
internal class HycoImageDownloadGuard(
    private val maxBytes: Int = MAX_ASYNC_IMAGE_BYTES,
    maxConcurrentFetches: Int = MAX_CONCURRENT_IMAGE_FETCHES,
) {
    private val fetchSemaphore = Semaphore(maxConcurrentFetches)

    // 呼び出し側クライアントの設定に依存せず、リダイレクトを追跡しない派生クライアントを保持する
    private val noRedirectClients: MutableMap<HttpClient, HttpClient> =
        Collections.synchronizedMap(WeakHashMap())

    private fun noRedirectClient(httpClient: HttpClient): HttpClient =
        synchronized(noRedirectClients) {
            noRedirectClients.getOrPut(httpClient) {
                httpClient.config { followRedirects = false }
            }
        }

    /** URL 検証・同時実行上限・申告長および実読込量上限を適用して画像バイト列を取得する。 */
    suspend fun downloadImageBytes(
        rawUrl: String,
        httpClient: HttpClient,
    ): ByteArray? {
        val trustedUrl = parseHttpsUrl(rawUrl)?.takeIf { url ->
            url.port == 443 &&
                (isHostInDomain(url.host, "nicovideo.jp") || isHostInDomain(url.host, "nimg.jp"))
        } ?: return null
        return fetchSemaphore.withPermit {
            try {
                noRedirectClient(httpClient).prepareGet(trustedUrl.toString()) {
                    expectSuccess = false
                }.execute { response ->
                    if (response.status.value !in 200..299) {
                        return@execute null
                    }
                    val channel = response.bodyAsChannel()
                    readBoundedResponse(response.contentLength(), maxBytes) { buffer, count ->
                        channel.readAvailable(buffer, 0, count)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW("HycoImageDownloadGuard", "画像の受信を中断しました", e)
                null
            }
        }
    }
}
