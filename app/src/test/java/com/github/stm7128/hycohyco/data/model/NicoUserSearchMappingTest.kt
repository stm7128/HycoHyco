package com.github.stm7128.hycohyco.data.model

import com.github.stm7128.hycohyco.data.api.NicoApiConstants
import com.github.stm7128.hycohyco.data.api.NicoUserApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ユーザー検索 (`api.cas.nicovideo.jp/v1/search/users`) DTO マッピングおよび制限値の単体テスト。
 */
class NicoUserSearchMappingTest {

    @Test
    fun `casユーザー検索レスポンスの正常変換とダミーアイコン・不正IDの除外が機能する`() {
        val raw = """
            {
              "meta": { "status": 200, "totalCount": 56500 },
              "data": {
                "users": [
                  {
                    "id": "811012",
                    "nickname": "DECO*27",
                    "icons": {
                      "urls": {
                        "150x150": "https://img.nicoprofile.nimg.jp/usericon/81/811012.jpg",
                        "50x50": "https://example.com"
                      }
                    },
                    "description": "ボカロP",
                    "followerCount": 294602,
                    "videoCount": 117
                  },
                  {
                    "id": "999999",
                    "nickname": "ダミーアイコンのみ",
                    "icons": {
                      "urls": {
                        "50x50": "https://example.com"
                      }
                    },
                    "description": "",
                    "followerCount": 10
                  },
                  {
                    "id": "invalid_id",
                    "nickname": "無効ID",
                    "followerCount": 5
                  }
                ]
              }
            }
        """.trimIndent()

        val profiles = NicoApiConstants.sharedJsonParser
            .decodeFromString<CasUserSearchRootDto>(raw)
            .toDomainProfiles()

        assertEquals(2, profiles.size)
        assertEquals(811012L, profiles[0].id)
        assertEquals("DECO*27", profiles[0].nickname)
        assertEquals("https://img.nicoprofile.nimg.jp/usericon/81/811012.jpg", profiles[0].iconUrl)
        assertEquals(294602L, profiles[0].followerCount)

        assertEquals(999999L, profiles[1].id)
        assertTrue(profiles[1].iconUrl.isEmpty())
    }

    @Test
    fun `casユーザー検索APIの上限limitが25以下に設定されている`() {
        assertTrue(NicoUserApiClient.USER_SEARCH_MAX_LIMIT in 1..25)
        assertEquals(25, NicoUserApiClient.USER_SEARCH_MAX_LIMIT)
    }
}
