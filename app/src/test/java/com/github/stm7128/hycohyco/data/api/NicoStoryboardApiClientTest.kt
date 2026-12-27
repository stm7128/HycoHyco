package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.repository.WatchDataCache
import com.github.stm7128.hycohyco.data.repository.fetchVideoStoryboardWithCache
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NicoStoryboardApiClientTest {

    @Test
    fun `access-rights storyboard は正しいリクエストを送り contentUrl と domand_bid を返す`() = runTest {
        var capturedUrl = ""
        var capturedMethod: HttpMethod? = null
        var capturedAccessKey: String? = null
        var capturedRequestWith: String? = null
        var capturedCookie: String? = null
        var capturedBody = ""

        val client = HttpClient(
            MockEngine { request ->
                capturedUrl = request.url.toString()
                capturedMethod = request.method
                capturedAccessKey = request.headers["X-Access-Right-Key"]
                capturedRequestWith = request.headers["X-Request-With"]
                capturedCookie = request.headers[HttpHeaders.Cookie]
                capturedBody = request.body.toByteArray().toString(Charsets.UTF_8)

                respond(
                    content = """{"meta":{"status":201},"data":{"contentUrl":"https://asset.domand.nicovideo.jp/sb/storyboard.json"}}""",
                    status = HttpStatusCode.Created,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                        HttpHeaders.SetCookie to listOf("domand_bid=token123; Path=/; HttpOnly"),
                    )
                )
            }
        )

        val api = NicoStoryboardApiClient(client)
        val (contentUrl, bid) = api.fetchDomandStoryboardAccessRight(
            videoId = "sm9",
            watchTrackId = "track_abc",
            accessRightKey = "ark_xyz",
            nicosid = "nico_1",
            userSessionCookie = "sess_1",
        )

        assertEquals(HttpMethod.Post, capturedMethod)
        assertEquals("https://nvapi.nicovideo.jp/v1/watch/sm9/access-rights/storyboard?actionTrackId=track_abc", capturedUrl)
        assertEquals("ark_xyz", capturedAccessKey)
        assertEquals("https://www.nicovideo.jp", capturedRequestWith)
        assertEquals("nicosid=nico_1; user_session=sess_1", capturedCookie)
        assertEquals("{}", capturedBody)
        assertEquals("https://asset.domand.nicovideo.jp/sb/storyboard.json", contentUrl)
        assertEquals("domand_bid=token123", bid)
    }

    @Test
    fun `fetchStoryboardManifest は数値と文字列の interval を解釈し相対シートURLを解決する`() = runTest {
        val manifestJson = """
            {
              "version": "1",
              "thumbnailWidth": 160,
              "thumbnailHeight": 90,
              "columns": 5,
              "rows": 5,
              "interval": "4000",
              "images": [
                {"timestamp": 0, "url": "sheet_0.jpg"},
                {"timestamp": 100000, "url": "sheet_1.jpg"}
              ]
            }
        """.trimIndent()

        var sentCookie: String? = null
        val client = HttpClient(
            MockEngine { request ->
                sentCookie = request.headers[HttpHeaders.Cookie]
                respond(
                    content = manifestJson,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                )
            }
        )

        val sb = NicoStoryboardApiClient(client).fetchStoryboardManifest(
            videoId = "sm9",
            contentUrl = "https://asset.domand.nicovideo.jp/sb/storyboard.json",
            domandBidCookie = "domand_bid=bid123",
        )

        assertNotNull(sb)
        assertEquals("domand_bid=bid123", sentCookie)
        assertEquals(4000L, sb!!.intervalMs)
        assertEquals(listOf(
            "https://asset.domand.nicovideo.jp/sb/sheet_0.jpg",
            "https://asset.domand.nicovideo.jp/sb/sheet_1.jpg"
        ), sb.sheetUrls)
    }

    @Test
    fun `fetchStoryboardManifest は数値の interval も正しく解析する`() = runTest {
        val client = HttpClient(
            MockEngine {
                respond(
                    content = """{"thumbnailWidth":120,"thumbnailHeight":68,"columns":4,"rows":3,"interval":2500.0,"images":[{"timestamp":0,"url":"0.jpg"}]}""",
                    status = HttpStatusCode.OK,
                )
            }
        )
        val sb = NicoStoryboardApiClient(client).fetchStoryboardManifest(
            videoId = "sm9",
            contentUrl = "https://asset.domand.nicovideo.jp/sb/storyboard.json",
            domandBidCookie = "domand_bid=bid123",
        )
        assertEquals(2500L, sb?.intervalMs)
    }

    @Test
    fun `domand_bid は domand nicovideo jp 配下以外には送信されない`() = runTest {
        var sentCookie: String? = null
        val client = HttpClient(
            MockEngine { request ->
                sentCookie = request.headers[HttpHeaders.Cookie]
                respond(content = ByteArray(4) { 1 }, status = HttpStatusCode.OK)
            }
        )

        val bytes = NicoStoryboardApiClient(client).fetchStoryboardSheetBytes(
            sheetUrl = "https://nicovideo.cdn.nimg.jp/thumbnails/sheet_0.jpg",
            domandBidCookie = "domand_bid=secret",
        )

        assertEquals(4, bytes.size)
        assertNull(sentCookie)
    }

    @Test(expected = IOException::class)
    fun `不正なドメインのシートURLは拒否する`() = runTest {
        val client = HttpClient(
            MockEngine { error("呼び出されてはいけない") }
        )
        NicoStoryboardApiClient(client).fetchStoryboardSheetBytes(
            sheetUrl = "https://evil.example.com/sheet.jpg",
            domandBidCookie = "domand_bid=secret",
        )
    }

    @Test(expected = IOException::class)
    fun `シート画像が4MBを超える場合は拒否する`() = runTest {
        val client = HttpClient(
            MockEngine {
                respond(
                    content = ByteArray(NicoStoryboardApiClient.MAX_STORYBOARD_SHEET_BYTES + 1),
                    status = HttpStatusCode.OK,
                )
            }
        )
        NicoStoryboardApiClient(client).fetchStoryboardSheetBytes(
            sheetUrl = "https://asset.domand.nicovideo.jp/sb/big.jpg",
            domandBidCookie = "domand_bid=bid123",
        )
    }

    @Test
    fun `isStoryboardAvailable が false の場合は追加通信せず null を返す`() = runTest {
        val watchClient = HttpClient(
            MockEngine {
                respond(
                    content = """{"meta":{"status":200},"data":{"client":{"watchTrackId":"t1"},"media":{"domand":{"accessRightKey":"k1","isStoryboardAvailable":false}}}}""",
                    status = HttpStatusCode.OK,
                )
            }
        )
        var storyboardRequested = false
        val sbClient = HttpClient(
            MockEngine {
                storyboardRequested = true
                error("isStoryboardAvailable=false では通信しないはず")
            }
        )
        val cache = WatchDataCache(NicoWatchApiClient(watchClient))

        val result = fetchVideoStoryboardWithCache(
            videoId = "sm9",
            watchDataCache = cache,
            storyboardApiClient = NicoStoryboardApiClient(sbClient),
            verifyCookie = { "" },
        )

        assertNull(result)
        assertTrue(!storyboardRequested)
    }
}
