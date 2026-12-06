package com.github.stm7128.hycohyco.data.model

import com.github.stm7128.hycohyco.data.api.NicoApiConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * ユーザー詳細 (`v1/users/{userId}`) および投稿動画一覧 (`v3/users/{userId}/videos`) の
 * 直接件数フィールド (`followeeCount`, `followerCount`, `totalCount`) デコード単体テスト。
 */
class NicoUserDetailMappingTest {

    @Test
    fun `ユーザー詳細レスポンスからfolloweeCountとfollowerCountを直接取得できる`() {
        val raw = """
            {
              "meta": { "status": 200 },
              "data": {
                "user": {
                  "id": 4,
                  "nickname": "中の",
                  "description": "テスト",
                  "icons": {
                    "small": "https://img.nicoprofile.nimg.jp/usericon/defaults/blank.jpg",
                    "large": "https://img.nicoprofile.nimg.jp/usericon/defaults/blank.jpg"
                  },
                  "followeeCount": 90,
                  "followerCount": 11206
                }
              }
            }
        """.trimIndent()

        val dto = NicoApiConstants.sharedJsonParser.decodeFromString<UserDetailRootDto>(raw)
        val user = dto.data?.user
        assertNotNull(user)
        assertEquals(90L, user?.followeeCount)
        assertEquals(11206L, user?.followerCount)
    }

    @Test
    fun `投稿動画一覧レスポンスからdataのtotalCountを取得できる`() {
        val raw = """
            {
              "meta": { "status": 200 },
              "data": {
                "totalCount": 142,
                "items": [
                  {
                    "essential": {
                      "id": "sm9",
                      "title": "テスト動画",
                      "registeredAt": "2007-03-06T00:33:00+09:00",
                      "duration": 319
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val dto = NicoApiConstants.sharedJsonParser.decodeFromString<UserVideosRootDto>(raw)
        assertEquals(142, dto.data?.totalCount)
        assertEquals(1, dto.data?.items?.size)
        assertEquals("sm9", dto.data?.items?.firstOrNull()?.essential?.id)
    }
}
