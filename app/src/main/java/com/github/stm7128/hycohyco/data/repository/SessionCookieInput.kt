package com.github.stm7128.hycohyco.data.repository

/** Cookie 値単体と user_session=値 を受け付ける。 */
internal fun normalizeSessionCookie(input: String): String? {
    if (input.any { it.isISOControl() }) return null
    val value = input.trim().removePrefix("user_session=")
    if (!input.trim().startsWith("user_session=") && '=' in value) return null
    if (value.isEmpty() || value.equals("deleted", ignoreCase = true)) return null
    if (value.any { it !in '!'..'~' || it in "\",;\\" }) return null
    return "user_session=$value"
}
