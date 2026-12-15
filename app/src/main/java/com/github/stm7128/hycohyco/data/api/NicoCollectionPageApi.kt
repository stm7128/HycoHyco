package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.CloudMetaDto
import com.github.stm7128.hycohyco.data.model.CollectionMylistDetailPayloadDto
import com.github.stm7128.hycohyco.data.model.CollectionMylistDetailRootDto
import com.github.stm7128.hycohyco.data.model.CollectionMylistListRootDto
import com.github.stm7128.hycohyco.data.model.CollectionSeriesDetailRootDto
import com.github.stm7128.hycohyco.data.model.CollectionWatchLaterRootDto
import com.github.stm7128.hycohyco.data.model.toVideoSummary
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText

internal data class CollectionRawItem(
    val video: VideoSummary?,
    val cloudItemId: Long?,
    val isDeleted: Boolean = false,
)

internal data class CollectionRawPage(
    val items: List<CollectionRawItem>,
    val rawItemCount: Int,
    val totalCount: Int?,
    val hasNext: Boolean?,
    val hasInvisibleItems: Boolean,
    val metadata: CollectionMetadata,
)

internal data class OwnedMylistListPage(
    val mylists: List<CloudMylist>,
    val rawItemCount: Int,
    val totalCount: Int?,
    val hasNext: Boolean? = null,
)

/**
 * あとで見る・マイリスト・シリーズ・所有マイリスト一覧の単発 GET 読取クライアント。
 *
 * 1 回のリクエストとデコードのみを担当し、ページングループや欠損補完は上位ローダーへ委譲する。
 */
class NicoCollectionPageApi(
    private val httpClient: HttpClient = HycoHttpClientProvider.sharedKtorClient,
    private val rateLimitTracker: CloudRateLimitTracker = CloudRateLimitTracker(),
) {
    /** 公式「あとで見る」の指定ページを 1 回取得する。 */
    internal suspend fun fetchWatchLaterPage(
        userSessionCookie: String,
        page: Int = 1,
        pageSize: Int = DEFAULT_COLLECTION_PAGE_SIZE,
        sortOrder: VideoSortOrder? = null,
        sessionGeneration: Long = 0L,
    ): Result<CollectionRawPage> = suspendRunCatching {
        val sortParam = sortOrder?.toWatchLaterApiSort()
        val dto: CollectionWatchLaterRootDto = executeWithRateLimit(sessionGeneration, CloudRateLimitGroup.WATCH_LATER) {
            val response = httpClient.get("https://nvapi.nicovideo.jp/v1/users/me/watch-later") {
                applyNicoHeaders(userSessionCookie)
                parameter("pageSize", pageSize)
                parameter("page", page)
                if (sortParam != null) {
                    parameter("sortKey", sortParam.sortKey)
                    parameter("sortOrder", sortParam.sortOrder)
                }
            }
            response.ensureSuccess("fetchWatchLaterPage")
            decode<CollectionWatchLaterRootDto>(response.bodyAsText()).also { ensureMetaSuccess(it.meta, "fetchWatchLaterPage") }
        }
        val payload = dto.data?.watchLater ?: throw IllegalStateException("あとで見るデータが見つかりません")
        val items = payload.items ?: throw IllegalStateException("あとで見る動画一覧が欠損しています")
        CollectionRawPage(
            items = items.map { item ->
                val itemId = item.itemId?.takeIf { it > 0L }
                CollectionRawItem(
                    video = item.video?.toVideoSummary()?.copy(cloudItemId = itemId),
                    cloudItemId = itemId,
                    isDeleted = item.status?.trim()?.equals("deleted", ignoreCase = true) == true,
                )
            },
            rawItemCount = items.size,
            totalCount = payload.totalCount?.takeIf { it >= 0 },
            hasNext = payload.hasNext,
            hasInvisibleItems = payload.hasInvisibleItems == true,
            metadata = CollectionMetadata.WatchLater,
        )
    }

    /** 自分用マイリスト (`v1/users/me/mylists/{id}`) の指定ページを 1 回取得する。 */
    internal suspend fun fetchOwnedMylistPage(
        userSessionCookie: String,
        mylistId: Long,
        page: Int = 1,
        pageSize: Int = DEFAULT_COLLECTION_PAGE_SIZE,
        sortOrder: VideoSortOrder? = null,
        sessionGeneration: Long = 0L,
    ): Result<CollectionRawPage> = fetchMylistPage(
        "https://nvapi.nicovideo.jp/v1/users/me/mylists/$mylistId", userSessionCookie, mylistId, true, page, pageSize, sortOrder, "fetchOwnedMylistPage", sessionGeneration, CloudRateLimitGroup.OWNED_MYLIST_DETAIL,
    )

    /** 公開マイリスト (`v2/mylists/{id}`) の指定ページを Cookie なしで 1 回取得する。 */
    internal suspend fun fetchPublicMylistPage(
        mylistId: Long,
        page: Int = 1,
        pageSize: Int = DEFAULT_COLLECTION_PAGE_SIZE,
        sortOrder: VideoSortOrder? = null,
        sessionGeneration: Long = 0L,
    ): Result<CollectionRawPage> = fetchMylistPage(
        "https://nvapi.nicovideo.jp/v2/mylists/$mylistId", null, mylistId, false, page, pageSize, sortOrder, "fetchPublicMylistPage", sessionGeneration, CloudRateLimitGroup.PUBLIC_MYLIST_DETAIL,
    )

    /** ログインユーザーの所有マイリスト一覧の指定ページを 1 回取得する。 */
    internal suspend fun fetchOwnedMylistsPage(
        userSessionCookie: String,
        page: Int = 1,
        pageSize: Int = OWNED_MYLIST_LIST_PAGE_SIZE,
        sessionGeneration: Long = 0L,
    ): Result<OwnedMylistListPage> = suspendRunCatching {
        // /v1/users/me/mylists は pageSize=100 で 500 INTERNAL_SERVER_ERROR を返すため上限 50 に制限する
        val safePageSize = pageSize.coerceIn(1, OWNED_MYLIST_LIST_PAGE_SIZE)
        val dto: CollectionMylistListRootDto = executeWithRateLimit(sessionGeneration, CloudRateLimitGroup.OWNED_MYLIST_LIST) {
            val response = httpClient.get("https://nvapi.nicovideo.jp/v1/users/me/mylists") {
                applyNicoHeaders(userSessionCookie)
                parameter("pageSize", safePageSize)
                parameter("page", page)
            }
            response.ensureSuccess("fetchOwnedMylistsPage")
            decode<CollectionMylistListRootDto>(response.bodyAsText()).also { ensureMetaSuccess(it.meta, "fetchOwnedMylistsPage") }
        }
        val data = dto.data ?: throw IllegalStateException("マイリスト一覧データが見つかりません")
        val list = data.mylists ?: throw IllegalStateException("マイリスト一覧が欠損しています")
        OwnedMylistListPage(
            mylists = list.mapNotNull { item ->
                val id = item.id?.takeIf { it > 0L } ?: return@mapNotNull null
                CloudMylist(
                    id = id,
                    name = item.name.orEmpty().ifBlank { "マイリスト #$id" },
                    description = item.description.orEmpty(),
                    isPublic = item.isPublic == true,
                    itemsCount = item.itemsCount ?: 0,
                )
            },
            rawItemCount = list.size,
            totalCount = data.totalCount?.takeIf { it >= 0 },
            hasNext = data.hasNext,
        )
    }

    /** シリーズ (`v1/series/{id}`) の 1 回分（ページ指定あり／なし両対応）を Cookie なしで取得する。 */
    internal suspend fun fetchSeriesPage(
        seriesId: Long,
        page: Int? = null,
        pageSize: Int? = null,
        sessionGeneration: Long = 0L,
    ): Result<CollectionRawPage> = suspendRunCatching {
        val dto: CollectionSeriesDetailRootDto = executeWithRateLimit(sessionGeneration, CloudRateLimitGroup.SERIES_DETAIL) {
            val response = httpClient.get("https://nvapi.nicovideo.jp/v1/series/$seriesId") {
                applyNicoHeaders(userSessionCookie = null)
                if (page != null) parameter("page", page)
                if (pageSize != null) parameter("pageSize", pageSize)
            }
            response.ensureSuccess("fetchSeriesPage")
            decode<CollectionSeriesDetailRootDto>(response.bodyAsText()).also { ensureMetaSuccess(it.meta, "fetchSeriesPage") }
        }
        val data = dto.data ?: throw IllegalStateException("シリーズデータが見つかりません")
        val items = data.items ?: throw IllegalStateException("シリーズ動画一覧が欠損しています")
        val total = data.totalCount?.takeIf { it >= 0 }
        val detail = data.detail
        val resolvedId = detail?.id?.takeIf { it > 0L } ?: seriesId
        val series = UserSeries(
            id = resolvedId,
            title = detail?.title?.takeIf { it.isNotBlank() } ?: "シリーズ #$seriesId",
            description = detail?.description.orEmpty(),
            thumbnailUrl = detail?.thumbnailUrl.orEmpty(),
            itemsCount = total ?: 0,
        )
        CollectionRawPage(
            items = items.map { item ->
                CollectionRawItem(
                    video = item.video?.toVideoSummary()?.copy(cloudItemId = null),
                    cloudItemId = null,
                )
            },
            rawItemCount = items.size,
            totalCount = total,
            hasNext = null,
            hasInvisibleItems = false,
            metadata = CollectionMetadata.Series(series),
        )
    }

    private suspend fun fetchMylistPage(
        url: String,
        userSessionCookie: String?,
        mylistId: Long,
        isOwned: Boolean,
        page: Int,
        pageSize: Int,
        sortOrder: VideoSortOrder?,
        endpointName: String,
        sessionGeneration: Long,
        rateLimitGroup: CloudRateLimitGroup,
    ): Result<CollectionRawPage> = suspendRunCatching {
        val sortParam = sortOrder?.toMylistApiSort()
        val dto: CollectionMylistDetailRootDto = executeWithRateLimit(sessionGeneration, rateLimitGroup) {
            val response = httpClient.get(url) {
                applyNicoHeaders(userSessionCookie)
                parameter("pageSize", pageSize)
                parameter("page", page)
                if (sortParam != null) {
                    parameter("sortKey", sortParam.sortKey)
                    parameter("sortOrder", sortParam.sortOrder)
                }
            }
            response.ensureSuccess(endpointName)
            decode<CollectionMylistDetailRootDto>(response.bodyAsText()).also { ensureMetaSuccess(it.meta, endpointName) }
        }
        val payload = dto.data?.mylist ?: throw IllegalStateException("マイリストデータが見つかりません")
        mapMylistPayload(payload, mylistId = mylistId, isOwned = isOwned)
    }

    private fun mapMylistPayload(
        payload: CollectionMylistDetailPayloadDto,
        mylistId: Long,
        isOwned: Boolean,
    ): CollectionRawPage {
        val items = payload.items ?: throw IllegalStateException("マイリスト動画一覧が欠損しています")
        val total = (payload.totalItemCount ?: payload.totalCount)?.takeIf { it >= 0 }
        val resolvedId = payload.id?.takeIf { it > 0L } ?: mylistId
        val isPublicKnown = payload.isPublic != null
        val cloudMylist = CloudMylist(
            id = resolvedId,
            name = payload.name.orEmpty().ifBlank { "マイリスト #$mylistId" },
            description = payload.description.orEmpty(),
            isPublic = payload.isPublic == true,
            itemsCount = total ?: 0,
        )
        return CollectionRawPage(
            items = items.map { it.toRawItem() },
            rawItemCount = items.size,
            totalCount = total,
            hasNext = payload.hasNext,
            hasInvisibleItems = payload.hasInvisibleItems == true,
            metadata = CollectionMetadata.Mylist(
                mylist = cloudMylist,
                isOwned = isOwned,
                isPublicKnown = isPublicKnown,
                defaultSortOrder = parseMylistDefaultSortOrder(payload.defaultSortKey, payload.defaultSortOrder),
            ),
        )
    }

    private fun com.github.stm7128.hycohyco.data.model.CollectionVideoItemDto.toRawItem(): CollectionRawItem {
        val id = itemId?.takeIf { it > 0L }
        return CollectionRawItem(
            video = video?.toVideoSummary()?.copy(cloudItemId = id),
            cloudItemId = id,
            isDeleted = status?.trim()?.equals("deleted", ignoreCase = true) == true,
        )
    }

    private suspend inline fun <T> executeWithRateLimit(sessionGeneration: Long, group: CloudRateLimitGroup, block: () -> T): T {
        rateLimitTracker.checkAllowed(sessionGeneration, group)
        return try {
            block()
        } catch (e: NicoApiException) {
            if (e.statusCode == 429) rateLimitTracker.recordRateLimit(sessionGeneration, group, e.retryAfterSeconds)
            throw e
        }
    }

    private fun ensureMetaSuccess(meta: CloudMetaDto?, endpointName: String) {
        if (meta != null && meta.status !in 200..299) {
            throw NicoApiException(
                statusCode = meta.status,
                message = "[$endpointName] API エラー: ${meta.status} ${meta.errorCode}".trim(),
            )
        }
    }

    private inline fun <reified T> decode(text: String): T =
        NicoApiConstants.sharedJsonParser.decodeFromString(text)

    companion object {
        internal const val DEFAULT_COLLECTION_PAGE_SIZE = 100
        internal const val OWNED_MYLIST_LIST_PAGE_SIZE = 50
    }
}
