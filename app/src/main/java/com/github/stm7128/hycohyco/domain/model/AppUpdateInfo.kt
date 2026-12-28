package com.github.stm7128.hycohyco.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * SemVer 形式（`major.minor.patch`）の比較用バージョン表現。
 * `-debug` や `+build` 等のサフィックスを除いた本体バージョンを比較する。
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<SemanticVersion> {

    override fun compareTo(other: SemanticVersion): Int = when {
        major != other.major -> major.compareTo(other.major)
        minor != other.minor -> minor.compareTo(other.minor)
        else -> patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val BODY_PATTERN = Regex("""^(\d+)\.(\d+)(?:\.(\d+))?$""")

        /** `v1.3.2` や `1.3.2-debug` 等の文字列から [SemanticVersion] を解析する */
        fun parse(raw: String): SemanticVersion? {
            val trimmed = raw.trim().removePrefix("v").removePrefix("V")
            if (trimmed.isBlank()) return null
            val core = trimmed.substringBefore('-').substringBefore('+')
            val match = BODY_PATTERN.matchEntire(core) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].ifBlank { "0" }.toIntOrNull() ?: return null
            return SemanticVersion(major, minor, patch)
        }

        /** 表示用に `v1.3.2` 形式へ正規化する */
        fun normalizeDisplay(raw: String): String =
            parse(raw)?.let { "v$it" } ?: raw.trim().ifBlank { "unknown" }

        /** [latestVersion] が [currentVersion] より新しいかを判定する */
        fun isNewer(currentVersion: String, latestVersion: String): Boolean {
            val current = parse(currentVersion) ?: return false
            val latest = parse(latestVersion) ?: return false
            return latest > current
        }
    }
}

@Serializable
internal data class EmbeddedUpdatePayload(
    val important: Boolean = false,
    val notice: String = "",
    val features: List<String> = emptyList(),
    val fixes: List<String> = emptyList(),
    val improvements: List<String> = emptyList(),
)

/**
 * リリースノート本文から抽出・構造化されたアップデート案内情報
 */
data class ParsedReleaseNotes(
    val important: Boolean = false,
    val notice: String = "",
    val features: List<String> = emptyList(),
    val fixes: List<String> = emptyList(),
    val improvements: List<String> = emptyList(),
    val isStructuredFromJson: Boolean = false,
) {
    val totalItemCount: Int get() = features.size + fixes.size + improvements.size
}

/**
 * アプリ内アップデート確認で取得する最新リリース情報
 */
data class AppReleaseInfo(
    val tagName: String,
    val displayVersion: String,
    val htmlUrl: String,
    val downloadUrl: String,
    val publishedAtIso: String,
    val displayDate: String,
    val notes: ParsedReleaseNotes,
    val apkSha256: String? = null,
)

/**
 * GitHub Releases 一覧 API の 1 ページ分の取得結果。
 */
data class AppReleasePage(
    val releases: List<AppReleaseInfo>,
    val page: Int,
    val hasNextPage: Boolean,
)

/**
 * 起動時自動アップデート確認の実行間隔プリセット
 */
enum class AppUpdateCheckInterval(
    val storageName: String,
    val displayName: String,
    val durationMs: Long,
) {
    SIX_HOURS("6h", "6 時間", 6L * 60L * 60L * 1000L),
    TWELVE_HOURS("12h", "12 時間", 12L * 60L * 60L * 1000L),
    TWENTY_FOUR_HOURS("24h", "24 時間", 24L * 60L * 60L * 1000L),
    THREE_DAYS("3d", "3 日", 3L * 24L * 60L * 60L * 1000L),
    SEVEN_DAYS("7d", "7 日", 7L * 24L * 60L * 60L * 1000L);

    companion object {
        fun fromStorageName(raw: String?): AppUpdateCheckInterval =
            entries.firstOrNull { it.storageName.equals(raw, ignoreCase = true) } ?: TWENTY_FOUR_HOURS
    }
}

/**
 * 自動更新チェックのクールダウン・通知抑止判定ポリシー
 */
object AppUpdatePolicy {
    const val AUTO_CHECK_COOLDOWN_MS: Long = 24L * 60L * 60L * 1000L

    /** 起動時バックグラウンドチェックを実行すべきかを判定する */
    fun shouldRunAutoCheck(
        autoCheckEnabled: Boolean,
        lastCheckEpochMs: Long,
        nowEpochMs: Long,
        checkIntervalMs: Long = AUTO_CHECK_COOLDOWN_MS,
    ): Boolean {
        if (!autoCheckEnabled) return false
        if (lastCheckEpochMs <= 0L) return true
        return (nowEpochMs - lastCheckEpochMs) >= checkIntervalMs.coerceAtLeast(0L)
    }

    /** 取得したリリースを起動時自動シートとして表示すべきかを判定する */
    fun shouldShowAutoPrompt(
        currentVersion: String,
        release: AppReleaseInfo,
        ignoredTag: String,
    ): Boolean {
        if (!SemanticVersion.isNewer(currentVersion, release.tagName)) return false
        val normalizedIgnored = ignoredTag.trim()
        if (normalizedIgnored.isNotEmpty() && release.tagName.equals(normalizedIgnored, ignoreCase = true)) {
            return false
        }
        return true
    }

    /** ISO-8601 日時文字列 (`2026-12-08T...`) を `2026/12/08` 形式へ整形する */
    fun formatDisplayDate(publishedAtIso: String): String {
        val datePart = publishedAtIso.trim().take(10)
        return if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(datePart)) {
            datePart.replace('-', '/')
        } else {
            ""
        }
    }
}

/**
 * GitHub Release `body` から非表示埋め込み JSON を優先抽出し、
 * 未対応リリースでは Markdown 見出し／箇条書きをカテゴリ分類へフォールバック整形するパーサー。
 */
object ReleaseNotesParser {
    private val EMBEDDED_JSON_REGEX = Regex("""<!--\s*hyco-update:(\{[\s\S]*?\})\s*-->""")
    private val HTML_COMMENT_REGEX = Regex("""<!--[\s\S]*?-->""")
    private val MARKDOWN_LINK_REGEX = Regex("""\[([^]]+)]\([^)]+\)""")
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private enum class FallbackSection {
        FEATURES,
        FIXES,
        IMPROVEMENTS,
    }

    fun parse(body: String): ParsedReleaseNotes {
        if (body.isBlank()) return ParsedReleaseNotes()
        parseEmbeddedJson(body)?.let { return it }
        return parseMarkdownFallback(body)
    }

    private fun parseEmbeddedJson(body: String): ParsedReleaseNotes? {
        val rawJson = EMBEDDED_JSON_REGEX.find(body)?.groupValues?.getOrNull(1) ?: return null
        val payload = try {
            json.decodeFromString<EmbeddedUpdatePayload>(rawJson)
        } catch (_: Exception) {
            return null
        }
        val notice = payload.notice.trim()
        val features = payload.features.map { it.trim() }.filter { it.isNotBlank() }
        val fixes = payload.fixes.map { it.trim() }.filter { it.isNotBlank() }
        val improvements = payload.improvements.map { it.trim() }.filter { it.isNotBlank() }
        if (notice.isBlank() && features.isEmpty() && fixes.isEmpty() && improvements.isEmpty()) {
            return null
        }
        return ParsedReleaseNotes(
            important = payload.important,
            notice = notice,
            features = features,
            fixes = fixes,
            improvements = improvements,
            isStructuredFromJson = true,
        )
    }

    private fun parseMarkdownFallback(body: String): ParsedReleaseNotes {
        val cleaned = body.replace(HTML_COMMENT_REGEX, "")
        val features = mutableListOf<String>()
        val fixes = mutableListOf<String>()
        val improvements = mutableListOf<String>()
        val noticeLines = mutableListOf<String>()
        var currentSection = FallbackSection.IMPROVEMENTS
        var hasImportantAlert = false

        for (rawLine in cleaned.lineSequence()) {
            val line = rawLine.trim()
            if (line.startsWith("## What's Changed", ignoreCase = true) ||
                line.startsWith("**Full Changelog**", ignoreCase = true) ||
                line.contains("不具合報告・機能要望")
            ) {
                break
            }
            if (line.isBlank() || line == "---") continue
            if (line.startsWith(">")) {
                val content = line.removePrefix(">").trim()
                if (content.contains("[!IMPORTANT]", ignoreCase = true)) {
                    hasImportantAlert = true
                } else if (!content.startsWith("[!") && content.isNotBlank()) {
                    noticeLines.add(stripMarkdown(content))
                }
                continue
            }
            if (line.startsWith("#")) {
                currentSection = classifyHeading(line)
                continue
            }
            if (line.startsWith("- ") || line.startsWith("* ")) {
                val item = stripMarkdown(line.drop(2))
                if (item.isNotBlank()) {
                    when (classifyBulletItem(item, currentSection)) {
                        FallbackSection.FEATURES -> features.add(item)
                        FallbackSection.FIXES -> fixes.add(item)
                        FallbackSection.IMPROVEMENTS -> improvements.add(item)
                    }
                }
            }
        }
        return ParsedReleaseNotes(
            important = hasImportantAlert,
            notice = noticeLines.joinToString("\n"),
            features = features,
            fixes = fixes,
            improvements = improvements,
            isStructuredFromJson = false,
        )
    }

    private fun classifyHeading(heading: String): FallbackSection = when {
        heading.contains("新機能") || heading.contains("Feature", ignoreCase = true) ->
            FallbackSection.FEATURES
        heading.contains("修正") || heading.contains("Fix", ignoreCase = true) || heading.contains("Bug", ignoreCase = true) ->
            FallbackSection.FIXES
        else -> FallbackSection.IMPROVEMENTS
    }

    private fun classifyBulletItem(item: String, fallback: FallbackSection): FallbackSection = when {
        item.contains("修正") || item.contains("解消") || item.contains("fix", ignoreCase = true) ->
            FallbackSection.FIXES
        item.contains("新機能") || item.contains("追加") ->
            FallbackSection.FEATURES
        else -> fallback
    }

    private fun stripMarkdown(text: String): String = text
        .replace(MARKDOWN_LINK_REGEX, "$1")
        .replace("**", "")
        .replace("`", "")
        .trim()
}
