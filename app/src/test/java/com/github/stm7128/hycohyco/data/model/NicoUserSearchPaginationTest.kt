package com.github.stm7128.hycohyco.data.model

import com.github.stm7128.hycohyco.data.api.NicoApiConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ユーザー検索 (`api.cas.nicovideo.jp/v1/search/users`) のページネーション判定
 * (`toUserSearchPage`: `hasMore` / `nextOffset` / `totalCount`) の単体テスト。
 */
class NicoUserSearchPaginationTest {

    private fun buildJson(totalCountJson: String, ids: List<String>): String {
        val users = ids.joinToString(",") { """{ "id": "$it", "nickname": "user$it" }""" }
        return """{ "meta": { "status": 200$totalCountJson }, "data": { "users": [$users] } }"""
    }

    private fun decode(raw: String): CasUserSearchRootDto =
        NicoApiConstants.sharedJsonParser.decodeFromString(raw)

    @Test
    fun `totalCountが残っている間はhasMoreがtrueでnextOffsetが生件数分進む`() {
        val ids = (1..25).map { it.toString() }
        val page = decode(buildJson(", \"totalCount\": 60", ids)).toUserSearchPage(offset = 0, limit = 25)

        assertEquals(25, page.users.size)
        assertEquals(25, page.nextOffset)
        assertEquals(60, page.totalCount)
        assertTrue(page.hasMore)
    }

    @Test
    fun `nextOffsetがtotalCountに到達したらhasMoreがfalseになる`() {
        val ids = (51..60).map { it.toString() }
        val page = decode(buildJson(", \"totalCount\": 60", ids)).toUserSearchPage(offset = 50, limit = 25)

        assertEquals(10, page.users.size)
        assertEquals(60, page.nextOffset)
        assertFalse(page.hasMore)
    }

    @Test
    fun `不正IDを除外しても生件数でnextOffsetを進める`() {
        val ids = listOf("1", "invalid", "3")
        val page = decode(buildJson(", \"totalCount\": 100", ids)).toUserSearchPage(offset = 25, limit = 25)

        assertEquals(2, page.users.size)
        assertEquals(28, page.nextOffset)
        assertTrue(page.hasMore)
    }

    @Test
    fun `totalCountが無い場合はlimit件ちょうどでのみhasMoreがtrueになる`() {
        val full = decode(buildJson("", (1..25).map { it.toString() })).toUserSearchPage(offset = 0, limit = 25)
        assertNull(full.totalCount)
        assertTrue(full.hasMore)

        val partial = decode(buildJson("", (1..24).map { it.toString() })).toUserSearchPage(offset = 0, limit = 25)
        assertFalse(partial.hasMore)
    }

    @Test
    fun `結果が0件の場合はhasMoreがfalseでnextOffsetが据え置かれる`() {
        val page = decode(buildJson(", \"totalCount\": 500", emptyList())).toUserSearchPage(offset = 100, limit = 25)

        assertTrue(page.users.isEmpty())
        assertEquals(100, page.nextOffset)
        assertFalse(page.hasMore)
    }
}
