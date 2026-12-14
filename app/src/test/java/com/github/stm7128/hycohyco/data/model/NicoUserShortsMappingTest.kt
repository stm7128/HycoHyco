package com.github.stm7128.hycohyco.data.model

import com.github.stm7128.hycohyco.data.api.NicoUserApiClient
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ユーザー投稿ショート一覧（/v3/users/{userId}/videos?selectContentType=short）DTO と
 * [CloudVideoItemDto.toVideoSummary] マッピングの単体テスト。
 */
class NicoUserShortsMappingTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Test
    fun userVideosRootDto_decodesUserShortsWithContentTypeAndShortUrl() {
        val rawJson = """
            {
              "meta": { "status": 200 },
              "data": {
                "totalCount": 19,
                "items": [
                  {
                    "essential": {
                      "type": "essential",
                      "id": "ss46873033",
                      "contentType": "short",
                      "title": "テストショート",
                      "registeredAt": "2026-10-02T13:11:33+09:00",
                      "count": { "view": 2283, "comment": 17, "mylist": 1, "like": 78 },
                      "thumbnail": {
                        "url": "https://example.com/thumb",
                        "middleUrl": "https://example.com/thumb.M",
                        "largeUrl": "https://example.com/thumb.L",
                        "shortUrl": "https://example.com/short_9x16.webp"
                      },
                      "duration": 141,
                      "owner": { "id": "124638010", "name": "投稿者A", "ownerType": "user" }
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val root = json.decodeFromString<UserVideosRootDto>(rawJson)
        assertEquals(19, root.data?.totalCount)

        val page = NicoUserApiClient.buildUserVideoPage(root)
        assertEquals(19, page.totalCount)
        assertEquals(1, page.rawItemCount)

        val summary = page.videos.single()
        assertEquals("ss46873033", summary.contentId)
        assertEquals("short", summary.contentType)
        assertTrue(summary.isShort)
        assertEquals("https://example.com/thumb.L", summary.thumbnailUrl)
        assertEquals("https://example.com/short_9x16.webp", summary.shortThumbnailUrl)
        assertEquals("投稿者A", summary.ownerName)
        assertEquals("124638010", summary.ownerId)
    }

    @Test
    fun toVideoSummary_infersShortFromSsIdAndFallsBackToShortUrl() {
        val shortDto = CloudVideoItemDto(
            id = "ss9999",
            title = "フォールバック確認",
            thumbnail = WatchThumbnailDto(shortUrl = "https://example.com/short_only.webp"),
            contentType = null
        )
        val longDto = CloudVideoItemDto(
            id = "sm1234",
            title = "通常動画",
            thumbnail = WatchThumbnailDto(url = "https://example.com/normal.jpg"),
            contentType = "long"
        )

        val shortSummary = shortDto.toVideoSummary()
        assertEquals("short", shortSummary.contentType)
        assertTrue(shortSummary.isShort)
        assertEquals("https://example.com/short_only.webp", shortSummary.thumbnailUrl)
        assertEquals("https://example.com/short_only.webp", shortSummary.shortThumbnailUrl)

        val longSummary = longDto.toVideoSummary()
        assertEquals("long", longSummary.contentType)
        assertFalse(longSummary.isShort)
        assertEquals("https://example.com/normal.jpg", longSummary.thumbnailUrl)
    }

    @Test
    fun toVideoSummary_fallsBackAcrossBlankThumbnailUrlsToShortUrlAndLegacyShort() {
        val shortUrlFallback = CloudVideoItemDto(
            id = "ss7777",
            title = "空文字フォールバック",
            thumbnail = WatchThumbnailDto(
                largeUrl = "",
                middleUrl = " ",
                url = "",
                shortUrl = "https://example.com/short_fb.webp"
            ),
            contentType = "short"
        ).toVideoSummary()

        assertEquals("https://example.com/short_fb.webp", shortUrlFallback.thumbnailUrl)
        assertEquals("https://example.com/short_fb.webp", shortUrlFallback.shortThumbnailUrl)

        val legacyShortFallback = CloudVideoItemDto(
            id = "ss8888",
            title = "旧shortフィールドフォールバック",
            thumbnail = WatchThumbnailDto(
                largeUrl = "",
                url = "",
                shortUrl = "",
                short = "https://example.com/short_legacy.webp"
            ),
            contentType = "short"
        ).toVideoSummary()

        assertEquals("https://example.com/short_legacy.webp", legacyShortFallback.thumbnailUrl)
        assertEquals("https://example.com/short_legacy.webp", legacyShortFallback.shortThumbnailUrl)
    }
}
