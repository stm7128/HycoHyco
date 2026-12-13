package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.data.api.parseHttpsUrl
import com.github.stm7128.hycohyco.domain.util.isStoredNicoVideoId
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.regex.PatternSyntaxException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
    val root = json.decodeFromString<BackupRootDto>(bytes.decodeToString(throwOnInvalidSequence = true))
    return prepareValidatedBackup(root)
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

internal const val MAX_IMPORTED_REGEX_LENGTH = 200
private const val MAX_REPEAT_COUNT = 200
private const val MAX_FINITE_REPEAT_CHOICES = 128

// コメントモードや先読みなどを除き、グループの構造を静的に検査できる構文だけ許可する。
private val supportedGroupPrefix = Regex("""\(\?(?::|<[A-Za-z][A-Za-z0-9]*>|[idmsuU]*-?[idmsuU]+[:)])""")
private val countedRepeat = Regex("""\{([0-9]+)(?:,([0-9]*))?}""")

internal fun compileImportedNgRegex(pattern: String): Regex? {
    if (pattern.length > MAX_IMPORTED_REGEX_LENGTH || !hasSafeRegexStructure(pattern)) return null
    return try {
        Regex(pattern)
    } catch (_: PatternSyntaxException) {
        null
    }
}

private class RegexGroup {
    var hasAlternative = false
    var hasRepeat = false
}

/**
 * 先に構造を検査し、反復の入れ子・選択肢全体の反復・後方参照を除外する。
 * 単独の無制限反復のみ許可し、範囲指定を組み合わせた場合の選択数にも上限を設ける。
 */
private fun hasSafeRegexStructure(pattern: String): Boolean {
    val groups = ArrayDeque<RegexGroup>().apply { addLast(RegexGroup()) }
    var closedGroup: RegexGroup? = null
    var hasUnboundedRepeat = false
    var finiteRepeatChoices = MAX_FINITE_REPEAT_CHOICES
    var index = 0
    while (index < pattern.length) {
        val token = pattern[index]
        val precedingGroup = closedGroup
        closedGroup = null
        when (token) {
            '\\' -> index = endOfEscape(pattern, index) ?: return false
            '[' -> index = endOfCharacterClass(pattern, index) ?: return false
            '(' -> {
                if (pattern.getOrNull(index + 1) == '?') {
                    val prefix = supportedGroupPrefix.matchAt(pattern, index) ?: return false
                    index = prefix.range.last + 1
                    if (prefix.value.endsWith(')')) continue
                } else {
                    index++
                }
                groups.addLast(RegexGroup())
            }
            ')' -> {
                if (groups.size == 1) return false
                val group = groups.removeLast()
                val parent = groups.last()
                parent.hasAlternative = parent.hasAlternative || group.hasAlternative
                parent.hasRepeat = parent.hasRepeat || group.hasRepeat
                closedGroup = group
                index++
            }
            '|' -> {
                groups.last().hasAlternative = true
                index++
            }
            '*', '+', '?', '{' -> {
                if (precedingGroup?.hasAlternative == true || precedingGroup?.hasRepeat == true) return false
                groups.last().hasRepeat = true
                if (token == '{') {
                    val repeat = countedRepeat.matchAt(pattern, index) ?: return false
                    val minimum = repeat.groupValues[1].toIntOrNull() ?: return false
                    if (minimum > MAX_REPEAT_COUNT) return false
                    val upperBound = repeat.groups[2]?.value
                    if (upperBound == "") {
                        if (hasUnboundedRepeat) return false
                        hasUnboundedRepeat = true
                    } else {
                        val maximum = upperBound?.toIntOrNull() ?: if (upperBound == null) minimum else return false
                        if (maximum !in minimum..MAX_REPEAT_COUNT) return false
                        finiteRepeatChoices /= maximum - minimum + 1
                    }
                    index = repeat.range.last + 1
                } else {
                    if (token == '?') {
                        finiteRepeatChoices /= 2
                    } else {
                        if (hasUnboundedRepeat) return false
                        hasUnboundedRepeat = true
                    }
                    index++
                }
                if (finiteRepeatChoices == 0) return false
                val modifier = pattern.getOrNull(index)
                if (modifier == '?' || modifier == '+') index++
            }
            else -> index++
        }
    }
    return groups.size == 1
}

private fun endOfEscape(pattern: String, start: Int): Int? {
    val escaped = pattern.getOrNull(start + 1) ?: return null
    if (escaped in '1'..'9' || escaped in "kRX") return null
    if (escaped == 'c') return if (pattern.getOrNull(start + 2) == null) null else start + 3
    if (escaped == 'Q') {
        val end = pattern.indexOf("\\E", start + 2)
        return if (end >= 0) end + 2 else pattern.length
    }
    if (escaped in "pPxN" && pattern.getOrNull(start + 2) == '{') {
        val end = pattern.indexOf('}', start + 3)
        return if (end >= 0) end + 1 else null
    }
    return start + 2
}

private fun endOfCharacterClass(pattern: String, start: Int): Int? {
    var depth = 0
    var index = start
    while (index < pattern.length) {
        when (pattern[index]) {
            '\\' -> index = endOfEscape(pattern, index) ?: return null
            '[' -> {
                depth++
                index++
                if (pattern.getOrNull(index) == '^') index++
                if (pattern.getOrNull(index) == ']') return null
            }
            ']' -> {
                depth--
                index++
                if (depth == 0) return index
            }
            else -> index++
        }
    }
    return null
}
