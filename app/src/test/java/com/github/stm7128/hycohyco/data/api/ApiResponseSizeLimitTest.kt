package com.github.stm7128.hycohyco.data.api

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.GzipSource
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPOutputStream

class ApiResponseSizeLimitTest {
    private val request = Request.Builder().url("https://nvapi.nicovideo.jp/test").build()

    /** 上限判定の後に偽応答を返すクライアントを作る。 */
    private fun clientReturning(body: ResponseBody, maxBytes: Long = 4L): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(ApiResponseSizeLimit(maxBytes))
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("テスト応答")
                    .body(body)
                    .build()
            }
            .build()

    /** 申告長を持たない（chunked 相当の）応答本文を作る。 */
    private fun unknownLengthBody(bytes: ByteArray): ResponseBody = object : ResponseBody() {
        override fun contentType() = "application/json".toMediaType()
        override fun contentLength() = -1L
        override fun source(): BufferedSource = Buffer().write(bytes)
    }

    @Test
    fun `申告長が上限を超える応答は読み取り前に例外になる`() {
        val client = clientReturning("12345".toResponseBody("application/json".toMediaType()))
        assertThrows(IOException::class.java) {
            client.newCall(request).execute().use { it.body.string() }
        }
    }

    @Test
    fun `申告長なしで上限を超える応答は読み取り中に例外になる`() {
        val client = clientReturning(unknownLengthBody("12345".toByteArray()))
        assertThrows(IOException::class.java) {
            client.newCall(request).execute().use { it.body.string() }
        }
    }

    @Test
    fun `gzip 展開後に上限を超える応答は例外になる`() {
        // 圧縮後は上限以下でも、展開後の実読み取り量で判定する
        val plain = "12345678".toByteArray()
        val compressed = ByteArrayOutputStream().also { output ->
            GZIPOutputStream(output).use { it.write(plain) }
        }.toByteArray()
        val gzippedBody = object : ResponseBody() {
            override fun contentType() = "application/json".toMediaType()
            override fun contentLength() = -1L
            override fun source(): BufferedSource =
                GzipSource(Buffer().write(compressed)).buffer()
        }
        val client = clientReturning(gzippedBody)
        assertThrows(IOException::class.java) {
            client.newCall(request).execute().use { it.body.string() }
        }
    }

    @Test
    fun `上限ちょうどの応答は通常どおり読める`() {
        val declared = clientReturning("1234".toResponseBody("application/json".toMediaType()))
        declared.newCall(request).execute().use { assertEquals("1234", it.body.string()) }

        val chunked = clientReturning(unknownLengthBody("1234".toByteArray()))
        chunked.newCall(request).execute().use { assertEquals("1234", it.body.string()) }
    }

    @Test
    fun `上限以下の応答は通常どおり読める`() {
        val client = clientReturning(unknownLengthBody("{}".toByteArray()))
        client.newCall(request).execute().use { assertEquals("{}", it.body.string()) }
    }
}
