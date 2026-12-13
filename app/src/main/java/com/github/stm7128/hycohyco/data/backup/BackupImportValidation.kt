package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.data.api.parseHttpsUrl
import com.github.stm7128.hycohyco.domain.util.isStoredNicoVideoId
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

internal data class BackupValidationReport(
    val excludedItemCount: Int,
    val adjustedFieldCount: Int,
    val exclusionReasons: List<String>,
)

internal data class PreparedBackupPayload(
    val root: BackupRootDto,
    val compiledNgRegexes: List<Regex>,
    val report: BackupValidationReport,
)

internal fun BackupRootDto.withValidatedVideos(): BackupRootDto =
    sanitizeBackupPayload(this).root

internal fun prepareValidatedBackup(root: BackupRootDto): PreparedBackupPayload {
    require(root.version == SUPPORTED_BACKUP_VERSION) { "このバージョンのバックアップには対応していません" }
    val records = root.playlists.sumOf { 1L + it.items.size } + root.watchHistory.size + root.searchHistory.size
    require(records <= MAX_BACKUP_RECORDS) { "バックアップのプレイリスト・動画・履歴の合計件数が上限を超えています" }
    val ngEntries = root.ngConfig.ngUserIds.size + root.ngConfig.ngWords.size + root.ngConfig.ngRegexPatterns.size
    require(ngEntries <= MAX_BACKUP_NG_ENTRIES) { "バックアップのNG設定の件数が上限を超えています" }
    return sanitizeBackupPayload(root)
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
    require(REQUIRED_BACKUP_SECTION_KEYS.any { it in jsonObject }) {
        "HycoHyco のバックアップファイルではないか、必要な項目が含まれていません"
    }
    val root = json.decodeFromJsonElement<BackupRootDto>(jsonObject)
    return prepareValidatedBackup(root)
}

private val REQUIRED_BACKUP_SECTION_KEYS = setOf(
    "themeSettings",
    "playerSettings",
    "danmakuSettings",
    "ngConfig",
    "playlists",
    "watchHistory",
    "searchHistory",
)

internal fun encodeValidatedBackupForExport(
    json: Json,
    root: BackupRootDto,
): Pair<ByteArray, PreparedBackupPayload> {
    val prepared = prepareValidatedBackup(root)
    val bytes = json.encodeToString(prepared.root).encodeToByteArray()
    require(bytes.size <= MAX_BACKUP_BYTES) { "バックアップは16 MiB以下にしてください" }
    return bytes to prepared
}

private fun sanitizeBackupPayload(root: BackupRootDto): PreparedBackupPayload {
    var excludedVideos = 0
    var excludedSearches = 0
    var adjustedUrls = 0
    var adjustedSettings = 0

    val sanitizedPlaylists = root.playlists.map { playlist ->
        val validItems = ArrayList<BackupPlaylistItemDto>(playlist.items.size)
        for (item in playlist.items) {
            if (!isStoredNicoVideoId(item.videoId)) {
                excludedVideos++
                continue
            }
            val safeThumb = validatedThumbnailUrl(item.thumbnailUrl)
            if (safeThumb != item.thumbnailUrl) adjustedUrls++
            validItems.add(item.copy(thumbnailUrl = safeThumb))
        }
        playlist.copy(items = validItems)
    }

    val sanitizedHistory = ArrayList<BackupWatchHistoryDto>(root.watchHistory.size)
    for (entry in root.watchHistory) {
        if (!isStoredNicoVideoId(entry.videoId)) {
            excludedVideos++
            continue
        }
        val safeThumb = validatedThumbnailUrl(entry.thumbnailUrl)
        if (safeThumb != entry.thumbnailUrl) adjustedUrls++
        sanitizedHistory.add(entry.copy(thumbnailUrl = safeThumb))
    }

    val sanitizedSearch = root.searchHistory.filter { item ->
        val keep = item.keyword.isNotBlank()
        if (!keep) excludedSearches++
        keep
    }

    val compiledRegexes = ArrayList<Regex>(root.ngConfig.ngRegexPatterns.size)
    val validRegexPatterns = ArrayList<String>(root.ngConfig.ngRegexPatterns.size)
    var excludedRegexes = 0
    for (pattern in root.ngConfig.ngRegexPatterns) {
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

    val reasons = buildList {
        if (excludedVideos > 0) add("不正な動画ID:${excludedVideos}件")
        if (excludedSearches > 0) add("空白の検索履歴:${excludedSearches}件")
        if (excludedRegexes > 0) add("不正または危険なNG正規表現:${excludedRegexes}件")
        if (adjustedUrls > 0) add("サムネイルURL補正:${adjustedUrls}件")
        if (adjustedSettings > 0) add("弾幕設定値の範囲補正:${adjustedSettings}件")
    }
    val sanitizedRoot = root.copy(
        danmakuSettings = root.danmakuSettings.copy(
            alpha = clampedAlpha,
            scale = clampedScale,
            speedScale = clampedSpeed,
        ),
        ngConfig = root.ngConfig.copy(ngRegexPatterns = validRegexPatterns),
        playlists = sanitizedPlaylists,
        watchHistory = sanitizedHistory,
        searchHistory = sanitizedSearch,
    )
    return PreparedBackupPayload(
        root = sanitizedRoot,
        compiledNgRegexes = compiledRegexes,
        report = BackupValidationReport(
            excludedItemCount = excludedVideos + excludedSearches + excludedRegexes,
            adjustedFieldCount = adjustedUrls + adjustedSettings,
            exclusionReasons = reasons,
        ),
    )
}

private const val SUPPORTED_BACKUP_VERSION = 1

private fun validatedThumbnailUrl(value: String): String =
    if (value.isEmpty() || parseHttpsUrl(value) != null) value else ""
