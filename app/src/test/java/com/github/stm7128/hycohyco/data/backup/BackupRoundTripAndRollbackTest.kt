package com.github.stm7128.hycohyco.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.data.local.db.LEGACY_PLAYLIST_ID_PREFIX
import com.github.stm7128.hycohyco.data.local.db.assignDeterministicImportPlaylistIds
import com.github.stm7128.hycohyco.data.local.db.mergeNormalizedPlaylistItems
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRoundTripAndRollbackTest {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `書き出し共通検証は不正項目と設定補正を集計し往復再読込できるJSONを出力する`() {
        val raw = BackupRootDto(
            danmakuSettings = BackupDanmakuDto(alpha = 2.0f, scale = 0.1f, speedScale = 5.0f, maxVisibleComments = 999, showFixedComments = false),
            ngConfig = BackupNgDto(ngRegexPatterns = listOf("valid.*", "(a+)+")),
            playlists = listOf(
                BackupPlaylistDto(
                    id = "pl1",
                    title = "リスト",
                    items = listOf(
                        BackupPlaylistItemDto(videoId = "sm9", thumbnailUrl = "https://nicovideo.cdn.nimg.jp/thumbnails/9/9.jpg"),
                        BackupPlaylistItemDto(videoId = "../bad", thumbnailUrl = "https://example.com/b.jpg"),
                        BackupPlaylistItemDto(videoId = "sm10", thumbnailUrl = "http://insecure.example/c.jpg"),
                    ),
                )
            ),
        )

        val (bytes, preparedExport) = encodeBackupForExportWithReport(json, raw, emptyList())
        assertEquals(2, preparedExport.report.excludedItemCount)
        assertEquals(5, preparedExport.report.adjustedFieldCount)
        assertTrue(preparedExport.report.exclusionReasons.isNotEmpty())

        val reimported = decodePreparedBackupForImport(json, bytes.size.toLong()) { bytes.inputStream() }
        assertEquals(preparedExport.root.playlists, reimported.root.playlists)
        // 許可ドメインのサムネイルは保持し、HTTP のサムネイルは補正で除去する。
        assertEquals(
            "https://nicovideo.cdn.nimg.jp/thumbnails/9/9.jpg",
            reimported.root.playlists.single().items[0].thumbnailUrl,
        )
        assertEquals("", reimported.root.playlists.single().items[1].thumbnailUrl)
        assertEquals(1.0f, reimported.root.danmakuSettings.alpha)
        assertEquals(0.5f, reimported.root.danmakuSettings.scale)
        assertEquals(2.0f, reimported.root.danmakuSettings.speedScale)
        assertEquals(500, reimported.root.danmakuSettings.maxVisibleComments)
        assertEquals(false, reimported.root.danmakuSettings.showFixedComments)
        assertEquals(listOf("valid.*"), reimported.root.ngConfig.ngRegexPatterns)

        val overLimit = BackupRootDto(
            ngConfig = BackupNgDto(ngWords = List(MAX_BACKUP_NG_ENTRIES + 1) { "w$it" })
        )
        assertThrows(IllegalArgumentException::class.java) {
            encodeValidatedBackupForExport(json, overLimit)
        }
    }

    @Test
    fun `共有DataStoreへの適用は単一editで行われロールバック時も無関係キーを保持する`() = runBlocking {
        val store = CountingPreferencesDataStore()
        val firstLaunchKey = booleanPreferencesKey("is_first_launch_completed")
        val unrelatedKey = stringPreferencesKey("app_update_skipped_version")
        store.edit {
            it[firstLaunchKey] = true
            it[unrelatedKey] = "1.5.0"
        }
        store.editCount = 0

        val themePrefs = ThemePreferencesDataSource(store)
        val playerPrefs = PlayerPreferencesDataSource(store)
        val ngPrefs = NgPreferencesDataSource(store)
        themePrefs.setThemeMode(AppThemeMode.HYPER_OS)
        playerPrefs.setAutoplayEnabled(true)
        playerPrefs.setDanmakuSettings(DanmakuDisplaySettings(maxVisibleComments = 40, showFixedComments = true))
        store.editCount = 0

        val snapshot = BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = themePrefs,
            playerPreferences = playerPrefs,
            ngPreferences = ngPrefs,
            root = BackupRootDto(
                themeSettings = BackupThemeDto(themeMode = AppThemeMode.MATERIAL_YOU.name, darkThemeConfig = DarkThemeConfig.DARK.name),
                playerSettings = BackupPlayerDto(isAutoplayEnabled = false, doubleTapSeekSeconds = 15),
                danmakuSettings = BackupDanmakuDto(maxVisibleComments = 120, showFixedComments = false),
                ngConfig = BackupNgDto(ngWords = listOf("荒らし")),
            ),
            compiledRegexes = listOf(Regex("spam.*")),
        )

        assertEquals(1, store.editCount)
        assertEquals(AppThemeMode.MATERIAL_YOU, themePrefs.themeSettings.first().themeMode)
        assertEquals(false, playerPrefs.autoplayEnabled.first())
        assertEquals(120, playerPrefs.danmakuSettings.first().maxVisibleComments)
        assertEquals(false, playerPrefs.danmakuSettings.first().showFixedComments)
        assertEquals(listOf("荒らし"), ngPrefs.ngConfig.first().ngWords)
        assertEquals("1.5.0", store.data.first()[unrelatedKey])
        assertEquals(true, store.data.first()[firstLaunchKey])

        snapshot.rollback()

        assertEquals(AppThemeMode.HYPER_OS, themePrefs.themeSettings.first().themeMode)
        assertEquals(true, playerPrefs.autoplayEnabled.first())
        assertEquals(40, playerPrefs.danmakuSettings.first().maxVisibleComments)
        assertEquals(true, playerPrefs.danmakuSettings.first().showFixedComments)
        assertTrue(ngPrefs.ngConfig.first().ngWords.isEmpty())
        assertEquals(true, store.data.first()[firstLaunchKey])
        assertEquals("1.5.0", store.data.first()[unrelatedKey])
    }

    @Test
    fun `ID省略プレイリストの決定的ID生成とマージ後order_index正規化は2回復元してもべき等`() {
        val leadMatchesFirst = BackupPlaylistDto(
            id = "",
            title = "同名",
            createdAt = 0L,
            items = listOf(BackupPlaylistItemDto(videoId = "sm1"), BackupPlaylistItemDto(videoId = "sm2")),
        )
        val leadMatchesSecond = BackupPlaylistDto(
            id = "",
            title = "同名",
            createdAt = 0L,
            items = listOf(BackupPlaylistItemDto(videoId = "sm1"), BackupPlaylistItemDto(videoId = "sm3")),
        )
        val exactDuplicate = leadMatchesFirst.copy()

        val firstPass = assignDeterministicImportPlaylistIds(listOf(leadMatchesFirst, leadMatchesSecond, exactDuplicate))
        val secondPass = assignDeterministicImportPlaylistIds(listOf(leadMatchesFirst, leadMatchesSecond, exactDuplicate))

        assertEquals(firstPass, secondPass)
        assertTrue(firstPass.all { it.startsWith(LEGACY_PLAYLIST_ID_PREFIX) })
        assertNotEquals(firstPass[0], firstPass[1])
        assertEquals("${firstPass[0]}-2", firstPass[2])

        val local = listOf(
            BackupPlaylistItemDto(videoId = "sm1", orderIndex = 0),
            BackupPlaylistItemDto(videoId = "sm2", orderIndex = 1),
            BackupPlaylistItemDto(videoId = "sm3", orderIndex = 2),
        )
        val incoming = listOf(
            BackupPlaylistItemDto(videoId = "sm3", orderIndex = 0),
            BackupPlaylistItemDto(videoId = "sm4", orderIndex = 1),
            BackupPlaylistItemDto(videoId = "sm3", orderIndex = 2),
        )
        val mergedOnce = mergeNormalizedPlaylistItems(local, incoming)
        assertEquals(listOf("sm3", "sm4", "sm1", "sm2"), mergedOnce.map { it.videoId })
        assertEquals(listOf(0, 1, 2, 3), mergedOnce.map { it.orderIndex })

        val mergedTwice = mergeNormalizedPlaylistItems(mergedOnce, incoming)
        assertEquals(mergedOnce, mergedTwice)
    }

    @Test
    fun `空JSONや必須キー欠落JSONを拒否し復元確認メッセージへ件数と補正を含める`() {
        listOf("{}", "[]", """{"foo": "bar"}""", """{"version": 1}""").forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) {
                decodePreparedBackupForImport(json, invalid.length.toLong()) { invalid.byteInputStream() }
            }
        }
        val preview = BackupImportPreview(
            playlistCount = 2,
            watchHistoryCount = 5,
            searchHistoryCount = 3,
            ngWordCount = 4,
            excludedItemCount = 1,
            adjustedFieldCount = 2,
            exclusionReasons = listOf("不正な動画ID:1件", "弾幕設定値の範囲補正:2件"),
        )
        val message = buildBackupImportConfirmMessage(preview)
        assertTrue(message.contains("プレイリスト 2 件"))
        assertTrue(message.contains("除外 1 件 / 補正 2 件"))
        assertTrue(message.contains("不正な動画ID:1件"))
    }

    @Test
    fun `部分バックアップ復元と選択除外では未含有または未選択の設定やNGを初期化せず維持する`() = runBlocking {
        val store = CountingPreferencesDataStore()
        val themePrefs = ThemePreferencesDataSource(store)
        val playerPrefs = PlayerPreferencesDataSource(store)
        val ngPrefs = NgPreferencesDataSource(store)

        themePrefs.setThemeMode(AppThemeMode.MATERIAL_YOU)
        playerPrefs.setAutoplayEnabled(false)
        playerPrefs.setDoubleTapSeekSeconds(30)
        playerPrefs.setDanmakuSettings(DanmakuDisplaySettings(alpha = 0.5f))
        ngPrefs.addNgWord("維持ワード")
        ngPrefs.addNgUserId("keep_user")
        store.editCount = 0

        val playlistOnlyJson = """{"version":1,"playlists":[{"id":"pl1","title":"P","items":[{"videoId":"sm9"}]}]}"""
        val playlistPrepared = decodePreparedBackupForImport(json, playlistOnlyJson.length.toLong()) {
            playlistOnlyJson.byteInputStream()
        }
        assertEquals(
            BackupImportSections(
                themeSettings = false,
                playerSettings = false,
                danmakuSettings = false,
                ngConfig = false,
                watchedTags = false,
                playlists = true,
                watchHistory = false,
                searchHistory = false,
                playbackStats = false,
            ),
            playlistPrepared.presentSections,
        )

        BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = themePrefs,
            playerPreferences = playerPrefs,
            ngPreferences = ngPrefs,
            root = playlistPrepared.root,
            compiledRegexes = playlistPrepared.compiledNgRegexes,
            sections = playlistPrepared.presentSections,
        )
        assertEquals(0, store.editCount)
        assertEquals(AppThemeMode.MATERIAL_YOU, themePrefs.themeSettings.first().themeMode)
        assertEquals(false, playerPrefs.autoplayEnabled.first())
        assertEquals(30, playerPrefs.doubleTapSeekSeconds.first())
        assertEquals(0.5f, playerPrefs.danmakuSettings.first().alpha, 0.001f)
        assertEquals(listOf("維持ワード"), ngPrefs.ngConfig.first().ngWords)
        assertEquals(listOf("keep_user"), ngPrefs.ngConfig.first().ngUserIds)

        val playerOnlyJson = """{"version":1,"playerSettings":{"doubleTapSeekSeconds":15,"isAutoplayEnabled":true},"ngConfig":{"ngWords":["新規NG"]}}"""
        val playerPrepared = decodePreparedBackupForImport(json, playerOnlyJson.length.toLong()) {
            playerOnlyJson.byteInputStream()
        }
        val selectedOnlyPlayer = BackupImportSections(
            themeSettings = false,
            playerSettings = true,
            danmakuSettings = false,
            ngConfig = false,
            watchedTags = false,
            playlists = false,
            watchHistory = false,
            searchHistory = false,
        )
        val effective = playerPrepared.presentSections.intersect(selectedOnlyPlayer)
        val snapshot = BackupPreferencesCoordinator.applyWithSnapshot(
            themePreferences = themePrefs,
            playerPreferences = playerPrefs,
            ngPreferences = ngPrefs,
            root = playerPrepared.root,
            compiledRegexes = playerPrepared.compiledNgRegexes,
            sections = effective,
        )
        assertEquals(15, playerPrefs.doubleTapSeekSeconds.first())
        assertEquals(true, playerPrefs.autoplayEnabled.first())
        assertEquals(0.5f, playerPrefs.danmakuSettings.first().alpha, 0.001f)
        assertEquals(listOf("維持ワード"), ngPrefs.ngConfig.first().ngWords)

        val confirmMessage = buildBackupImportConfirmMessage(
            BackupImportPreview(
                playlistCount = 0,
                watchHistoryCount = 0,
                searchHistoryCount = 0,
                ngWordCount = 1,
                presentSections = playerPrepared.presentSections,
            ),
            selectedSections = selectedOnlyPlayer,
        )
        assertTrue(confirmMessage.contains("変更・統合対象: プレイヤー設定（上書き）"))
        assertTrue(confirmMessage.contains("維持対象:") && confirmMessage.contains("弾幕設定") && confirmMessage.contains("NG設定"))

        snapshot.rollback()
        assertEquals(30, playerPrefs.doubleTapSeekSeconds.first())
        assertEquals(false, playerPrefs.autoplayEnabled.first())
    }

    private class CountingPreferencesDataStore : DataStore<Preferences> {
        private val flow = MutableStateFlow(emptyPreferences())
        var editCount = 0
        override val data = flow
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
            editCount++
            return transform(flow.value).also { flow.value = it }
        }
    }
}
