package com.github.stm7128.hycohyco.domain.util

import java.net.URI

/**
 * ニコニコ動画の URL・共有テキスト・クエリの解析結果
 */
sealed interface NicoParsedIntent {
    /**
     * 動画再生
     *
     * @property videoId 動画 ID (例: "sm9", "so12345")
     * @property startPositionMs 再生開始位置 (ミリ秒)
     */
    data class PlayVideo(
        val videoId: String,
        val startPositionMs: Long = 0L
    ) : NicoParsedIntent

    /**
     * ニコニコショート再生
     *
     * @property videoId 動画 ID (例: "ss46708330", "sm12345")
     * @property startPositionMs 再生開始位置 (ミリ秒)
     */
    data class PlayShort(
        val videoId: String,
        val startPositionMs: Long = 0L
    ) : NicoParsedIntent

    /**
     * ユーザープロフィール表示
     *
     * @property userId ユーザー ID (数値)
     */
    data class OpenUser(
        val userId: Long
    ) : NicoParsedIntent

    /**
     * マイリスト詳細表示
     *
     * @property mylistId マイリスト ID (数値)
     */
    data class OpenMylist(
        val mylistId: Long
    ) : NicoParsedIntent

    /**
     * シリーズ詳細表示
     *
     * @property seriesId シリーズ ID (数値)
     */
    data class OpenSeries(
        val seriesId: Long
    ) : NicoParsedIntent
}

/**
 * ニコニコの各種 URL、動画 ID、共有テキストを解析する純粋 Kotlin パーサー
 * (Android フレームワーク `android.net.Uri` に依存せず単体テスト可能)
 */
object NicoUrlParser {

    private val OFFICIAL_HOSTS = setOf("nicovideo.jp", "www.nicovideo.jp", "sp.nicovideo.jp")
    private val MIRROR_HOSTS = setOf("nicovideo.gay", "www.nicovideo.gay", "sp.nicovideo.gay")
    private val URL_REGEX = Regex("""[a-zA-Z][a-zA-Z0-9+.-]*://[^\s]+""")
    private val EXACT_URL_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://\S+$""")
    private val VIDEO_ID_REGEX = Regex("""(?i)\b(sm\d+|so\d+|nm\d+|ss\d+)\b""")
    private val EXACT_VIDEO_ID_REGEX = Regex("""(?i)^(sm\d+|so\d+|nm\d+|ss\d+)$""")
    private val USER_ID_REGEX = Regex("""(?i)\buser/(\d+)\b""")
    private val EXACT_USER_ID_REGEX = Regex("""(?i)^user/(\d+)$""")
    private val MYLIST_ID_REGEX = Regex("""(?i)\bmylist/(\d+)\b""")
    private val EXACT_MYLIST_ID_REGEX = Regex("""(?i)^mylist/(\d+)$""")
    private val SERIES_ID_REGEX = Regex("""(?i)\bseries/(\d+)\b""")
    private val EXACT_SERIES_ID_REGEX = Regex("""(?i)^series/(\d+)$""")

    private fun buildVideoIntent(
        videoId: String,
        startPositionMs: Long = 0L,
        forceShort: Boolean = false
    ): NicoParsedIntent {
        val normalized = videoId.lowercase()
        return if (forceShort || normalized.startsWith("ss")) {
            NicoParsedIntent.PlayShort(normalized, startPositionMs)
        } else {
            NicoParsedIntent.PlayVideo(normalized, startPositionMs)
        }
    }

    /**
     * 検索バー IME 送信向けに、入力全体が単独の URL または ID 形式に完全一致する場合のみ [NicoParsedIntent] を返す。
     */
    fun parseDirectSearchInput(query: String?): NicoParsedIntent? {
        val trimmed = query?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (EXACT_URL_REGEX.matches(trimmed)) {
            return parseUrlString(trimmed)
        }
        EXACT_VIDEO_ID_REGEX.matchEntire(trimmed)?.let { return buildVideoIntent(it.value) }
        EXACT_USER_ID_REGEX.matchEntire(trimmed)?.groupValues?.get(1)?.let(::parsePositiveLongId)?.let {
            return NicoParsedIntent.OpenUser(it)
        }
        EXACT_MYLIST_ID_REGEX.matchEntire(trimmed)?.groupValues?.get(1)?.let(::parsePositiveLongId)?.let {
            return NicoParsedIntent.OpenMylist(it)
        }
        EXACT_SERIES_ID_REGEX.matchEntire(trimmed)?.groupValues?.get(1)?.let(::parsePositiveLongId)?.let {
            return NicoParsedIntent.OpenSeries(it)
        }
        return null
    }

    /**
     * テキスト（URL、共有文字列、検索文字列など）を解析して [NicoParsedIntent] を返す
     */
    fun parse(text: String?): NicoParsedIntent? {
        if (text.isNullOrBlank()) return null
        val trimmed = text.trim()

        // 共有テキストに含まれる URL はホストを検証し、ID 抽出の対象から取り除く。
        for (url in URL_REGEX.findAll(trimmed)) {
            parseUrlString(url.value)?.let { return it }
        }
        val textWithoutUrls = URL_REGEX.replace(trimmed, " ")

        // 3. 単体の動画 ID (sm12345, so12345, nm12345, ss12345)
        val videoMatch = VIDEO_ID_REGEX.find(textWithoutUrls)
        if (videoMatch != null) {
            return buildVideoIntent(videoMatch.value)
        }

        // 4. ユーザー ID 形式 ("user/12345")
        USER_ID_REGEX.findAll(textWithoutUrls)
            .firstNotNullOfOrNull { parsePositiveLongId(it.groupValues[1]) }
            ?.let { return NicoParsedIntent.OpenUser(it) }

        // 5. マイリスト ID 形式 ("mylist/12345")
        MYLIST_ID_REGEX.findAll(textWithoutUrls)
            .firstNotNullOfOrNull { parsePositiveLongId(it.groupValues[1]) }
            ?.let { return NicoParsedIntent.OpenMylist(it) }

        // 6. シリーズ ID 形式 ("series/12345")
        SERIES_ID_REGEX.findAll(textWithoutUrls)
            .firstNotNullOfOrNull { parsePositiveLongId(it.groupValues[1]) }
            ?.let { return NicoParsedIntent.OpenSeries(it) }

        return null
    }

    /**
     * URL 文字列を解析する (Android SDK 非依存)
     */
    fun parseUrlString(urlString: String): NicoParsedIntent? {
        val uri = runCatching { URI(urlString) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if ((scheme != "https" && scheme != "http") || uri.rawUserInfo != null) return null
        val isDefaultPort = uri.port == -1 || (scheme == "https" && uri.port == 443) || (scheme == "http" && uri.port == 80)
        if (!isDefaultPort) return null
        val host = uri.host?.lowercase() ?: return null
        val isOfficial = host in OFFICIAL_HOSTS
        val isMirror = host in MIRROR_HOSTS
        if (!isOfficial && !isMirror && host != "nico.ms") return null
        val path = uri.rawPath.orEmpty()
        val query = uri.rawQuery.orEmpty()

        // 開始時刻 (?from=120 や ?start=120 や ?from=01:23) の抽出
        val queryParams = buildMap {
            for (part in query.split("&")) {
                val idx = part.indexOf('=')
                if (idx > 0) {
                    putIfAbsent(part.substring(0, idx), part.substring(idx + 1))
                }
            }
        }
        val fromParam = queryParams["from"] ?: queryParams["start"]
        val startPositionMs = parseNicoStartMs(fromParam)

        // 1. nicovideo.jp (www / sp 含む) および nicovideo.gay (動画 / ショート限定)
        if (isOfficial || isMirror) {
            if (path.startsWith("/shorts/")) {
                extractExactVideoId(path.removePrefix("/shorts/"))?.let {
                    return buildVideoIntent(it, startPositionMs, forceShort = true)
                }
                return null
            }
            if (path.startsWith("/watch/")) {
                extractExactVideoId(path.removePrefix("/watch/"))?.let {
                    return buildVideoIntent(it, startPositionMs)
                }
                return null
            }
            if (isOfficial && path.startsWith("/user/")) {
                return extractPositiveLongId(path.removePrefix("/user/"))?.let(NicoParsedIntent::OpenUser)
            }
            if (isOfficial && path.startsWith("/mylist/")) {
                return extractPositiveLongId(path.removePrefix("/mylist/"))?.let(NicoParsedIntent::OpenMylist)
            }
            if (isOfficial && path.startsWith("/series/")) {
                return extractPositiveLongId(path.removePrefix("/series/"))?.let(NicoParsedIntent::OpenSeries)
            }
            return null
        }

        // 2. 短縮 URL nico.ms
        if (host == "nico.ms") {
            if (path.startsWith("/user/")) {
                return extractPositiveLongId(path.removePrefix("/user/"))?.let(NicoParsedIntent::OpenUser)
            }
            if (path.startsWith("/mylist/")) {
                return extractPositiveLongId(path.removePrefix("/mylist/"))?.let(NicoParsedIntent::OpenMylist)
            }
            if (path.startsWith("/series/")) {
                return extractPositiveLongId(path.removePrefix("/series/"))?.let(NicoParsedIntent::OpenSeries)
            }
            return extractExactVideoId(path.removePrefix("/"))?.let {
                buildVideoIntent(it, startPositionMs)
            }
        }

        return null
    }

    private fun extractSingleSegment(remainder: String): String? {
        val trimmed = if (remainder.endsWith("/")) remainder.dropLast(1) else remainder
        return trimmed.takeIf { it.isNotEmpty() && '/' !in it }
    }

    private fun extractExactVideoId(remainder: String): String? =
        extractSingleSegment(remainder)?.takeIf { EXACT_VIDEO_ID_REGEX.matches(it) }

    private fun extractPositiveLongId(remainder: String): Long? =
        extractSingleSegment(remainder)?.let(::parsePositiveLongId)

    private fun parsePositiveLongId(raw: String): Long? =
        raw.toLongOrNull()?.takeIf { it > 0L }
}
