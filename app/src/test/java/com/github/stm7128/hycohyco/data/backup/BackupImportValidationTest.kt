package com.github.stm7128.hycohyco.data.backup

import java.io.InputStream
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupImportValidationTest {
    @Test
    fun `同じ接頭辞を持つ長すぎるプレイリストIDは拒否する`() {
        val prefix = "a".repeat(MAX_BACKUP_ID_LENGTH)
        val valid = read("""{"version":1,"playlists":[{"id":"$prefix","title":"境界値"}]}""")
        assertEquals(prefix, valid.playlists.single().id)
        assertThrows(IllegalArgumentException::class.java) {
            read("""{"version":1,"playlists":[{"id":"${prefix}1","title":"a"},{"id":"${prefix}2","title":"b"}]}""")
        }
    }

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `申告サイズが上限を超えるとストリームを開く前に拒否する`() {
        assertThrows(IllegalArgumentException::class.java) {
            decodeBackupForImport(json, MAX_BACKUP_BYTES + 1L) { error("ストリームを開いてはいけない") }
        }
    }

    @Test
    fun `サイズ不明または過少申告でも実際に読み取る量を上限の次の1バイトまでに抑える`() {
        for (declaredSize in listOf(-1L, 4L)) {
            val input = RepeatedSpaceInput()
            assertThrows(IllegalArgumentException::class.java) {
                decodeBackupForImport(json, declaredSize) { input }
            }
            assertEquals(MAX_BACKUP_BYTES + 1, input.bytesRead)
            assertTrue(input.closed)
        }
    }

    @Test
    fun `バージョン1の旧形式とUTF8の設定値を受理する`() {
        val backup = """{"version":1,"themeSettings":{"isAmoledBlack":true},"searchHistory":[{"keyword":"日本語"}]}"""
        val root = read(backup)

        assertTrue(root.themeSettings.isBlurEnabled)
        assertTrue(root.themeSettings.isAmoledBlack)
        assertEquals("日本語", root.searchHistory.single().keyword)
    }

    @Test
    fun `未知キーを無視し未含有セクションをfalseのまま保持する`() {
        val rawJson = """{"version":1,"unknownKey":"ignored","futureSection":{"a":1},"themeSettings":{"isAmoledBlack":true}}"""
        val prepared = decodePreparedBackupForImport(json, rawJson.length.toLong()) { rawJson.byteInputStream() }
        assertTrue(prepared.presentSections.themeSettings)
        assertFalse(prepared.presentSections.playerSettings)
        assertFalse(prepared.presentSections.danmakuSettings)
        assertFalse(prepared.presentSections.ngConfig)
        assertFalse(prepared.presentSections.watchedTags)
        assertFalse(prepared.presentSections.playlists)
        assertFalse(prepared.presentSections.watchHistory)
        assertFalse(prepared.presentSections.searchHistory)
        assertFalse(prepared.presentSections.playbackStats)
        assertTrue(prepared.root.themeSettings.isAmoledBlack)
    }

    @Test
    fun `未対応の形式バージョンを拒否する`() {
        for (version in listOf(0, 2)) {
            assertThrows(IllegalArgumentException::class.java) { read("""{"version":$version}""") }
        }
    }

    @Test
    fun `プレイリストの所属動画と履歴を合算して上限を超える場合は拒否する`() {
        val videos = List(MAX_BACKUP_RECORDS - 1) { """{"videoId":"sm$it"}""" }.joinToString(",")
        val playlists = """"playlists":[{"items":[$videos]}]"""
        assertEquals(MAX_BACKUP_RECORDS - 1, read("{$playlists}").playlists.single().items.size)
        assertThrows(IllegalArgumentException::class.java) {
            read("""{$playlists,"watchHistory":[{"videoId":"sm1"}]}""")
        }
    }

    @Test
    fun `NG設定の各リストの合計が上限を超える場合は拒否する`() {
        val words = List(MAX_BACKUP_NG_ENTRIES) { "\"例$it\"" }.joinToString(",")
        val root = read("""{"ngConfig":{"ngWords":[$words]}}""")
        assertFalse(root.ngConfig.ngWords.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            read("""{"ngConfig":{"ngWords":[$words],"ngUserIds":["1"]}}""")
        }
    }

    @Test
    fun `動画 ID が不正な項目を除き画像 URL だけが不正なら動画を保持する`() {
        val root = read(
            """
            {
                "playlists": [{"items": [
                    {"videoId": "sm9", "thumbnailUrl": "https://nicovideo.cdn.nimg.jp/image.jpg"},
                    {"videoId": "../sm9", "thumbnailUrl": "https://example.test/image.jpg"},
                    {"videoId": "so123", "thumbnailUrl": "http://example.test/image.jpg"}
                ]}],
                "watchHistory": [
                    {"videoId": "", "thumbnailUrl": "https://example.test/image.jpg"},
                    {"videoId": "nm12"},
                    {"videoId": "123", "thumbnailUrl": "https://user@images.example.test/a"}
                ]
            }
            """.trimIndent(),
        )
        val items = root.playlists.single().items
        assertEquals(listOf("sm9", "so123"), items.map { it.videoId })
        assertEquals(listOf("https://nicovideo.cdn.nimg.jp/image.jpg", ""), items.map { it.thumbnailUrl })
        assertEquals(listOf("nm12", "123"), root.watchHistory.map { it.videoId })
        assertTrue(root.watchHistory.all { it.thumbnailUrl.isEmpty() })
    }

    @Test
    fun `画像接続先と文字列長とシーク秒数を適用前に補正する`() {
        val longTitle = "題".repeat(MAX_BACKUP_TITLE_LENGTH + 1)
        val longUrl = "https://nicovideo.jp/" + "a".repeat(MAX_BACKUP_THUMBNAIL_URL_LENGTH)
        val root = read(
            """{"playerSettings":{"doubleTapSeekSeconds":999},"playlists":[{"items":[{"videoId":"sm1","title":"$longTitle","thumbnailUrl":"https://example.test/a"},{"videoId":"sm2","thumbnailUrl":"$longUrl"}]}]}""",
        )
        assertEquals(MAX_BACKUP_TITLE_LENGTH, root.playlists.single().items.first().title.length)
        assertTrue(root.playlists.single().items.all { it.thumbnailUrl.isEmpty() })
        assertEquals(60, root.playerSettings.doubleTapSeekSeconds)
    }

    @Test
    fun `選択項目限定の除外補正サマリと有効NG正規表現合算と確認行モデルが整合する`() {
        val rawJson =
            """
            {
              "version": 1,
              "danmakuSettings": { "alpha": 2.5 },
              "ngConfig": { "ngRegexPatterns": ["valid.*", "(a+)+"] },
              "playlists": [{ "id": "p1", "title": "P", "items": [{ "videoId": "../bad" }, { "videoId": "sm9" }] }]
            }
            """.trimIndent()
        val prepared = decodePreparedBackupForImport(json, rawJson.length.toLong()) { rawJson.byteInputStream() }
        val preview = buildBackupImportPreview(prepared)

        // 本番プレビュー構築関数経由で有効な NG 正規表現 1 件が合算され確認行へ反映される
        assertEquals(1, preview.ngWordCount)
        val rows = buildBackupImportConfirmRows(preview, preview.presentSections)
        assertEquals("NG項目 1 件", rows.first { it.kind == BackupImportSectionKind.NG_CONFIG }.detail)

        // プレイリストだけ選択した場合は NG や弾幕の除外/補正理由が混入しない
        val playlistsOnly = BackupImportSections.NONE.copy(playlists = true)
        val playlistsReport = preview.validationReportFor(playlistsOnly)
        assertEquals(1, playlistsReport.excludedItemCount)
        assertEquals(0, playlistsReport.adjustedFieldCount)
        val playlistNotice = buildBackupImportValidationNotice(preview, playlistsOnly)!!
        assertTrue(playlistNotice.contains("不正な動画ID(プレイリスト):1件"))
        assertFalse(playlistNotice.contains("NG正規表現"))
        assertFalse(playlistNotice.contains("弾幕"))
        val confirmMessage = buildBackupImportConfirmMessage(preview, playlistsOnly)
        assertTrue(confirmMessage.contains("不正な動画ID(プレイリスト):1件"))
        assertFalse(confirmMessage.contains("NG正規表現"))
    }

    @Test
    fun `NG項目に重複があっても事前検証で重複除去されプレビュー件数と保存内容が一致する`() {
        val rawJson =
            """
            {
              "version": 1,
              "ngConfig": {
                "ngUserIds": ["u1", "u1"],
                "ngWords": ["広告", "広告"],
                "ngRegexPatterns": ["abc", "abc"]
              }
            }
            """.trimIndent()
        val prepared = decodePreparedBackupForImport(json, rawJson.length.toLong()) { rawJson.byteInputStream() }
        val preview = buildBackupImportPreview(prepared)

        assertEquals(listOf("u1"), prepared.root.ngConfig.ngUserIds)
        assertEquals(listOf("広告"), prepared.root.ngConfig.ngWords)
        assertEquals(listOf("abc"), prepared.root.ngConfig.ngRegexPatterns)
        assertEquals(3, preview.ngWordCount)
    }

    @Test
    fun `サムネイルURLは443番ポート以外を除去する`() {
        val root = read(
            """{"playlists":[{"items":[{"videoId":"sm1","thumbnailUrl":"https://nicovideo.cdn.nimg.jp:8443/a.jpg"},{"videoId":"sm2","thumbnailUrl":"https://nicovideo.cdn.nimg.jp:443/a.jpg"}]}]}""",
        )
        val items = root.playlists.single().items
        assertEquals("", items[0].thumbnailUrl)
        assertEquals("https://nicovideo.cdn.nimg.jp:443/a.jpg", items[1].thumbnailUrl)
    }

    @Test
    fun `長すぎるNGワードとユーザーIDを除外しレポートに集計する`() {
        val longWord = "あ".repeat(MAX_BACKUP_NG_WORD_LENGTH + 1)
        val longUserId = "1".repeat(MAX_BACKUP_NG_USER_ID_LENGTH + 1)
        val rawJson = """{"ngConfig":{"ngWords":["広告","$longWord"],"ngUserIds":["u1","$longUserId"]}}"""
        val prepared = decodePreparedBackupForImport(json, rawJson.length.toLong()) { rawJson.byteInputStream() }
        assertEquals(listOf("広告"), prepared.root.ngConfig.ngWords)
        assertEquals(listOf("u1"), prepared.root.ngConfig.ngUserIds)
        assertEquals(2, prepared.sectionReports.ngConfig.excludedItemCount)
        assertTrue(prepared.sectionReports.ngConfig.exclusionReasons.any { it.contains("NGワード") })
    }

    @Test
    fun `数値項目を妥当な範囲へ補正する`() {
        val root = read(
            """
            {
              "ngConfig": {"minScoreThreshold": -999999999},
              "playlists": [{"createdAt": -1, "items": [{"videoId": "sm1", "durationMs": -5, "orderIndex": -1, "viewCounter": -3}]}],
              "watchHistory": [{"videoId": "sm2", "durationMs": 60000, "lastPositionMs": 999999, "lastWatchedAt": 99999999999999, "likeCounter": -1}],
              "searchHistory": [{"keyword": "検索", "searchedAt": -100}]
            }
            """.trimIndent(),
        )
        assertEquals(-1_000_000, root.ngConfig.minScoreThreshold)
        assertEquals(0L, root.playlists.single().createdAt)
        val item = root.playlists.single().items.single()
        assertEquals(0L, item.durationMs)
        assertEquals(0, item.orderIndex)
        assertEquals(0, item.viewCounter)
        val history = root.watchHistory.single()
        assertEquals(60_000L, history.lastPositionMs)
        assertTrue(history.lastWatchedAt in 0L..4_102_444_800_000L)
        assertEquals(0, history.likeCounter)
        assertEquals(0L, root.searchHistory.single().searchedAt)
    }

    @Test
    fun `弾幕の同時表示上限を範囲補正し旧版JSONは既定値へ補完する`() {
        val legacy = read("""{"version":1,"danmakuSettings":{"alpha":0.8}}""")
        assertEquals(0, legacy.danmakuSettings.maxVisibleComments)
        assertTrue(legacy.danmakuSettings.showFixedComments)

        val overRaw = """{"version":1,"danmakuSettings":{"maxVisibleComments":999,"showFixedComments":false}}"""
        val over = decodePreparedBackupForImport(json, overRaw.length.toLong()) { overRaw.byteInputStream() }
        assertEquals(500, over.root.danmakuSettings.maxVisibleComments)
        assertFalse(over.root.danmakuSettings.showFixedComments)
        assertEquals(1, over.sectionReports.danmakuSettings.adjustedFieldCount)

        val underRaw = """{"version":1,"danmakuSettings":{"maxVisibleComments":-5}}"""
        val under = decodePreparedBackupForImport(json, underRaw.length.toLong()) { underRaw.byteInputStream() }
        assertEquals(0, under.root.danmakuSettings.maxVisibleComments)
        assertEquals(1, under.sectionReports.danmakuSettings.adjustedFieldCount)
    }

    private fun read(value: String): BackupRootDto {
        val bytes = value.encodeToByteArray()
        return decodeBackupForImport(json, bytes.size.toLong()) { bytes.inputStream() }
    }

    /** 読み手が制限しなければ EOF を返さない入力。 */
    private class RepeatedSpaceInput : InputStream() {
        var bytesRead = 0
        var closed = false

        override fun read(): Int {
            bytesRead++
            return 32
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            buffer.fill(32, offset, offset + length)
            bytesRead += length
            return length
        }

        override fun close() {
            closed = true
        }
    }
}
