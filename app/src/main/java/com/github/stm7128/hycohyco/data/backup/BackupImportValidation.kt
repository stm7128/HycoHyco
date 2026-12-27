package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.data.local.MAX_DOUBLE_TAP_SEEK_SECONDS
import com.github.stm7128.hycohyco.data.local.MIN_DOUBLE_TAP_SEEK_SECONDS
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchedTagSettings
import com.github.stm7128.hycohyco.domain.model.normalizeDanmakuAlpha
import com.github.stm7128.hycohyco.domain.model.normalizeDanmakuScale
import com.github.stm7128.hycohyco.domain.model.normalizeDanmakuSpeedScale
import com.github.stm7128.hycohyco.domain.model.normalizeMaxVisibleComments
import com.github.stm7128.hycohyco.domain.util.compileSafeNgRegex
import com.github.stm7128.hycohyco.domain.util.isStoredNicoVideoId
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

internal data class PreparedBackupPayload(
    val root: BackupRootDto,
    val compiledNgRegexes: List<Regex>,
    val report: BackupValidationReport,
    val presentSections: BackupImportSections = BackupImportSections(),
    val sectionReports: BackupSectionReports = BackupSectionReports(),
    val hasWatchedTags: Boolean = false,
)

internal fun BackupRootDto.withValidatedVideos(): BackupRootDto =
    sanitizeBackupPayload(this).root

internal fun prepareValidatedBackup(
    root: BackupRootDto,
    presentSections: BackupImportSections = BackupImportSections(),
): PreparedBackupPayload {
    require(root.version == SUPPORTED_BACKUP_VERSION) { "このバージョンのバックアップには対応していません" }
    val records = root.playlists.sumOf { 1L + it.items.size } +
        root.watchHistory.size + root.searchHistory.size +
        root.playbackStats.size + root.playbackStatsVideoMeta.size
    require(records <= MAX_BACKUP_RECORDS) { "バックアップのプレイリスト・動画・履歴・統計の合計件数が上限を超えています" }
    val ngEntries = root.ngConfig.ngUserIds.size + root.ngConfig.ngWords.size + root.ngConfig.ngRegexPatterns.size
    require(ngEntries <= MAX_BACKUP_NG_ENTRIES) { "バックアップのNG設定の件数が上限を超えています" }
    validateBackupThemeTabFields(root.themeSettings)
    return sanitizeBackupPayload(root, presentSections)
}

internal fun decodePreparedBackupForImport(
    json: Json,
    declaredSize: Long,
    openInput: () -> InputStream,
): PreparedBackupPayload {
    require(declaredSize <= MAX_BACKUP_BYTES) { "バックアップは16 MiB以下にしてください" }
    val bytes = openInput().use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val remaining = MAX_BACKUP_BYTES - output.size()
            val count = input.read(buffer, 0, minOf(buffer.size, remaining + 1))
            if (count == -1) break
            require(count <= remaining) { "バックアップは16 MiB以下にしてください" }
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }
    val rawText = bytes.decodeToString(throwOnInvalidSequence = true)
    val jsonObject = runCatching { json.parseToJsonElement(rawText) as? JsonObject }.getOrNull()
        ?: throw IllegalArgumentException("HycoHyco のバックアップ JSON 形式ではありません")
    val presentSections = BackupImportSections(
        themeSettings = jsonObject.hasBackupSection("themeSettings"),
        playerSettings = jsonObject.hasBackupSection("playerSettings"),
        danmakuSettings = jsonObject.hasBackupSection("danmakuSettings"),
        ngConfig = jsonObject.hasBackupSection("ngConfig"),
        playlists = jsonObject.hasBackupSection("playlists"),
        watchHistory = jsonObject.hasBackupSection("watchHistory"),
        searchHistory = jsonObject.hasBackupSection("searchHistory"),
        playbackStats = jsonObject.hasBackupSection("playbackStats") || jsonObject.hasBackupSection("playbackStatsVideoMeta"),
    )
    require(presentSections.hasAnySelected) {
        "HycoHyco のバックアップファイルではないか、必要な項目が含まれていません"
    }
    val hasWatchedTags = jsonObject.hasBackupSection("watchedTags")
    val sanitizedJsonObject = JsonObject(jsonObject.filterValues { it !is JsonNull })
    val root = json.decodeFromJsonElement<BackupRootDto>(sanitizedJsonObject)
    return prepareValidatedBackup(root, presentSections).copy(hasWatchedTags = hasWatchedTags)
}

internal fun encodeValidatedBackupForExport(
    json: Json,
    root: BackupRootDto,
): Pair<ByteArray, PreparedBackupPayload> {
    val prepared = prepareValidatedBackup(root)
    val bytes = json.encodeToString(prepared.root).encodeToByteArray()
    require(bytes.size <= MAX_BACKUP_BYTES) { "バックアップは16 MiB以下にしてください" }
    return bytes to prepared
}

private fun sanitizeBackupPayload(
    root: BackupRootDto,
    presentSections: BackupImportSections = BackupImportSections(),
): PreparedBackupPayload {
    var excludedPlaylistVideos = 0
    var excludedHistoryVideos = 0
    var excludedSearches = 0
    var adjustedPlaylistFields = 0
    var adjustedHistoryFields = 0
    var adjustedSearchFields = 0
    var adjustedSettings = 0
    var adjustedPlayerSettings = 0

    val sanitizedPlaylists = root.playlists.map { playlist ->
        require(playlist.id.length <= MAX_BACKUP_ID_LENGTH) { "プレイリストIDが長すぎます" }
        val validItems = ArrayList<BackupPlaylistItemDto>(playlist.items.size)
        for (item in playlist.items) {
            if (!isStoredNicoVideoId(item.videoId)) {
                excludedPlaylistVideos++
                continue
            }
            val safeThumb = validatedThumbnailUrl(item.thumbnailUrl)
            if (safeThumb != item.thumbnailUrl) adjustedPlaylistFields++
            val safeItem = item.copy(
                title = item.title.take(MAX_BACKUP_TITLE_LENGTH),
                ownerName = item.ownerName.take(MAX_BACKUP_OWNER_LENGTH),
                thumbnailUrl = safeThumb,
                durationMs = item.durationMs.coerceIn(0L, MAX_BACKUP_DURATION_MS),
                orderIndex = item.orderIndex.coerceAtLeast(0),
                addedAt = validatedTimestamp(item.addedAt),
                viewCounter = item.viewCounter.coerceAtLeast(0),
                commentCounter = item.commentCounter.coerceAtLeast(0),
                likeCounter = item.likeCounter.coerceAtLeast(0),
                mylistCounter = item.mylistCounter.coerceAtLeast(0),
            )
            if (safeItem.copy(thumbnailUrl = item.thumbnailUrl) != item) adjustedPlaylistFields++
            validItems.add(safeItem)
        }
        val safePlaylist = playlist.copy(
            title = playlist.title.take(MAX_BACKUP_TITLE_LENGTH),
            createdAt = validatedTimestamp(playlist.createdAt),
            updatedAt = validatedTimestamp(playlist.updatedAt),
            items = validItems,
        )
        if (safePlaylist.copy(items = playlist.items) != playlist) adjustedPlaylistFields++
        safePlaylist
    }

    val sanitizedHistory = ArrayList<BackupWatchHistoryDto>(root.watchHistory.size)
    for (entry in root.watchHistory) {
        if (!isStoredNicoVideoId(entry.videoId)) {
            excludedHistoryVideos++
            continue
        }
        val safeThumb = validatedThumbnailUrl(entry.thumbnailUrl)
        if (safeThumb != entry.thumbnailUrl) adjustedHistoryFields++
        val safeContentType = WatchHistoryContentType.fromName(entry.contentType).name
        val safeDurationMs = entry.durationMs.coerceIn(0L, MAX_BACKUP_DURATION_MS)
        val safeEntry = entry.copy(
            title = entry.title.take(MAX_BACKUP_TITLE_LENGTH),
            ownerName = entry.ownerName.take(MAX_BACKUP_OWNER_LENGTH),
            thumbnailUrl = safeThumb,
            durationMs = safeDurationMs,
            // 再生位置は動画長を超えない範囲に収める（動画長不明時は上限のみ）
            lastPositionMs = entry.lastPositionMs.coerceIn(0L, if (safeDurationMs > 0L) safeDurationMs else MAX_BACKUP_DURATION_MS),
            lastWatchedAt = validatedTimestamp(entry.lastWatchedAt),
            viewCounter = entry.viewCounter.coerceAtLeast(0),
            commentCounter = entry.commentCounter.coerceAtLeast(0),
            likeCounter = entry.likeCounter.coerceAtLeast(0),
            mylistCounter = entry.mylistCounter.coerceAtLeast(0),
            contentType = safeContentType,
        )
        if (safeEntry.copy(thumbnailUrl = entry.thumbnailUrl) != entry) adjustedHistoryFields++
        sanitizedHistory.add(safeEntry)
    }

    val sanitizedSearch = root.searchHistory.filter { item ->
        val keep = item.keyword.isNotBlank()
        if (!keep) excludedSearches++
        keep
    }.map { item ->
        val safeItem = item.copy(
            keyword = item.keyword.take(MAX_BACKUP_SEARCH_LENGTH),
            searchedAt = validatedTimestamp(item.searchedAt),
        )
        if (safeItem != item) adjustedSearchFields++
        safeItem
    }

    // 長すぎる NG 項目は切り詰めると一致範囲が変わるため、補正ではなく除外する
    val uniqueUserIds = root.ngConfig.ngUserIds.distinct()
        .filter { it.isNotBlank() && it.length <= MAX_BACKUP_NG_USER_ID_LENGTH }
    val uniqueWords = root.ngConfig.ngWords.distinct()
        .filter { it.isNotBlank() && it.length <= MAX_BACKUP_NG_WORD_LENGTH }
    val excludedNgEntries =
        (root.ngConfig.ngUserIds.distinct().size - uniqueUserIds.size) +
            (root.ngConfig.ngWords.distinct().size - uniqueWords.size)
    val safeMinScoreThreshold = root.ngConfig.minScoreThreshold
        .coerceIn(MIN_BACKUP_NG_SCORE_THRESHOLD, MAX_BACKUP_NG_SCORE_THRESHOLD)
    val adjustedNgFields = if (safeMinScoreThreshold != root.ngConfig.minScoreThreshold) 1 else 0
    val seenRegexPatterns = HashSet<String>()
    val compiledRegexes = ArrayList<Regex>(root.ngConfig.ngRegexPatterns.size)
    val validRegexPatterns = ArrayList<String>(root.ngConfig.ngRegexPatterns.size)
    var excludedRegexes = 0
    for (pattern in root.ngConfig.ngRegexPatterns) {
        if (!seenRegexPatterns.add(pattern)) continue
        val compiled = compileSafeNgRegex(pattern)
        if (compiled != null) {
            compiledRegexes.add(compiled)
            validRegexPatterns.add(pattern)
        } else {
            excludedRegexes++
        }
    }

    val playbackStatsResult = sanitizePlaybackStats(root.playbackStats)
    val playbackStatsMetaResult = sanitizePlaybackStatsVideoMeta(root.playbackStatsVideoMeta)
    val clampedAlpha = normalizeDanmakuAlpha(root.danmakuSettings.alpha)
    val clampedScale = normalizeDanmakuScale(root.danmakuSettings.scale)
    val clampedSpeed = normalizeDanmakuSpeedScale(root.danmakuSettings.speedScale)
    val clampedMaxVisible = normalizeMaxVisibleComments(root.danmakuSettings.maxVisibleComments)
    if (clampedAlpha != root.danmakuSettings.alpha) adjustedSettings++
    if (clampedScale != root.danmakuSettings.scale) adjustedSettings++
    if (clampedSpeed != root.danmakuSettings.speedScale) adjustedSettings++
    if (clampedMaxVisible != root.danmakuSettings.maxVisibleComments) adjustedSettings++
    val safeSeekSeconds = root.playerSettings.doubleTapSeekSeconds
        .coerceIn(MIN_DOUBLE_TAP_SEEK_SECONDS, MAX_DOUBLE_TAP_SEEK_SECONDS)
    if (safeSeekSeconds != root.playerSettings.doubleTapSeekSeconds) adjustedPlayerSettings++

    val sectionReports = BackupSectionReports(
        danmakuSettings = BackupValidationReport(adjustedFieldCount = adjustedSettings, exclusionReasons = listOfNotNull(if (adjustedSettings > 0) "弾幕設定値の範囲補正:${adjustedSettings}件" else null)),
        ngConfig = BackupValidationReport(
            excludedItemCount = excludedRegexes + excludedNgEntries,
            adjustedFieldCount = adjustedNgFields,
            exclusionReasons = listOfNotNull(
                if (excludedRegexes > 0) "不正または危険なNG正規表現:${excludedRegexes}件" else null,
                if (excludedNgEntries > 0) "空白または長すぎるNGワード・ユーザーID:${excludedNgEntries}件" else null,
                if (adjustedNgFields > 0) "NGスコア閾値の範囲補正:${adjustedNgFields}件" else null,
            ),
        ),
        playerSettings = BackupValidationReport(adjustedFieldCount = adjustedPlayerSettings, exclusionReasons = listOfNotNull(if (adjustedPlayerSettings > 0) "シーク秒数の範囲補正:${adjustedPlayerSettings}件" else null)),
        playlists = BackupValidationReport(
            excludedItemCount = excludedPlaylistVideos,
            adjustedFieldCount = adjustedPlaylistFields,
            exclusionReasons = buildList {
                if (excludedPlaylistVideos > 0) add("不正な動画ID(プレイリスト):${excludedPlaylistVideos}件")
                if (adjustedPlaylistFields > 0) add("プレイリスト項目の長さ/URL補正:${adjustedPlaylistFields}件")
            },
        ),
        watchHistory = BackupValidationReport(
            excludedItemCount = excludedHistoryVideos,
            adjustedFieldCount = adjustedHistoryFields,
            exclusionReasons = buildList {
                if (excludedHistoryVideos > 0) add("不正な動画ID(履歴):${excludedHistoryVideos}件")
                if (adjustedHistoryFields > 0) add("履歴項目の長さ/URL補正:${adjustedHistoryFields}件")
            },
        ),
        searchHistory = BackupValidationReport(
            excludedItemCount = excludedSearches,
            adjustedFieldCount = adjustedSearchFields,
            exclusionReasons = listOfNotNull(
                if (excludedSearches > 0) "空白の検索履歴:${excludedSearches}件" else null,
                if (adjustedSearchFields > 0) "検索履歴の文字列長補正:${adjustedSearchFields}件" else null,
            ),
        ),
        playbackStats = mergeBackupValidationReports(playbackStatsResult.report, playbackStatsMetaResult.report),
    )
    val aggregatedReport = sectionReports.aggregateFor(presentSections)
    val sanitizedRoot = root.copy(
        danmakuSettings = root.danmakuSettings.copy(alpha = clampedAlpha, scale = clampedScale, speedScale = clampedSpeed, maxVisibleComments = clampedMaxVisible),
        playerSettings = root.playerSettings.copy(doubleTapSeekSeconds = safeSeekSeconds),
        ngConfig = root.ngConfig.copy(minScoreThreshold = safeMinScoreThreshold, ngUserIds = uniqueUserIds, ngWords = uniqueWords, ngRegexPatterns = validRegexPatterns),
        playlists = sanitizedPlaylists,
        watchHistory = sanitizedHistory,
        searchHistory = sanitizedSearch,
        playbackStats = playbackStatsResult.items,
        playbackStatsVideoMeta = playbackStatsMetaResult.items,
        watchedTags = WatchedTagSettings.normalizeList(root.watchedTags),
    )
    return PreparedBackupPayload(
        root = sanitizedRoot,
        compiledNgRegexes = compiledRegexes,
        report = aggregatedReport,
        presentSections = presentSections,
        sectionReports = sectionReports,
    )
}

private const val SUPPORTED_BACKUP_VERSION = 1

/** 申告サイズ、実際の UTF-8 バイト数、復元対象の件数をストレージへの反映前に検証する。 */
internal fun decodeBackupForImport(json: Json, declaredSize: Long, openInput: () -> InputStream): BackupRootDto =
    decodePreparedBackupForImport(json, declaredSize, openInput).root
