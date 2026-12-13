package com.github.stm7128.hycohyco.data.backup

import android.content.Context
import android.net.Uri
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.data.local.db.HycoDatabaseHelper
import com.github.stm7128.hycohyco.data.local.db.importLibraryBackup
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * アプリ内全データの一括 JSON バックアップおよび復元を司るマネージャー
 */
class BackupManager(
    private val dbHelper: HycoDatabaseHelper,
    private val themePreferences: ThemePreferencesDataSource,
    private val playerPreferences: PlayerPreferencesDataSource,
    private val ngPreferences: NgPreferencesDataSource,
    private val libraryRepository: LibraryRepository? = null,
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** 全設定・プレイリスト・視聴履歴・検索履歴を検証付き JSON として指定 URI へ書き出す */
    suspend fun exportBackup(context: Context, uri: Uri): Result<Int> =
        exportBackupWithReport(context, uri).map { it.exportedCount }

    /** 検証による除外・補正レポート付きでバックアップを書き出す */
    suspend fun exportBackupWithReport(context: Context, uri: Uri): Result<BackupExportSummary> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                val root = captureExportRoot()
                val (backupBytes, prepared) = encodeBackupForExportWithReport(
                    json,
                    root,
                    dbHelper.getAllSearchHistoryForBackup(),
                )
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    os.write(backupBytes)
                } ?: throw IllegalStateException("出力ストリームを開けませんでした")

                BackupExportSummary(
                    exportedCount = prepared.root.playlists.size + prepared.root.watchHistory.size,
                    excludedItemCount = prepared.report.excludedItemCount,
                    adjustedFieldCount = prepared.report.adjustedFieldCount,
                    exclusionReasons = prepared.report.exclusionReasons,
                )
            }
        }

    /** 指定 URI の JSON ファイルを検証し、書き込み前の確認用プレビューを作成する */
    suspend fun previewImportBackup(context: Context, uri: Uri): Result<BackupImportPreview> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                val prepared = decodePreparedFromUri(context, uri)
                val root = prepared.root
                val previewReport = prepared.sectionReports.aggregateFor(prepared.presentSections)
                BackupImportPreview(
                    playlistCount = root.playlists.size,
                    watchHistoryCount = root.watchHistory.size,
                    searchHistoryCount = root.searchHistory.size,
                    ngWordCount = root.ngConfig.ngWords.size + root.ngConfig.ngUserIds.size + prepared.compiledNgRegexes.size,
                    excludedItemCount = previewReport.excludedItemCount,
                    adjustedFieldCount = previewReport.adjustedFieldCount,
                    exclusionReasons = previewReport.exclusionReasons,
                    presentSections = prepared.presentSections,
                    sectionReports = prepared.sectionReports,
                    preparedPayload = prepared,
                )
            }
        }

    /** 事前検証済みプレビューの選択項目を確定適用してデータを復元する */
    suspend fun applyPreparedImport(
        preview: BackupImportPreview,
        selectedSections: BackupImportSections = preview.presentSections,
    ): Result<BackupRestoreSummary> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                val prepared = preview.preparedPayload as? PreparedBackupPayload
                    ?: throw IllegalStateException("復元プレビューが無効です")
                val effectiveSections = prepared.presentSections.intersect(selectedSections)
                require(effectiveSections.hasAnySelected) { "インポートする項目を1つ以上選択してください" }
                applyPreparedPayload(prepared, effectiveSections)
            }
        }

    /** 指定 URI の JSON ファイルから検証・ロールバック保証付きでデータを復元する */
    suspend fun importBackup(context: Context, uri: Uri): Result<BackupRestoreSummary> =
        withContext(Dispatchers.IO) {
            suspendRunCatching {
                val prepared = decodePreparedFromUri(context, uri)
                applyPreparedPayload(prepared, prepared.presentSections)
            }
        }

    private fun decodePreparedFromUri(context: Context, uri: Uri): PreparedBackupPayload =
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { source ->
            decodePreparedBackupForImport(json, source.length, source::createInputStream)
        } ?: throw IllegalStateException("入力ストリームを開けませんでした")

    private suspend fun applyPreparedPayload(
        prepared: PreparedBackupPayload,
        sections: BackupImportSections,
    ): BackupRestoreSummary {
        val validatedRoot = prepared.root
        val playlistsToImport = if (sections.playlists) validatedRoot.playlists else emptyList()
        val historyToImport = if (sections.watchHistory) validatedRoot.watchHistory else emptyList()
        val searchesToImport = if (sections.searchHistory) validatedRoot.searchHistory else emptyList()

                val snapshot = BackupPreferencesCoordinator.applyWithSnapshot(
                    themePreferences = themePreferences,
                    playerPreferences = playerPreferences,
                    ngPreferences = ngPreferences,
                    root = validatedRoot,
                    compiledRegexes = prepared.compiledNgRegexes,
                    sections = sections,
                )

                try {
                    dbHelper.importLibraryBackup(
                        playlistsToImport,
                        historyToImport,
                        searchesToImport,
                    )
                } catch (ce: CancellationException) {
                    withContext(NonCancellable) { runCatching { snapshot.rollback() } }
                    throw ce
                } catch (dbError: Throwable) {
                    val rollbackResult = withContext(NonCancellable) {
                        runCatching { snapshot.rollback() }
                    }
                    rollbackResult.onFailure { rollbackError ->
                        throw IllegalStateException(
                            "データベース復元に失敗し、設定のロールバックにも失敗しました: ${rollbackError.localizedMessage ?: "エラー"}",
                            dbError,
                        )
                    }
                    throw IllegalStateException(
                        "データベース復元に失敗したため設定を元の状態に戻しました: ${dbError.localizedMessage ?: "エラー"}",
                        dbError,
                    )
                }

                val notifyFailed = try {
                    libraryRepository?.notifyDataChanged()
                    false
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    true
                }

        val appliedReport = prepared.sectionReports.aggregateFor(sections)
        return BackupRestoreSummary(
            playlistCount = playlistsToImport.size,
            watchHistoryCount = historyToImport.size,
            searchHistoryCount = searchesToImport.size,
            ngWordCount = if (sections.ngConfig) {
                validatedRoot.ngConfig.ngWords.size + validatedRoot.ngConfig.ngUserIds.size + prepared.compiledNgRegexes.size
            } else {
                0
            },
            excludedItemCount = appliedReport.excludedItemCount,
            adjustedFieldCount = appliedReport.adjustedFieldCount,
            exclusionReasons = appliedReport.exclusionReasons,
            notifyFailed = notifyFailed,
        )
    }

    private suspend fun captureExportRoot(): BackupRootDto {
        val theme = themePreferences.themeSettings.first()
        val ng = ngPreferences.ngConfig.first()
        val gesture = playerPreferences.gestureMode.first()
        val autoplay = playerPreferences.autoplayEnabled.first()
        val doubleTap = playerPreferences.doubleTapSeekSeconds.first()
        val gay = playerPreferences.useNicovideoGay.first()
        val wifiQ = playerPreferences.defaultQualityWifi.first()
        val cellQ = playerPreferences.defaultQualityCellular.first()
        val coexistAudio = playerPreferences.coexistAudio.first()
        val autoEnterPip = playerPreferences.autoEnterPip.first()
        val showShortsTab = playerPreferences.showShortsBottomTab.first()
        val resumePlaybackEnabled = playerPreferences.isResumePlaybackEnabled.first()
        val danmaku = playerPreferences.danmakuSettings.first()

        val playlists = dbHelper.getAllPlaylists().map { pl ->
            val items = dbHelper.getPlaylistVideos(pl.id).map { item ->
                BackupPlaylistItemDto(
                    videoId = item.videoId,
                    title = item.title,
                    thumbnailUrl = item.thumbnailUrl,
                    durationMs = item.durationMs,
                    orderIndex = item.orderIndex,
                    addedAt = item.addedAt,
                    ownerName = item.ownerName,
                    viewCounter = item.viewCounter,
                    commentCounter = item.commentCounter,
                    likeCounter = item.likeCounter,
                    mylistCounter = item.mylistCounter,
                )
            }
            BackupPlaylistDto(
                id = pl.id,
                title = pl.title,
                createdAt = pl.createdAt,
                updatedAt = pl.updatedAt,
                items = items,
            )
        }

        val history = dbHelper.getAllWatchHistory().map { h ->
            BackupWatchHistoryDto(
                videoId = h.videoId,
                title = h.title,
                thumbnailUrl = h.thumbnailUrl,
                durationMs = h.durationMs,
                lastPositionMs = h.lastPositionMs,
                lastWatchedAt = h.lastWatchedAt,
                ownerName = h.ownerName,
                viewCounter = h.viewCounter,
                commentCounter = h.commentCounter,
                likeCounter = h.likeCounter,
                mylistCounter = h.mylistCounter,
            )
        }

        return BackupRootDto(
            version = 1,
            exportedAt = System.currentTimeMillis(),
            themeSettings = BackupThemeDto(
                themeMode = theme.themeMode.name,
                darkThemeConfig = theme.darkThemeConfig.name,
                isDynamicColor = theme.isDynamicColor,
                isAmoledBlack = theme.isAmoledBlack,
                isBlurEnabled = theme.isBlurEnabled,
                defaultHomeMode = theme.defaultHomeMode.name,
            ),
            playerSettings = BackupPlayerDto(
                gestureMode = gesture.name,
                isAutoplayEnabled = autoplay,
                doubleTapSeekSeconds = doubleTap,
                useNicovideoGay = gay,
                defaultQualityWifi = wifiQ.name,
                defaultQualityCellular = cellQ.name,
                coexistAudio = coexistAudio,
                autoEnterPip = autoEnterPip,
                showShortsBottomTab = showShortsTab,
                isResumePlaybackEnabled = resumePlaybackEnabled,
            ),
            danmakuSettings = BackupDanmakuDto(
                isEnabled = danmaku.isEnabled,
                alpha = danmaku.alpha,
                scale = danmaku.scale,
                speedScale = danmaku.speedScale,
                areaMode = danmaku.areaMode.name,
            ),
            ngConfig = BackupNgDto(
                hide184Comments = ng.hide184Comments,
                minScoreThreshold = ng.minScoreThreshold,
                ngUserIds = ng.ngUserIds,
                ngWords = ng.ngWords,
                ngRegexPatterns = ng.ngRegexes.map { it.pattern },
            ),
            playlists = playlists,
            watchHistory = history,
        )
    }
}
