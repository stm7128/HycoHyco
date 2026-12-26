package com.github.stm7128.hycohyco.data.backup

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupPlaybackStatsValidationTest {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `再生統計を含むバックアップを書き出して再読込できる`() {
        val raw = BackupRootDto(
            playbackStats = listOf(
                BackupPlaybackStatsDto(
                    watchDate = "2026-12-20",
                    videoId = "sm9",
                    watchDurationMs = 120_000L,
                    playCount = 2,
                ),
                BackupPlaybackStatsDto(
                    watchDate = "2026-12-21",
                    videoId = "so12345",
                    watchDurationMs = 45_000L,
                    playCount = 1,
                ),
            ),
        )

        val (bytes, exported) = encodeBackupForExportWithReport(json, raw, emptyList())
        assertEquals(0, exported.report.excludedItemCount)
        assertEquals(0, exported.report.adjustedFieldCount)

        val reimported = decodePreparedBackupForImport(json, bytes.size.toLong()) { bytes.inputStream() }
        assertTrue(reimported.presentSections.playbackStats)
        assertEquals(raw.playbackStats, reimported.root.playbackStats)
        val preview = buildBackupImportPreview(reimported)
        assertEquals(2, preview.playbackStatsCount)
    }

    @Test
    fun `旧版JSONにplaybackStatsが無い場合は未含有として既存統計維持扱いになる`() {
        val legacyJson = """{"version":1,"watchHistory":[{"videoId":"sm9","title":"動画"}]}"""
        val prepared = decodePreparedBackupForImport(json, legacyJson.encodeToByteArray().size.toLong()) {
            legacyJson.byteInputStream()
        }

        assertTrue(prepared.presentSections.watchHistory)
        assertFalse(prepared.presentSections.playbackStats)
        assertTrue(prepared.root.playbackStats.isEmpty())

        val preview = buildBackupImportPreview(prepared)
        val rows = buildBackupImportConfirmRows(preview, preview.presentSections)
        val statsRow = rows.first { it.kind == BackupImportSectionKind.PLAYBACK_STATS }
        assertFalse(statsRow.present)
        assertFalse(statsRow.checked)
        assertEquals("未含有（維持）", statsRow.detail)
    }

    @Test
    fun `再生統計の不正動画IDと不正日付と空行を除外し範囲外値をクランプする`() {
        val rawJson = """
            {
              "version": 1,
              "playbackStats": [
                {"watchDate":"2026-12-25","videoId":"sm9","watchDurationMs":100000,"playCount":3},
                {"watchDate":"2026-12-25","videoId":"../bad","watchDurationMs":5000,"playCount":1},
                {"watchDate":"2026-13-01","videoId":"sm1","watchDurationMs":5000,"playCount":1},
                {"watchDate":"1999-12-31","videoId":"sm2","watchDurationMs":5000,"playCount":1},
                {"watchDate":"2100-01-02","videoId":"sm3","watchDurationMs":5000,"playCount":1},
                {"watchDate":"2026-12-25","videoId":"sm4","watchDurationMs":0,"playCount":0},
                {"watchDate":"2026-12-25","videoId":"sm5","watchDurationMs":-100,"playCount":-2},
                {"watchDate":"2000-01-01","videoId":"nm12","watchDurationMs":999999999,"playCount":200000},
                {"watchDate":"2100-01-01","videoId":"123","watchDurationMs":-50,"playCount":1}
              ]
            }
        """.trimIndent()
        val bytes = rawJson.encodeToByteArray()
        val prepared = decodePreparedBackupForImport(json, bytes.size.toLong()) { bytes.inputStream() }

        assertEquals(
            listOf(
                BackupPlaybackStatsDto("2026-12-25", "sm9", 100_000L, 3),
                BackupPlaybackStatsDto("2000-01-01", "nm12", MAX_BACKUP_PLAYBACK_STATS_DURATION_MS, MAX_BACKUP_PLAYBACK_STATS_PLAY_COUNT),
                BackupPlaybackStatsDto("2100-01-01", "123", 0L, 1),
            ),
            prepared.root.playbackStats,
        )
        // 不正ID 1 + 不正/範囲外日付 3 + 空行 2（0/0 および負数クランプ後の 0/0）
        assertEquals(6, prepared.sectionReports.playbackStats.excludedItemCount)
        // sm5 の duration/playCount + nm12 の duration/playCount + 123 の duration
        assertEquals(5, prepared.sectionReports.playbackStats.adjustedFieldCount)
        val reasons = prepared.sectionReports.playbackStats.exclusionReasons
        assertTrue(reasons.any { it.contains("不正な動画ID(再生統計):1件") })
        assertTrue(reasons.any { it.contains("不正な日付(再生統計):3件") })
        assertTrue(reasons.any { it.contains("空の再生統計行:2件") })
        assertTrue(reasons.any { it.contains("再生統計の範囲補正:5件") })
    }

    @Test
    fun `再生統計件数をMAX_BACKUP_RECORDSへ合算して上限超過を拒否する`() {
        val stats = List(MAX_BACKUP_RECORDS) {
            """{"watchDate":"2026-12-25","videoId":"sm$it","watchDurationMs":1000,"playCount":1}"""
        }.joinToString(",")
        val atLimit = """{"version":1,"playbackStats":[$stats]}""".encodeToByteArray()
        assertEquals(
            MAX_BACKUP_RECORDS,
            decodePreparedBackupForImport(json, atLimit.size.toLong()) { atLimit.inputStream() }.root.playbackStats.size,
        )

        val overLimit = """{"version":1,"watchHistory":[{"videoId":"sm1"}],"playbackStats":[$stats]}""".encodeToByteArray()
        assertThrows(IllegalArgumentException::class.java) {
            decodePreparedBackupForImport(json, overLimit.size.toLong()) { overLimit.inputStream() }
        }
    }

    @Test
    fun `再生統計未選択時は統計の除外補正理由をレポートへ混入させない`() {
        val rawJson = """
            {
              "version": 1,
              "watchHistory": [{"videoId":"sm9","title":"OK"}],
              "playbackStats": [{"watchDate":"bad-date","videoId":"sm9","watchDurationMs":1000,"playCount":1}]
            }
        """.trimIndent()
        val bytes = rawJson.encodeToByteArray()
        val prepared = decodePreparedBackupForImport(json, bytes.size.toLong()) { bytes.inputStream() }
        val preview = buildBackupImportPreview(prepared)

        val historyOnly = BackupImportSections.NONE.copy(watchHistory = true)
        val historyReport = preview.validationReportFor(historyOnly)
        assertEquals(0, historyReport.excludedItemCount)
        assertEquals(0, historyReport.adjustedFieldCount)
        val message = buildBackupImportConfirmMessage(preview, historyOnly)
        assertTrue(message.contains("視聴履歴 1 件（統合）"))
        assertTrue(message.contains("維持対象:") && message.contains("再生統計"))
        assertFalse(message.contains("不正な日付(再生統計)"))

        val statsOnly = BackupImportSections.NONE.copy(playbackStats = true)
        val statsReport = preview.validationReportFor(statsOnly)
        assertEquals(1, statsReport.excludedItemCount)
        assertTrue(statsReport.exclusionReasons.any { it.contains("不正な日付(再生統計):1件") })
    }

    @Test
    fun `watchHourの検証と時間帯別上限クランプおよび動画メタデータ往復を検証する`() {
        val rawJson = """
            {
              "version": 1,
              "playbackStats": [
                {"watchDate":"2026-12-25","watchHour":14,"videoId":"sm9","watchDurationMs":9999999,"playCount":2},
                {"watchDate":"2026-12-25","watchHour":-1,"videoId":"sm10","watchDurationMs":999999999,"playCount":1},
                {"watchDate":"2026-12-25","watchHour":-2,"videoId":"sm11","watchDurationMs":1000,"playCount":1},
                {"watchDate":"2026-12-25","watchHour":24,"videoId":"sm12","watchDurationMs":1000,"playCount":1}
              ],
              "playbackStatsVideoMeta": [
                {
                  "videoId": "sm9",
                  "title": "${"あ".repeat(320)}",
                  "thumbnailUrl": "http://insecure.example/t.jpg",
                  "ownerId": -5,
                  "ownerName": "${"投".repeat(120)}",
                  "genre": "${"ジ".repeat(80)}",
                  "tags": ["  タグ1  ", "タグ1", "", ${List(25) { "\"${it}_${"タ".repeat(70)}\"" }.joinToString(",")}],
                  "contentType": "SHORT",
                  "durationSec": -10,
                  "updatedAt": -20
                },
                {"videoId": "../invalid", "title": "除外対象"}
              ]
            }
        """.trimIndent()
        val bytes = rawJson.encodeToByteArray()
        val prepared = decodePreparedBackupForImport(json, bytes.size.toLong()) { bytes.inputStream() }

        assertEquals(
            listOf(
                BackupPlaybackStatsDto("2026-12-25", "sm9", MAX_BACKUP_PLAYBACK_STATS_HOUR_DURATION_MS, 2, watchHour = 14),
                BackupPlaybackStatsDto("2026-12-25", "sm10", MAX_BACKUP_PLAYBACK_STATS_DURATION_MS, 1, watchHour = -1),
            ),
            prepared.root.playbackStats,
        )
        val meta = prepared.root.playbackStatsVideoMeta.single()
        assertEquals("sm9", meta.videoId)
        assertEquals(MAX_BACKUP_STATS_META_TITLE_LENGTH, meta.title.length)
        assertEquals("", meta.thumbnailUrl)
        assertEquals(0L, meta.ownerId)
        assertEquals(MAX_BACKUP_STATS_META_OWNER_LENGTH, meta.ownerName.length)
        assertEquals(MAX_BACKUP_STATS_META_GENRE_LENGTH, meta.genre.length)
        assertEquals(MAX_BACKUP_STATS_META_TAGS, meta.tags.size)
        assertTrue(meta.tags.all { it.length <= MAX_BACKUP_STATS_META_TAG_LENGTH })
        assertEquals("short", meta.contentType)
        assertEquals(0L, meta.durationSec)
        assertEquals(0L, meta.updatedAt)

        val reasons = prepared.sectionReports.playbackStats.exclusionReasons
        assertTrue(reasons.any { it.contains("不正な時間帯(再生統計):2件") })
        assertTrue(reasons.any { it.contains("不正な動画ID(再生統計メタ):1件") })
        assertTrue(reasons.any { it.contains("再生統計メタの補正:1件") })
    }

    @Test
    fun `メタデータのみ含有するバックアップでも再生統計セクションが有効になり全8セクションを維持する`() {
        val metaOnly = """
            {
              "version": 1,
              "playbackStatsVideoMeta": [
                {
                  "videoId": "sm9",
                  "title": "テスト",
                  "thumbnailUrl": "https://nicovideo.cdn.nimg.jp/thumbnails/9/9.jpg",
                  "ownerId": 42,
                  "ownerName": "作者",
                  "genre": "音楽",
                  "tags": ["ボカロ"],
                  "contentType": "long",
                  "durationSec": 180,
                  "updatedAt": 1700000000000
                }
              ]
            }
        """.trimIndent().encodeToByteArray()
        val prepared = decodePreparedBackupForImport(json, metaOnly.size.toLong()) { metaOnly.inputStream() }
        assertTrue(prepared.presentSections.playbackStats)
        assertEquals(1, prepared.root.playbackStatsVideoMeta.size)
        val preview = buildBackupImportPreview(prepared)
        assertEquals(8, buildBackupImportConfirmRows(preview, preview.presentSections).size)
    }

    @Test
    fun `動画メタデータ件数もMAX_BACKUP_RECORDSへ合算して上限超過を拒否する`() {
        val metas = List(MAX_BACKUP_RECORDS) { """{"videoId":"sm$it","title":"t"}""" }.joinToString(",")
        val overLimit = """{"version":1,"playbackStats":[{"watchDate":"2026-12-25","videoId":"sm1","watchDurationMs":1000,"playCount":1}],"playbackStatsVideoMeta":[$metas]}""".encodeToByteArray()
        assertThrows(IllegalArgumentException::class.java) {
            decodePreparedBackupForImport(json, overLimit.size.toLong()) { overLimit.inputStream() }
        }
    }
}
