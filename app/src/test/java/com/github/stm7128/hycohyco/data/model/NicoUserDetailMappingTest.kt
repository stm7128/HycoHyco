package com.github.stm7128.hycohyco.data.model

import com.github.stm7128.hycohyco.data.api.NicoApiConstants
import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.data.api.NicoUserApiClient
import com.github.stm7128.hycohyco.domain.model.formatRegisteredVersionLabel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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

        val page = NicoUserApiClient.buildUserVideoPage(dto)
        assertEquals(142, page.totalCount)
        assertEquals(1, page.videos.size)
        assertEquals(1, page.rawItemCount)
    }

    @Test
    fun `totalCount欠損時はnullが保持され0件レスポンスの0と区別できる`() {
        val missingTotalRaw = """
            {
              "meta": { "status": 200 },
              "data": {
                "items": [
                  {
                    "essential": {
                      "id": "sm10",
                      "title": "総数欠損動画",
                      "registeredAt": "2025-01-01T00:00:00+09:00",
                      "duration": 120
                    }
                  },
                  {
                    "essential": null
                  }
                ]
              }
            }
        """.trimIndent()
        val missingDto = NicoApiConstants.sharedJsonParser.decodeFromString<UserVideosRootDto>(missingTotalRaw)
        assertNull(missingDto.data?.totalCount)
        val missingPage = NicoUserApiClient.buildUserVideoPage(missingDto)
        assertNull(missingPage.totalCount)
        assertEquals(1, missingPage.videos.size)
        assertEquals(2, missingPage.rawItemCount)

        val zeroRaw = """{ "meta": { "status": 200 }, "data": { "totalCount": 0, "items": [] } }"""
        val zeroDto = NicoApiConstants.sharedJsonParser.decodeFromString<UserVideosRootDto>(zeroRaw)
        val zeroPage = NicoUserApiClient.buildUserVideoPage(zeroDto)
        assertEquals(0, zeroPage.totalCount)
        assertEquals(0, zeroPage.videos.size)
        assertEquals(0, zeroPage.rawItemCount)
    }

    @Test
    fun `空IDとページ内重複を除外しつつ生件数とAPI総数を維持する`() {
        val raw = """
            {
              "meta": { "status": 200 },
              "data": {
                "totalCount": 1,
                "items": [
                  { "essential": { "id": "", "title": "空ID" } },
                  { "essential": { "id": "sm11", "title": "先頭" } },
                  { "essential": { "id": "sm11", "title": "重複" } },
                  { "essential": { "id": "sm12", "title": "2件目" } }
                ]
              }
            }
        """.trimIndent()

        val dto = NicoApiConstants.sharedJsonParser.decodeFromString<UserVideosRootDto>(raw)
        val page = NicoUserApiClient.buildUserVideoPage(dto)
        assertEquals(4, page.rawItemCount)
        assertEquals(1, page.totalCount)
        assertEquals(listOf("sm11", "sm12"), page.videos.map { it.contentId })
        assertEquals("先頭", page.videos.first().title)
    }

    @Test
    fun `data欠損またはmetaエラー時はbuildUserVideoPageが例外を送出する`() {
        assertThrows(IllegalStateException::class.java) {
            NicoUserApiClient.buildUserVideoPage(UserVideosRootDto(meta = CloudMetaDto(200), data = null))
        }
        assertThrows(NicoApiException::class.java) {
            NicoUserApiClient.buildUserVideoPage(
                UserVideosRootDto(meta = CloudMetaDto(400, "INVALID_PARAMETER"), data = UserVideosDataDto())
            )
        }
    }

    @Test
    fun `ユーザー詳細のisPremiumとregisteredVersionが取得変換され括弧は重複しない`() = runBlocking {
        val bodies = ArrayDeque(
            listOf(
                """{"meta":{"status":200},"data":{"user":{"id":139886408,"nickname":"ゲスト","isPremium":true,"registeredVersion":"(Re:turn)","followeeCount":19,"followerCount":0}}}""",
                """{"meta":{"status":200},"data":{"user":{"id":1,"nickname":"古参","isPremium":false,"registeredVersion":"β","followeeCount":0,"followerCount":1}}}""",
                """{"meta":{"status":200},"data":{"user":{"id":2,"nickname":"不明"}}}""",
            )
        )
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    respond(bodies.removeFirst(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        client.use { http ->
            val api = NicoUserApiClient(http)
            val p1 = api.fetchOwnerProfile(139886408L).getOrThrow()
            assertEquals(true, p1.isPremium)
            assertEquals("(Re:turn)", p1.registeredVersion)

            val p2 = api.fetchOwnerProfile(1L).getOrThrow()
            assertEquals(false, p2.isPremium)
            assertEquals("(β)", p2.registeredVersion)

            val p3 = api.fetchOwnerProfile(2L).getOrThrow()
            assertNull(p3.isPremium)
            assertEquals("", p3.registeredVersion)
        }
        assertEquals("", formatRegisteredVersionLabel("  "))
        assertEquals("", formatRegisteredVersionLabel("()"))
        assertEquals("(く)", formatRegisteredVersionLabel(" (く) "))
    }
}
