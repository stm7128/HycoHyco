package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.data.api.parseHttpsUrl
import com.github.stm7128.hycohyco.domain.util.isStoredNicoVideoId
import java.util.regex.PatternSyntaxException

internal fun BackupRootDto.withValidatedVideos(): BackupRootDto =
    copy(
        playlists = playlists.map { playlist ->
            playlist.copy(items = playlist.items.filter { isStoredNicoVideoId(it.videoId) }.map { item ->
                item.copy(thumbnailUrl = validatedThumbnailUrl(item.thumbnailUrl))
            })
        },
        watchHistory = watchHistory.filter { isStoredNicoVideoId(it.videoId) }.map { entry ->
            entry.copy(thumbnailUrl = validatedThumbnailUrl(entry.thumbnailUrl))
        },
    )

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
