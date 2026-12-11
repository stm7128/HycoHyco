package com.github.stm7128.hycohyco.data.download

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class OfflineDownloadHttpTest {
    @Test
    fun `AES-128 鍵は 16 バイトだけ受け入れる`() {
        val keyUrl = "https://delivery.domand.nicovideo.jp/key"
        assertEquals(16, downloaderWithResponseOfSize(16).fetchKey(keyUrl, "domand_bid=test").size)
        for (size in listOf(0, 15, 17)) {
            assertThrows(IOException::class.java) {
                downloaderWithResponseOfSize(size).fetchKey(keyUrl, "domand_bid=test")
            }
        }
    }

    private fun downloaderWithResponseOfSize(size: Int): OfflineDownloadHttp {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(ByteArray(size).toResponseBody())
                .build()
        }.build()
        return OfflineDownloadHttp(client)
    }
}
