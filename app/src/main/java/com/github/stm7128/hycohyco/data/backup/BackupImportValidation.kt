package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.data.api.parseHttpsUrl
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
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
)

internal fun BackupRootDto.withValidatedVideos(): BackupRootDto =
    sanitizeBackupPayload(this).root

internal fun prepareValidatedBackup(
    root: BackupRootDto,
    presentSections: BackupImportSections = BackupImportSections(),
): PreparedBackupPayload {
    require(root.version == SUPPORTED_BACKUP_VERSION) { "このバージョンのバックアップには対応していません" }
    val records = root.playlists.sumOf { 1L + it.items.size } + root.watchHistory.size + root.searchHistory.size
    require(records <= MAX_BACKUP_RECORDS) { "バックアップのプレイリスト・動画・履歴の合計件数が上限を超えています" }
    val ngEntries = root.ngConfig.ngUserIds.size + root.ngConfig.ngWords.size + root.ngConfig.ngRegexPatterns.size
    require(ngEntries <= MAX_BACKUP_NG_ENTRIES) { "バックアップのNG設定の件数が上限を超えています" }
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
    )
    require(presentSections.hasAnySelected) {
        "HycoHyco のバックアップファイルではないか、必要な項目が含まれていません"
    }
    val root = json.decodeFromJsonElement<BackupRootDto>(jsonObject)
    return prepareValidatedBackup(root, presentSections)
}

private fun JsonObject.hasBackupSection(key: String): Boolean {
    val element = this[key] ?: return false
    return element !is JsonNull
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
    var adjustedPlaylistUrls = 0
    var adjustedHistoryUrls = 0
    var adjustedSettings = 0

    val sanitizedPlaylists = root.playlists.map { playlist ->
        val validItems = ArrayList<BackupPlaylistItemDto>(playlist.items.size)
        for (item in playlist.items) {
            if (!isStoredNicoVideoId(item.videoId)) {
                excludedPlaylistVideos++
                continue
            }
            val safeThumb = validatedThumbnailUrl(item.thumbnailUrl)
            if (safeThumb != item.thumbnailUrl) adjustedPlaylistUrls++
            validItems.add(item.copy(thumbnailUrl = safeThumb))
        }
        playlist.copy(items = validItems)
    }

    val sanitizedHistory = ArrayList<BackupWatchHistoryDto>(root.watchHistory.size)
    for (entry in root.watchHistory) {
        if (!isStoredNicoVideoId(entry.videoId)) {
            excludedHistoryVideos++
            continue
        }
        val safeThumb = validatedThumbnailUrl(entry.thumbnailUrl)
        if (safeThumb != entry.thumbnailUrl) adjustedHistoryUrls++
        sanitizedHistory.add(entry.copy(thumbnailUrl = safeThumb))
    }

    val sanitizedSearch = root.searchHistory.filter { item ->
        val keep = item.keyword.isNotBlank()
        if (!keep) excludedSearches++
        keep
    }

    val uniqueUserIds = root.ngConfig.ngUserIds.distinct()
    val uniqueWords = root.ngConfig.ngWords.distinct()
    val seenRegexPatterns = HashSet<String>()
    val compiledRegexes = ArrayList<Regex>(root.ngConfig.ngRegexPatterns.size)
    val validRegexPatterns = ArrayList<String>(root.ngConfig.ngRegexPatterns.size)
    var excludedRegexes = 0
    for (pattern in root.ngConfig.ngRegexPatterns) {
        if (!seenRegexPatterns.add(pattern)) continue
        val compiled = compileImportedNgRegex(pattern)
        if (compiled != null) {
            compiledRegexes.add(compiled)
            validRegexPatterns.add(pattern)
        } else {
            excludedRegexes++
        }
    }

    val clampedAlpha = root.danmakuSettings.alpha.coerceIn(0.1f, 1.0f)
    val clampedScale = root.danmakuSettings.scale.coerceIn(0.5f, 2.0f)
    val clampedSpeed = root.danmakuSettings.speedScale.coerceIn(0.5f, 2.0f)
    if (clampedAlpha != root.danmakuSettings.alpha) adjustedSettings++
    if (clampedScale != root.danmakuSettings.scale) adjustedSettings++
    if (clampedSpeed != root.danmakuSettings.speedScale) adjustedSettings++

    val sectionReports = BackupSectionReports(
        danmakuSettings = BackupValidationReport(
            adjustedFieldCount = adjustedSettings,
            exclusionReasons = listOfNotNull(
                if (adjustedSettings > 0) "弾幕設定値の範囲補正:${adjustedSettings}件" else null,
            ),
        ),
        ngConfig = BackupValidationReport(
            excludedItemCount = excludedRegexes,
            exclusionReasons = listOfNotNull(
                if (excludedRegexes > 0) "不正または危険なNG正規表現:${excludedRegexes}件" else null,
            ),
        ),
        playlists = BackupValidationReport(
            excludedItemCount = excludedPlaylistVideos,
            adjustedFieldCount = adjustedPlaylistUrls,
            exclusionReasons = buildList {
                if (excludedPlaylistVideos > 0) add("不正な動画ID(プレイリスト):${excludedPlaylistVideos}件")
                if (adjustedPlaylistUrls > 0) add("サムネイルURL補正(プレイリスト):${adjustedPlaylistUrls}件")
            },
        ),
        watchHistory = BackupValidationReport(
            excludedItemCount = excludedHistoryVideos,
            adjustedFieldCount = adjustedHistoryUrls,
            exclusionReasons = buildList {
                if (excludedHistoryVideos > 0) add("不正な動画ID(履歴):${excludedHistoryVideos}件")
                if (adjustedHistoryUrls > 0) add("サムネイルURL補正(履歴):${adjustedHistoryUrls}件")
            },
        ),
        searchHistory = BackupValidationReport(
            excludedItemCount = excludedSearches,
            exclusionReasons = listOfNotNull(
                if (excludedSearches > 0) "空白の検索履歴:${excludedSearches}件" else null,
            ),
        ),
    )
    val aggregatedReport = sectionReports.aggregateFor(presentSections)
    val sanitizedRoot = root.copy(
        danmakuSettings = root.danmakuSettings.copy(
            alpha = clampedAlpha,
            scale = clampedScale,
            speedScale = clampedSpeed,
        ),
        ngConfig = root.ngConfig.copy(
            ngUserIds = uniqueUserIds,
            ngWords = uniqueWords,
            ngRegexPatterns = validRegexPatterns,
        ),
        playlists = sanitizedPlaylists,
        watchHistory = sanitizedHistory,
        searchHistory = sanitizedSearch,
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

private fun validatedThumbnailUrl(value: String): String =
    if (value.isEmpty() || parseHttpsUrl(value) != null) value else ""

internal fun encodeBackupForExport(
    json: Json,
    root: BackupRootDto,
    searchHistory: List<SearchHistoryItem>,
): ByteArray = encodeBackupForExportWithReport(json, root, searchHistory).first

internal fun encodeBackupForExportWithReport(
    json: Json,
    root: BackupRootDto,
    searchHistory: List<SearchHistoryItem>,
): Pair<ByteArray, PreparedBackupPayload> {
    val search = searchHistory.map { item ->
        BackupSearchHistoryDto(keyword = item.keyword, isPinned = item.isPinned, searchedAt = item.searchedAt)
    }
    return encodeValidatedBackupForExport(json, root.copy(searchHistory = search))
}

internal const val MAX_BACKUP_BYTES = 16 * 1024 * 1024
internal const val MAX_BACKUP_RECORDS = 50_000
internal const val MAX_BACKUP_NG_ENTRIES = 2_000

/** 申告サイズ、実際の UTF-8 バイト数、復元対象の件数をストレージへの反映前に検証する。 */
internal fun decodeBackupForImport(json: Json, declaredSize: Long, openInput: () -> InputStream): BackupRootDto =
    decodePreparedBackupForImport(json, declaredSize, openInput).root
