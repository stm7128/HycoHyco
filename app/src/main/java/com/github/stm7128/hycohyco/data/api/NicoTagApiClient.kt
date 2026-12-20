package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.TagMutationRootDto
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareDelete
import io.ktor.client.request.preparePost
import io.ktor.client.request.preparePut
import io.ktor.client.statement.HttpResponse
import io.ktor.http.isSuccess
import kotlinx.serialization.SerializationException

/**
 * タグ編集キー期限切れを示す例外（自動再取得リトライ用）
 */
class TagKeyExpiredException(message: String = "タグ編集キーの有効期限が切れました") :
    IllegalStateException(message)

/**
 * ニコニコ動画タグ追加・削除・ロック API クライアント
 */
class NicoTagApiClient(
    private val httpClient: HttpClient = HycoHttpClientProvider.sharedKtorClient
) {
    companion object {
        private const val BASE_URL = "https://nvapi.nicovideo.jp/v2/videos"
    }

    /**
     * 動画に新規タグを追加する (POST /v2/videos/{watchId}/tags?tag={tag})
     */
    suspend fun addTag(
        watchId: String,
        tag: String,
        tagEditKey: String,
        userSessionCookie: String
    ): Result<List<VideoTag>> = suspendRunCatching {
        val safeWatchId = requireNicoVideoId(watchId)
        val trimmedTag = tag.trim()
        require(trimmedTag.isNotEmpty()) { "追加するタグ名を入力してください" }
        httpClient.preparePost("$BASE_URL/$safeWatchId/tags") {
            parameter("tag", trimmedTag)
            applyTagEditHeaders(safeWatchId, userSessionCookie, tagEditKey)
        }.execute { response ->
            parseTagMutationResponse(response, trimmedTag, "追加")
        }
    }

    /**
     * 動画から既存タグを削除する (DELETE /v2/videos/{watchId}/tags?tag={tag})
     */
    suspend fun deleteTag(
        watchId: String,
        tag: String,
        tagEditKey: String,
        userSessionCookie: String
    ): Result<List<VideoTag>> = suspendRunCatching {
        val safeWatchId = requireNicoVideoId(watchId)
        val trimmedTag = tag.trim()
        require(trimmedTag.isNotEmpty()) { "削除するタグが指定されていません" }
        httpClient.prepareDelete("$BASE_URL/$safeWatchId/tags") {
            parameter("tag", trimmedTag)
            applyTagEditHeaders(safeWatchId, userSessionCookie, tagEditKey)
        }.execute { response ->
            parseTagMutationResponse(response, trimmedTag, "削除")
        }
    }

    /** 投稿者本人がタグをロックまたは解除する */
    suspend fun setTagLock(
        watchId: String,
        tag: String,
        isLocked: Boolean,
        tagEditKey: String,
        userSessionCookie: String
    ): Result<List<VideoTag>> = suspendRunCatching {
        val safeWatchId = requireNicoVideoId(watchId)
        val trimmedTag = tag.trim()
        val action = if (isLocked) "ロック" else "ロック解除"
        require(trimmedTag.isNotEmpty()) { "${action}するタグが指定されていません" }
        httpClient.preparePut("$BASE_URL/$safeWatchId/tags/lock") {
            parameter("tag", trimmedTag)
            parameter("isLocked", isLocked.toString())
            applyTagEditHeaders(safeWatchId, userSessionCookie, tagEditKey)
        }.execute { response ->
            parseTagMutationResponse(response, trimmedTag, action)
        }
    }

    private fun HttpRequestBuilder.applyTagEditHeaders(watchId: String, cookie: String, editKey: String) {
        applyNicoHeaders(cookie, referer = "https://www.nicovideo.jp/watch/$watchId")
        header("Accept", "application/json;charset=utf-8")
        header("X-Tag-Edit-Key", editKey)
    }

    private suspend fun parseTagMutationResponse(
        response: HttpResponse,
        tag: String,
        action: String
    ): List<VideoTag> {
        val body = response.bodyAsBoundedText(SMALL_API_RESPONSE_MAX_BYTES)
        val dto = try {
            NicoApiConstants.sharedJsonParser.decodeFromString<TagMutationRootDto>(body)
        } catch (_: SerializationException) {
            null
        }
        val metaStatus = dto?.meta?.status ?: response.status.value
        val errorCode = dto?.meta?.errorCode?.takeIf { it.isNotBlank() }
        if (!response.status.isSuccess() || metaStatus !in 200..299 || errorCode != null) {
            if (errorCode == "KEY_EXPIRED") {
                throw TagKeyExpiredException()
            }
            val status = if (response.status.isSuccess()) metaStatus else response.status.value
            throw IllegalStateException(formatTagErrorMessage(errorCode, tag, action, status))
        }
        val rawItems = dto?.data?.tags ?: dto?.data?.items
            ?: throw IllegalStateException("タグの${action}結果からタグ一覧を取得できませんでした")
        return rawItems.mapNotNull { it.toDomainOrNull() }
    }

    private fun formatTagErrorMessage(
        errorCode: String?,
        tag: String,
        action: String,
        httpStatus: Int
    ): String = when (errorCode) {
        "TAG_TOO_LONG" -> "最大文字数を超えているため追加できません"
        "TAG_RESERVED" -> "タグ「$tag」は登録できません"
        "INVALID_PARAMETER" -> "利用できない文字が含まれています"
        "TAG_ALREADY_REGISTERED" -> "タグ「$tag」はすでに登録されています"
        "TAG_LIMIT_EXCEEDED" -> "タグの登録数が上限に達しているため追加できません"
        "TAG_LOCKED" -> "このタグはロックされているため削除できません"
        "TAG_LOCK_LIMIT_EXCEEDED" -> "ロックできるタグの数が上限に達しました"
        "NEED_LOGIN" -> "タグを編集するにはニコニコアカウントへのログインが必要です"
        "MAINTENANCE" -> "メンテナンス中のためタグを編集できません"
        "FORBIDDEN", "UNAUTHORIZED" -> "タグを編集する権限がありません（ログイン状態をご確認ください）"
        else -> "タグの${action}に失敗しました (HTTP $httpStatus)"
    }
}
