package com.github.stm7128.hycohyco.data.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class BoundedStreamingApiTest {
    @Test
    fun `リリース取得は全量受信前に個別上限で止まる`() = verifyLimit(2 * 1024 * 1024) {
        GitHubReleaseApiClient(it).fetchLatestRelease()
    }

    @Test
    fun `キー取得は全量受信前に小さいAPIの上限で止まる`() = verifyLimit(SMALL_API_RESPONSE_MAX_BYTES) {
        NicoInteractionApiClient(it).getPostKey(1L, "")
    }

    private fun verifyLimit(limit: Int, request: suspend (HttpClient) -> Result<*>) = runBlocking {
        val channel = ByteChannel(autoFlush = true)
        // 終端を送らない。全量を待つ実装ではタイムアウトし、上限を守る実装だけが例外を返す。
        val producer = launch(Dispatchers.Default) {
            channel.writeFully(ByteArray(limit + 1) { 32 })
        }
        try {
            HttpClient(MockEngine { respond(channel) }).use { client ->
                val result = withTimeout(10_000L) { request(client) }
                assertTrue(result.exceptionOrNull() is IOException)
            }
        } finally {
            channel.cancel()
            producer.cancelAndJoin()
        }
    }
}
