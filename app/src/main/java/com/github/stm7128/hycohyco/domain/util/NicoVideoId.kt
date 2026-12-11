package com.github.stm7128.hycohyco.domain.util

private val storedNicoVideoIdPattern = Regex("[a-zA-Z0-9_-]{1,32}")

/** ローカル保存で扱う動画 ID の形式を検証する。 */
internal fun isStoredNicoVideoId(value: String): Boolean = storedNicoVideoIdPattern.matches(value)
