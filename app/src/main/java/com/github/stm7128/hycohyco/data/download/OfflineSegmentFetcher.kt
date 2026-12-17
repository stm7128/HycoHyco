package com.github.stm7128.hycohyco.data.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.io.IOException

private const val SEGMENT_RETRY_COUNT = 2
private const val SEGMENT_RETRY_DELAY_MS = 400L

/** 一時的な通信例外に限り HLS セグメントを一度だけ再取得する。 */
internal suspend fun fetchOfflineSegmentWithRetry(
    http: OfflineDownloadHttp,
    url: String,
    domandBid: String,
): ByteArray {
    repeat(SEGMENT_RETRY_COUNT) { attempt ->
        currentCoroutineContext().ensureActive()
        try {
            return http.fetchBytes(url, domandBid, OFFLINE_SEGMENT_MAX_BYTES)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            val httpCode = HTTP_CODE_REGEX.find(error.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            if (httpCode != null && httpCode in 400..499) throw error
            if (attempt == SEGMENT_RETRY_COUNT - 1) throw error
            delay(SEGMENT_RETRY_DELAY_MS)
        }
    }
    error("到達しない")
}

private val HTTP_CODE_REGEX = Regex("HTTP (\\d{3})")
