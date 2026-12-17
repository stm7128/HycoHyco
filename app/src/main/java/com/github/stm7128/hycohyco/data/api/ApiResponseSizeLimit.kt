package com.github.stm7128.hycohyco.data.api

import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Response
import okhttp3.ResponseBody
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer

/** Ktor 経由の API 応答を展開後 32 MiB までに制限する OkHttp インターセプター。 */
internal class ApiResponseSizeLimit(
    private val maxBytes: Long = MAX_API_RESPONSE_BYTES,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val body = response.body
        if (body.contentLength() > maxBytes) {
            response.close()
            throw IOException("API 応答サイズが上限を超えています")
        }
        return response.newBuilder().body(BoundedBody(body, maxBytes)).build()
    }

    private class BoundedBody(
        private val delegate: ResponseBody,
        private val maxBytes: Long,
    ) : ResponseBody() {
        private val boundedSource: BufferedSource by lazy {
            object : ForwardingSource(delegate.source()) {
                private var bytesRead = 0L
                override fun read(sink: okio.Buffer, byteCount: Long): Long {
                    val count = super.read(sink, byteCount)
                    if (count > 0L) {
                        bytesRead += count
                        if (bytesRead > maxBytes) throw IOException("API 応答サイズが上限を超えています")
                    }
                    return count
                }
            }.buffer()
        }

        override fun contentType() = delegate.contentType()
        override fun contentLength() = -1L
        override fun source(): BufferedSource = boundedSource
    }

    private companion object {
        const val MAX_API_RESPONSE_BYTES = 32L * 1024L * 1024L
    }
}
