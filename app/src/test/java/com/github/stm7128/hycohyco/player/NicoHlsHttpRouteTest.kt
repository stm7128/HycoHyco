package com.github.stm7128.hycohyco.player

import java.io.IOException
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class NicoHlsHttpRouteTest {
    @Test
    fun `子プレイリストとセグメントと鍵の要求を検査しCookieを限定する`() {
        for (path in listOf("child.m3u8", "segment.ts", "key")) {
            for (host in listOf("delivery.domand.nicovideo.jp", "www.nicovideo.jp")) {
                var seen: Request? = null
                val client = NicoHlsHttp.client.newBuilder()
                    .addInterceptor { chain ->
                        seen = chain.request()
                        response(chain.request(), 200)
                    }.build()
                client.newCall(Request.Builder().url("https://$host/$path")
                    .header("Cookie", "user_session=secret; domand_bid=test").build()).execute().close()
                assertEquals(if (host.startsWith("delivery")) "domand_bid=test" else null, seen?.header("Cookie"))
            }
        }
    }

    @Test
    fun `不許可のリソースは送信前に拒否する`() {
        var calls = 0
        val client = NicoHlsHttp.client.newBuilder().addInterceptor { chain ->
            calls++
            response(chain.request(), 200)
        }.build()
        for (path in listOf("child.m3u8", "segment.ts", "key")) {
            assertThrows(IOException::class.java) {
                client.newCall(Request.Builder().url("https://example.com/$path").build()).execute()
            }
        }
        assertEquals(0, calls)
    }

    @Test
    fun `リダイレクトを追跡しない`() {
        val client = NicoHlsHttp.client
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
    }

    private fun response(request: Request, status: Int) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(status).message("応答")
        .body(ByteArray(0).toResponseBody()).build()
}
