package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.data.api.domandBidCookieForHost
import com.github.stm7128.hycohyco.data.api.parseNicoServiceUrl
import com.github.stm7128.hycohyco.data.api.readBoundedResponse
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

private const val OFFLINE_AES_KEY_BYTES = 16
internal const val OFFLINE_SEGMENT_MAX_BYTES = 64 * 1024 * 1024
internal const val OFFLINE_THUMBNAIL_MAX_BYTES = 8 * 1024 * 1024
private const val OFFLINE_PLAYLIST_MAX_BYTES = 2 * 1024 * 1024

internal class OfflineHttpStatusException(val statusCode: Int) : IOException("保存用通信で HTTP $statusCode を受信しました")

internal class OfflineDownloadHttp(baseClient: OkHttpClient) {
    private val client = baseClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun fetchPlaylist(url: String, cookie: String): String =
        fetchBytes(url, cookie, OFFLINE_PLAYLIST_MAX_BYTES).decodeToString()

    fun fetchKey(url: String, cookie: String): ByteArray {
        val bytes = fetchBytes(url, cookie, OFFLINE_AES_KEY_BYTES)
        if (bytes.size != OFFLINE_AES_KEY_BYTES) throw IOException("AES-128 鍵は 16 バイトである必要があります")
        return bytes
    }

    fun fetchBytes(url: String, cookie: String, maxBytes: Int): ByteArray {
        val trustedUrl = parseNicoServiceUrl(url) ?: throw IOException("保存用 URL の接続先を許可できません")
        val request = Request.Builder().url(trustedUrl).apply {
            // 再生経路と同じく domand_bid は Domand 配信先にだけ送る
            domandBidCookieForHost(cookie, trustedUrl.host)?.let { header("Cookie", it) }
            header("User-Agent", "HycoHyco/1.0")
        }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw OfflineHttpStatusException(response.code)
            val body = response.body
            val stream = body.byteStream()
            return readBoundedResponse(body.contentLength(), maxBytes) { buffer, count ->
                stream.read(buffer, 0, count)
            }
        }
    }
}
