package com.github.stm7128.hycohyco.data.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NicoTagApiClientTest {
    @Test
    fun `ロックと解除はボディなしのPUTで必須ヘッダーとクエリを送信する`() = runBlocking {
        val transport = TagTestTransport(
            200 to """{"data":{"tags":[{"name":"タグ + &","isLocked":true}]}}""",
            200 to """{"data":{"items":[{"name":"タグ + &","isLocked":false}]}}"""
        )
        transport.client.use { client ->
            val api = NicoTagApiClient(client)
            for (isLocked in listOf(true, false)) {
                val tag = api.setTagLock("sm9", " タグ + & ", isLocked, "edit-key", "test-session").getOrThrow().single()
                assertEquals("タグ + &", tag.name)
                assertEquals(isLocked, tag.isLocked)

                val request = transport.requests.last()
                assertEquals("PUT", request.method)
                assertEquals("nvapi.nicovideo.jp", request.url.host)
                assertEquals("/v2/videos/sm9/tags/lock", request.url.encodedPath)
                assertEquals("タグ + &", request.url.queryParameter("tag"))
                assertEquals(isLocked.toString(), request.url.queryParameter("isLocked"))
                assertEquals(0L, request.body?.contentLength() ?: 0L)
                assertEquals("application/json;charset=utf-8", request.header("Accept"))
                assertEquals("edit-key", request.header("X-Tag-Edit-Key"))
                assertEquals("https://www.nicovideo.jp", request.header("X-Request-With"))
                assertEquals("https://www.nicovideo.jp", request.header("Origin"))
                assertEquals("https://www.nicovideo.jp/watch/sm9", request.header("Referer"))
                assertEquals("6", request.header("X-Frontend-Id"))
                assertEquals("0", request.header("X-Frontend-Version"))
                assertEquals("user_session=test-session", request.header("Cookie"))
            }
        }
    }

    @Test
    fun `不正な動画IDではタグ変更リクエストを送信しない`() = runBlocking {
        val transport = TagTestTransport()
        transport.client.use { client ->
            val api = NicoTagApiClient(client)
            for (watchId in listOf("../sm9", "sm9/tags", "sm9?x=1", "sm9&memo=x")) {
                assertTrue(api.addTag(watchId, "タグ", "edit-key", "test-session").isFailure)
                assertTrue(api.deleteTag(watchId, "タグ", "edit-key", "test-session").isFailure)
                assertTrue(api.setTagLock(watchId, "タグ", true, "edit-key", "test-session").isFailure)
            }
            assertTrue(transport.requests.isEmpty())
        }
    }

    @Test
    fun `期限切れとロック失敗を日本語のエラーに変換する`() = runBlocking {
        val transport = TagTestTransport(
            200 to """{"meta":{"status":403,"errorCode":"KEY_EXPIRED"}}""",
            401 to """{"meta":{"errorCode":"NEED_LOGIN"}}""",
            503 to """{"meta":{"errorCode":"MAINTENANCE"}}""",
            400 to """{"meta":{"errorCode":"TAG_LOCK_LIMIT_EXCEEDED"}}""",
            500 to "{}",
            500 to "{}"
        )
        transport.client.use { client ->
            val api = NicoTagApiClient(client)
            suspend fun change(isLocked: Boolean) =
                api.setTagLock("sm9", "タグ", isLocked, "edit-key", "test-session").exceptionOrNull()

            assertTrue(change(true) is TagKeyExpiredException)
            assertEquals("タグを編集するにはニコニコアカウントへのログインが必要です", change(true)?.message)
            assertEquals("メンテナンス中のためタグを編集できません", change(true)?.message)
            assertEquals("ロックできるタグの数が上限に達しました", change(true)?.message)
            assertEquals("タグのロックに失敗しました (HTTP 500)", change(true)?.message)
            assertEquals("タグのロック解除に失敗しました (HTTP 500)", change(false)?.message)
        }
    }
}

internal class TagTestTransport(vararg responses: Pair<Int, String>) {
    val requests = mutableListOf<Request>()
    private val replies = ArrayDeque(responses.toList())
    val client = HttpClient(OkHttp) {
        engine {
            addInterceptor { chain ->
                val request = chain.request()
                requests += request
                val (status, json) = replies.removeFirstOrNull() ?: error("想定外の HTTP リクエスト")
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("テスト応答")
                    .body(json.toResponseBody("application/json".toMediaType()))
                    .build()
            }
        }
    }
}
