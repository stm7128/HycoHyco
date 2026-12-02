package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.CommonsRelativesRootDto
import com.github.stm7128.hycohyco.data.model.CommonsSingleSideRootDto
import com.github.stm7128.hycohyco.data.model.toDomain
import com.github.stm7128.hycohyco.data.model.toDomainPage
import com.github.stm7128.hycohyco.domain.model.ContentTreePage
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter

/**
 * ニコニ・コモンズ コンテンツツリー（親作品・子作品）API クライアント
 */
class NicoCommonsApiClient(
    private val httpClient: HttpClient = HycoHttpClientProvider.sharedKtorClient
) {
    companion object {
        private const val BASE_URL = "https://public-api.commons.nicovideo.jp/v1/tree"
        private const val SORT_LATEST_FIRST = "-id"
    }

    /**
     * 指定コンテンツ ID の親作品・子作品プレビューを一括取得する
     */
    suspend fun fetchRelatives(
        videoId: String,
        limit: Int = 10
    ): Result<ContentTreeRelatives> = suspendRunCatching {
        val safeId = videoId.trim()
        val response = httpClient.get("$BASE_URL/$safeId/relatives") {
            parameter("with_meta", 1)
            parameter("_limit", limit.coerceIn(1, 50))
            parameter("_sort", SORT_LATEST_FIRST)
            header("User-Agent", NicoApiConstants.USER_AGENT)
            header("Accept", "application/json")
        }
        response.ensureSuccess("fetchContentTreeRelatives")
        response.body<CommonsRelativesRootDto>().toDomain()
    }

    /**
     * 親作品または子作品の一覧をページング取得する
     */
    suspend fun fetchRelativesPage(
        videoId: String,
        isParents: Boolean,
        offset: Int = 0,
        limit: Int = 20
    ): Result<ContentTreePage> = suspendRunCatching {
        val safeId = videoId.trim()
        val sidePath = if (isParents) "parents" else "children"
        val safeOffset = offset.coerceAtLeast(0)
        val response = httpClient.get("$BASE_URL/$safeId/relatives/$sidePath") {
            parameter("with_meta", 1)
            parameter("_limit", limit.coerceIn(1, 50))
            parameter("_offset", safeOffset)
            parameter("_sort", SORT_LATEST_FIRST)
            header("User-Agent", NicoApiConstants.USER_AGENT)
            header("Accept", "application/json")
        }
        response.ensureSuccess("fetchContentTreePage")
        val root = response.body<CommonsSingleSideRootDto>()
        val bucket = if (isParents) root.data?.parents else root.data?.children
        bucket?.toDomainPage(safeOffset) ?: ContentTreePage()
    }
}
