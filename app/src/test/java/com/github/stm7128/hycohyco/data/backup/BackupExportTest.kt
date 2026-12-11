package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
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
}
