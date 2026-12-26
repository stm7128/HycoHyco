package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import java.io.ByteArrayOutputStream
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupExportTest {
    @Test
    fun `31件以上の検索履歴をピン留めと日時も含めて書き出す`() {
        val history = List(35) { index ->
            SearchHistoryItem(
                keyword = "検索履歴 ${index + 1}",
                isPinned = index < 2,
                searchedAt = 100L - index,
            )
        }

        val bytes = encodeBackupForExport(Json, BackupRootDto(), history)
        val exported = Json.decodeFromString<BackupRootDto>(bytes.decodeToString())

        assertEquals(
            history.map { BackupSearchHistoryDto(it.keyword, it.isPinned, it.searchedAt) },
            exported.searchHistory,
        )
    }

    @Test
    fun `SAF書き出しはwtモードを優先し例外やnull時のみwへフォールバックする`() {
        val modesOk = mutableListOf<String>()
        val wtStream = ByteArrayOutputStream()
        val chosenOk = openTruncatingOutputStream { mode ->
            modesOk += mode
            if (mode == "wt") wtStream else ByteArrayOutputStream()
        }
        assertEquals(listOf("wt"), modesOk)
        assertTrue(chosenOk === wtStream)

        val modesEx = mutableListOf<String>()
        val fallbackEx = ByteArrayOutputStream()
        val chosenEx = openTruncatingOutputStream { mode ->
            modesEx += mode
            if (mode == "wt") throw IllegalArgumentException("wt unsupported") else fallbackEx
        }
        assertEquals(listOf("wt", "w"), modesEx)
        assertTrue(chosenEx === fallbackEx)

        val modesNull = mutableListOf<String>()
        val fallbackNull = ByteArrayOutputStream()
        val chosenNull = openTruncatingOutputStream { mode ->
            modesNull += mode
            if (mode == "wt") null else fallbackNull
        }
        assertEquals(listOf("wt", "w"), modesNull)
        assertTrue(chosenNull === fallbackNull)

        assertThrows(IllegalStateException::class.java) {
            openTruncatingOutputStream { null }
        }
    }

    @Test
    fun `視聴履歴contentTypeは往復保存され旧形式や未知値はUNKNOWNへ正規化される`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val root = BackupRootDto(
            watchHistory = listOf(
                BackupWatchHistoryDto(videoId = "sm1", contentType = "SHORT"),
                BackupWatchHistoryDto(videoId = "sm2", contentType = "LONG"),
                BackupWatchHistoryDto(videoId = "sm3", contentType = "invalid_type"),
            ),
        )
        val bytes = encodeBackupForExport(json, root, emptyList())
        val prepared = decodePreparedBackupForImport(json, bytes.size.toLong()) { bytes.inputStream() }
        assertEquals(
            listOf("SHORT", "LONG", "UNKNOWN"),
            prepared.root.watchHistory.map { it.contentType },
        )

        val legacyRaw = """{"version":1,"watchHistory":[{"videoId":"smOld"},{"videoId":"smBad","contentType":"BOGUS"},{"videoId":"smLower","contentType":"short"}]}"""
        val legacy = decodePreparedBackupForImport(json, legacyRaw.length.toLong()) { legacyRaw.byteInputStream() }
        assertEquals(listOf("UNKNOWN", "UNKNOWN", "SHORT"), legacy.root.watchHistory.map { it.contentType })
        assertEquals(2, legacy.sectionReports.watchHistory.adjustedFieldCount)
    }

    @Test
    fun `トップレベルが明示的nullのセクションは未含有扱いで安全にデコードされる`() {
        val json = Json { ignoreUnknownKeys = true }
        val raw = """{"version":1,"themeSettings":{"isAmoledBlack":true},"playbackStats":null,"watchHistory":null,"playlists":null}"""
        val prepared = decodePreparedBackupForImport(json, raw.length.toLong()) { raw.byteInputStream() }
        assertTrue(prepared.presentSections.themeSettings)
        assertFalse(prepared.presentSections.playbackStats)
        assertFalse(prepared.presentSections.watchHistory)
        assertFalse(prepared.presentSections.playlists)
        assertTrue(prepared.root.themeSettings.isAmoledBlack)
        assertTrue(prepared.root.playbackStats.isEmpty())
    }
}
