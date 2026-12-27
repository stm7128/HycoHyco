package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.NicoStoryboardApiClient
import com.github.stm7128.hycohyco.domain.model.VideoStoryboard
import com.github.stm7128.hycohyco.util.safeLogD

/**
 * 既存 `watchDataCache` を再利用して公式ストーリーボードを取得する補助処理。
 */
internal suspend fun fetchVideoStoryboardWithCache(
    videoId: String,
    watchDataCache: WatchDataCache,
    storyboardApiClient: NicoStoryboardApiClient,
    verifyCookie: suspend () -> String,
): VideoStoryboard? {
    val sessionCookie = verifyCookie()
    val (rootDto, nicosid) = watchDataCache.getWatchData(videoId, userSessionCookie = sessionCookie)
    val payload = rootDto.data ?: return null
    val domand = payload.media?.domand ?: return null
    if (!domand.isStoryboardAvailable) {
        safeLogD("Storyboard", "利用不可(isStoryboardAvailable=false): $videoId")
        return null
    }

    val watchTrackId = payload.client?.watchTrackId.orEmpty()
    val accessRightKey = domand.accessRightKey
    if (watchTrackId.isBlank() || accessRightKey.isBlank()) return null

    val verifiedCookie = verifyCookie()
    val (contentUrl, domandBidCookie) = storyboardApiClient.fetchDomandStoryboardAccessRight(
        videoId = videoId,
        watchTrackId = watchTrackId,
        accessRightKey = accessRightKey,
        nicosid = nicosid,
        userSessionCookie = verifiedCookie,
    )
    val storyboard = storyboardApiClient.fetchStoryboardManifest(
        videoId = videoId,
        contentUrl = contentUrl,
        domandBidCookie = domandBidCookie,
    )
    safeLogD("Storyboard", "取得完了: $videoId sheets=${storyboard?.sheetUrls?.size ?: 0} intervalMs=${storyboard?.intervalMs ?: 0}")
    return storyboard
}
