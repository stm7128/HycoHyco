package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.CollectionMylistListRootDto
import com.github.stm7128.hycohyco.data.model.FollowActivitiesRootDto
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess

/**
 * ニコニコ動画 公式クラウドライブラリ API クライアント (あとで見る・マイリスト・フォロー新着)
 */
class NicoCloudApiClient(
    private val httpClient: HttpClient = HycoHttpClientProvider.sharedKtorClient,
    private val rateLimitTracker: CloudRateLimitTracker = CloudRateLimitTracker(),
) {
    /** 動画を「あとで見る」に追加する */
    suspend fun addWatchLater(userSessionCookie: String, videoId: String): Result<Unit> = suspendRunCatching {
        val safeVideoId = requireNicoVideoId(videoId)
        val response = httpClient.post("https://nvapi.nicovideo.jp/v1/users/me/watch-later") {
            applyNicoHeaders(userSessionCookie, referer = "https://www.nicovideo.jp/watch/$safeVideoId")
            header(HttpHeaders.ContentType, "application/x-www-form-urlencoded")
            setBody("watchId=$safeVideoId&memo=")
        }
        response.ensureSuccess("addWatchLater")
    }

    /** 動画を「あとで見る」から削除する */
    suspend fun deleteWatchLater(userSessionCookie: String, itemId: String): Result<Unit> = suspendRunCatching {
        val numericId = itemId.toLongOrNull()?.takeIf { it > 0L }
            ?: throw IllegalArgumentException("不正なアイテムIDです: $itemId")
        val response = httpClient.delete("https://nvapi.nicovideo.jp/v1/users/me/watch-later") {
            applyNicoHeaders(userSessionCookie, referer = "https://www.nicovideo.jp/my/watchlater")
            parameter("itemIds", numericId.toString())
        }
        response.ensureSuccess("deleteWatchLater")
    }

    /** ログインユーザーのマイリスト一覧を取得する */
    suspend fun fetchMylists(
        userSessionCookie: String,
        sessionGeneration: Long = 0L,
    ): Result<List<CloudMylist>> = suspendRunCatching {
        rateLimitTracker.checkAllowed(sessionGeneration, CloudRateLimitGroup.OWNED_MYLIST_LIST)
        val dto: CollectionMylistListRootDto = try {
            val response = httpClient.get("https://nvapi.nicovideo.jp/v1/users/me/mylists") {
                applyNicoHeaders(userSessionCookie)
            }
            response.ensureSuccess("fetchMylists")
            val decoded: CollectionMylistListRootDto = decodeResponse(response.bodyAsText())
            val meta = decoded.meta
            if (meta != null && meta.status !in 200..299) {
                val retryAfter = response.headers["Retry-After"]?.trim()?.toLongOrNull()?.takeIf { it >= 0L }
                throw NicoApiException(
                    statusCode = meta.status,
                    message = "[fetchMylists] API エラー: ${meta.status} ${meta.errorCode}".trim(),
                    retryAfterSeconds = retryAfter,
                )
            }
            decoded
        } catch (e: NicoApiException) {
            if (e.statusCode == 429) {
                rateLimitTracker.recordRateLimit(sessionGeneration, CloudRateLimitGroup.OWNED_MYLIST_LIST, e.retryAfterSeconds)
            }
            throw e
        }
        val data = dto.data ?: throw IllegalStateException("マイリスト一覧データが見つかりません")
        val list = data.mylists ?: throw IllegalStateException("マイリスト一覧が欠損しています")
        list.mapNotNull { item ->
            val id = item.id?.takeIf { it > 0L } ?: return@mapNotNull null
            CloudMylist(
                id = id,
                name = item.name.orEmpty().ifBlank { "マイリスト #$id" },
                description = item.description.orEmpty(),
                isPublic = item.isPublic == true,
                itemsCount = item.itemsCount ?: 0,
            )
        }
    }

    /** 動画を公式マイリストに追加する */
    suspend fun addMylistItem(userSessionCookie: String, mylistId: Long, videoId: String): Result<Unit> = suspendRunCatching {
        val safeVideoId = requireNicoVideoId(videoId)
        val response = httpClient.post("https://nvapi.nicovideo.jp/v1/users/me/mylists/$mylistId/items") {
            applyNicoHeaders(userSessionCookie, referer = "https://www.nicovideo.jp/watch/$safeVideoId")
            parameter("itemId", safeVideoId)
            parameter("description", "")
        }
        response.ensureSuccess("addMylistItem")
    }

    /** 動画を公式マイリストから削除する */
    suspend fun deleteMylistItem(userSessionCookie: String, mylistId: Long, itemId: String): Result<Unit> = suspendRunCatching {
        val numericId = itemId.toLongOrNull()?.takeIf { it > 0L }
            ?: throw IllegalArgumentException("不正なアイテムIDです: $itemId")
        val response = httpClient.delete("https://nvapi.nicovideo.jp/v1/users/me/mylists/$mylistId/items") {
            applyNicoHeaders(userSessionCookie, referer = "https://www.nicovideo.jp/my/mylist/$mylistId")
            parameter("itemIds", numericId.toString())
        }
        response.ensureSuccess("deleteMylistItem")
    }

    /** フォロー中投稿者の新着動画タイムラインを取得する (最大 maxPages ページ連続自動取得) */
    suspend fun fetchFollowFeed(
        userSessionCookie: String,
        maxPages: Int = 4
    ): Result<List<VideoSummary>> = suspendRunCatching {
        val allVideos = mutableListOf<VideoSummary>()
        var cursor: String? = null
        var pageCount = 0

        while (pageCount < maxPages) {
            val response = httpClient.get("https://api.feed.nicovideo.jp/v1/activities/followings/video") {
                applyNicoHeaders(userSessionCookie)
                parameter("context", "my_timeline")
                if (!cursor.isNullOrBlank()) {
                    parameter("cursor", cursor)
                }
            }
            if (!response.status.isSuccess()) {
                if (pageCount == 0) response.ensureSuccess("fetchFollowFeed")
                break
            }

            val dto: FollowActivitiesRootDto = decodeResponse(response.bodyAsText())
            val videos = dto.activities.mapNotNull { activity ->
                val content = activity.content ?: return@mapNotNull null
                if (content.id.isBlank()) return@mapNotNull null
                VideoSummary(
                    contentId = content.id,
                    title = content.title,
                    viewCounter = 0, commentCounter = 0, likeCounter = 0, mylistCounter = 0,
                    lengthSeconds = content.video?.duration ?: 0,
                    thumbnailUrl = activity.thumbnailUrl.orEmpty(),
                    startTime = content.startedAt ?: activity.createdAt,
                    ownerName = activity.actor?.name.orEmpty(),
                    ownerId = activity.actor?.id.orEmpty()
                )
            }
            allVideos.addAll(videos)

            val next = dto.nextCursor
            if (next.isNullOrBlank() || next == cursor || videos.isEmpty()) {
                break
            }
            cursor = next
            pageCount++
        }

        allVideos.distinctBy { it.contentId }
    }

    private inline fun <reified T> decodeResponse(text: String): T = NicoApiConstants.sharedJsonParser.decodeFromString(text)
}
