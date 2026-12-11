package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.NvCommentParamsDto
import com.github.stm7128.hycohyco.data.model.NvCommentRequestDto
import com.github.stm7128.hycohyco.data.model.NvCommentResponseRootDto
import io.ktor.client.HttpClient
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.utils.io.readAvailable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

/**
 * ニコニコ nvcomment API (/v1/threads) クライアント
 *
 * @param httpClient Ktor HTTP クライアント
 */
class NicoCommentApiClient(
    httpClient: HttpClient = HycoHttpClientProvider.sharedKtorClient
) {
    private val commentClient = httpClient.config { followRedirects = false }
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * nvcomment API からコメント一覧スレッドを取得する
     *
     * @param server nvcomment サーバーURL (例: "https://public.nvcomment.nicovideo.jp")
     * @param threadKey 認証トークン
     * @param params 取得対象スレッドターゲット
     * @return [NvCommentResponseRootDto]
     */
    suspend fun fetchThreads(
        server: String,
        threadKey: String,
        params: NvCommentParamsDto,
        userSessionCookie: String = "",
        whenTimestampSec: Long? = null
    ): NvCommentResponseRootDto {
        val url = nicoCommentThreadsUrl(server)

        val additionals = buildJsonObject {
            if (whenTimestampSec != null) {
                put("when", whenTimestampSec)
            }
        }

        val requestBody = NvCommentRequestDto(
            params = params,
            threadKey = threadKey,
            additionals = additionals
        )

        return commentClient.preparePost(url) {
            expectSuccess = false
            applyNicoHeaders(userSessionCookie)
            contentType(ContentType.Application.Json)
            setBody(requestBody)
        }.execute { response ->
            response.ensureSuccess("NicoCommentApiClient.fetchThreads")
            val channel = response.bodyAsChannel()
            val bytes = readBoundedResponse(response.contentLength(), MAX_COMMENT_RESPONSE_BYTES) { buffer, count ->
                channel.readAvailable(buffer, 0, count)
            }
            json.decodeFromString<NvCommentResponseRootDto>(bytes.decodeToString())
        }
    }
}

private const val MAX_COMMENT_RESPONSE_BYTES = 16 * 1024 * 1024

internal fun nicoCommentThreadsUrl(server: String): String {
    val url = parseNicoServiceUrl(server)?.takeIf { it.query == null && it.fragment == null }
        ?: throw IOException("コメントサーバー URL の接続先を許可できません")
    return url.newBuilder()
        .encodedPath("${url.encodedPath.trimEnd('/')}/v1/threads")
        .build()
        .toString()
}
