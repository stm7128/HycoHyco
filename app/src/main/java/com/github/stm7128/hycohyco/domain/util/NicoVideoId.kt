package com.github.stm7128.hycohyco.domain.util

private val storedNicoVideoIdPattern = Regex("[a-zA-Z0-9_-]{1,32}")

/** ニコニコ動画 ID（sm / nm / so / ss + 数字）の正規表現本体 */
internal const val NICO_VIDEO_ID_SOURCE = """(?:sm|nm|so|ss)\d+"""

/** 動画 ID の完全一致判定用正規表現 */
internal val nicoVideoIdPattern = Regex(NICO_VIDEO_ID_SOURCE, RegexOption.IGNORE_CASE)

/** テキスト中から単独の動画 ID を抽出する正規表現 */
internal val nicoVideoIdWordPattern = Regex("""\b$NICO_VIDEO_ID_SOURCE\b""", RegexOption.IGNORE_CASE)

/** ローカル保存で扱う動画 ID の形式を検証する。 */
internal fun isStoredNicoVideoId(value: String): Boolean = storedNicoVideoIdPattern.matches(value)
