package com.github.stm7128.hycohyco.data.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * コンテンツツリー (親作品・子作品) DTO マッピング単体テスト
 */
class NicoCommonsDtoMappingTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `親作品子作品レスポンスのvisibleフィルタと動画判定が正しくマッピングされる`() {
        val raw = """
            {
              "meta": { "status": 200 },
              "data": {
                "parents": {
                  "total": 2,
                  "contents": [
                    {
                      "id": 101,
                      "globalId": "nc99999",
                      "contentKind": "commons",
                      "visibleStatus": "visible",
                      "title": "効果音素材",
                      "thumbnailURL": "https://commons.nicovideo.jp/thumb.jpg",
                      "watchURL": "https://commons.nicovideo.jp/material/nc99999"
                    },
                    {
                      "id": 102,
                      "globalId": "sm10",
                      "contentKind": "video",
                      "visibleStatus": "hidden",
                      "title": "非表示動画"
                    }
                  ]
                },
                "children": {
                  "total": 1,
                  "contents": [
                    {
                      "id": 201,
                      "globalId": "sm47033282",
                      "contentKind": "video",
                      "visibleStatus": "visible",
                      "title": "派生動画タイトル",
                      "watchURL": "https://www.nicovideo.jp/watch/sm47033282"
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val domain = json.decodeFromString<CommonsRelativesRootDto>(raw).toDomain()
        assertEquals(2, domain.parentsTotal)
        assertEquals(1, domain.parents.size)
        assertEquals("nc99999", domain.parents[0].globalId)
        assertFalse(domain.parents[0].isPlayableVideo)
        assertEquals("コモンズ", domain.parents[0].kindLabel)

        assertEquals(1, domain.childrenTotal)
        assertEquals(1, domain.children.size)
        assertEquals("sm47033282", domain.children[0].globalId)
        assertTrue(domain.children[0].isPlayableVideo)
        assertEquals("動画", domain.children[0].kindLabel)
    }

    @Test
    fun `ページングDTOのhasMoreとoffset計算が正しく機能する`() {
        val bucket = CommonsBucketDto(
            total = 25,
            contents = List(20) { idx ->
                CommonsTreeItemDto(
                    id = idx.toLong() + 1,
                    globalId = "sm${100 + idx}",
                    contentKind = "video",
                    visibleStatus = "visible",
                    title = "Video $idx"
                )
            }
        )
        val page0 = bucket.toDomainPage(offset = 0)
        assertTrue(page0.hasMore)
        assertEquals(20, page0.items.size)

        val lastBucket = CommonsBucketDto(
            total = 25,
            contents = List(5) { idx ->
                CommonsTreeItemDto(
                    id = idx.toLong() + 21,
                    globalId = "im${200 + idx}",
                    contentKind = "seiga",
                    visibleStatus = "visible",
                    title = "Illust $idx"
                )
            }
        )
        val page1 = lastBucket.toDomainPage(offset = 20)
        assertFalse(page1.hasMore)
        assertEquals("静画", page1.items[0].kindLabel)
    }

    @Test
    fun `非表示アイテムを含むページでもnextOffsetが取得元件数基準で算出される`() {
        val allHiddenBucket = CommonsBucketDto(
            total = 25,
            contents = List(20) { idx ->
                CommonsTreeItemDto(
                    id = idx.toLong() + 1,
                    globalId = "sm${300 + idx}",
                    contentKind = "video",
                    visibleStatus = "hidden",
                    title = "Hidden $idx"
                )
            }
        )
        val hiddenPage = allHiddenBucket.toDomainPage(offset = 0)
        assertEquals(0, hiddenPage.items.size)
        assertTrue(hiddenPage.hasMore)
        assertEquals(20, hiddenPage.nextOffset)

        val mixedBucket = CommonsBucketDto(
            total = 35,
            contents = List(20) { idx ->
                CommonsTreeItemDto(
                    id = idx.toLong() + 40,
                    globalId = "sm${400 + idx}",
                    contentKind = "video",
                    visibleStatus = if (idx < 15) "hidden" else "visible",
                    title = "Mixed $idx"
                )
            }
        )
        val mixedPage = mixedBucket.toDomainPage(offset = 10)
        assertEquals(5, mixedPage.items.size)
        assertTrue(mixedPage.hasMore)
        assertEquals(30, mixedPage.nextOffset)
    }
}
