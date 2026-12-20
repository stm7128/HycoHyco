package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.MylistDetailPayloadDto
import com.github.stm7128.hycohyco.data.model.MylistDetailRootDto
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareDelete
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Parameters
import kotlinx.serialization.Serializable

class NicoMylistMutationApiClient(private val httpClient: HttpClient) {
    suspend fun createMylist(cookie: String, name: String, description: String, isPublic: Boolean): Result<CloudMylist> =
        suspendRunCatching {
            val input = MylistMutationParams(name, description, isPublic)
            val data = submit(cookie, HttpMethod.Post, MYLISTS_URL, input).data
            val mylist = data?.mylist ?: error("作成したマイリストの情報が見つかりません")
            val id = data.mylistId?.takeIf { it > 0 } ?: mylist.id
            check(id > 0) { "作成したマイリストの ID が見つかりません" }
            CloudMylist(
                id = id,
                name = mylist.name.ifBlank { input.name },
                description = mylist.description,
                isPublic = mylist.isPublic ?: input.isPublic,
                itemsCount = mylist.totalItemCount ?: mylist.totalCount
            )
        }

    suspend fun updateMylist(
        cookie: String, mylistId: Long, name: String, description: String, isPublic: Boolean
    ): Result<Unit> = suspendRunCatching {
        val url = "$MYLISTS_URL/$mylistId"
        val response = httpClient.get(url) {
            applyNicoHeaders(cookie, referer = MYLIST_REFERER)
            parameter("page", 1)
            parameter("pageSize", 1)
        }
        response.ensureSuccess("マイリスト設定の取得")
        val current = NicoApiConstants.sharedJsonParser.decodeFromString<MylistDetailRootDto>(response.bodyAsText())
            .data?.mylist ?: error("更新対象のマイリスト情報が見つかりません")
        val input = MylistMutationParams(
            name, description, isPublic,
            defaultSortKey = current.defaultSortKey ?: DEFAULT_SORT_KEY,
            defaultSortOrder = current.defaultSortOrder ?: DEFAULT_SORT_ORDER
        )
        checkNotNull(submit(cookie, HttpMethod.Put, url, input).data?.mylist) {
            "更新したマイリストの情報が見つかりません"
        }
    }

    suspend fun deleteMylist(cookie: String, mylistId: Long): Result<Unit> = suspendRunCatching {
        httpClient.prepareDelete("$MYLISTS_URL/$mylistId") {
            applyNicoHeaders(cookie, referer = MYLIST_REFERER)
        }.execute { response ->
            decodeMutation(response)
        }
    }

    /** 公式 Web クライアント準拠の application/x-www-form-urlencoded 形式で作成・更新を送信する */
    private suspend fun submit(
        cookie: String, verb: HttpMethod, url: String, input: MylistMutationParams
    ): MylistMutationResponseDto {
        return httpClient.prepareRequest(url) {
            method = verb
            applyNicoHeaders(cookie, referer = MYLIST_REFERER)
            header(HttpHeaders.Accept, "application/json;charset=utf-8")
            setBody(FormDataContent(Parameters.build {
                append("name", input.name)
                append("description", input.description)
                append("isPublic", input.isPublic.toString())
                append("defaultSortKey", input.defaultSortKey)
                append("defaultSortOrder", input.defaultSortOrder)
            }))
        }.execute { response ->
            decodeMutation(response)
        }
    }

    private suspend fun decodeMutation(response: HttpResponse): MylistMutationResponseDto {
        response.ensureSuccess("マイリストの変更")
        val result = NicoApiConstants.sharedJsonParser.decodeFromString<MylistMutationResponseDto>(
            response.bodyAsBoundedText(SMALL_API_RESPONSE_MAX_BYTES)
        )
        if (result.meta.status !in 200..299) {
            throw NicoApiException(result.meta.status, "マイリストを変更できませんでした（${result.meta.status}）")
        }
        return result
    }

    private companion object {
        const val MYLISTS_URL = "https://nvapi.nicovideo.jp/v1/users/me/mylists"
        const val MYLIST_REFERER = "https://www.nicovideo.jp/my/mylist"
    }
}

private const val DEFAULT_SORT_KEY = "addedAt"
private const val DEFAULT_SORT_ORDER = "desc"

private data class MylistMutationParams(
    val name: String,
    val description: String,
    val isPublic: Boolean,
    val defaultSortKey: String = DEFAULT_SORT_KEY,
    val defaultSortOrder: String = DEFAULT_SORT_ORDER
)

@Serializable
private data class MylistMutationResponseDto(val meta: MylistMutationMetaDto, val data: MylistMutationDataDto? = null)

@Serializable
private data class MylistMutationMetaDto(val status: Int)

@Serializable
private data class MylistMutationDataDto(val mylistId: Long? = null, val mylist: MylistDetailPayloadDto? = null)
