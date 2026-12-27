package com.github.stm7128.hycohyco.domain.model

import java.util.Locale

/**
 * 弾幕（動画コメント）描画に使用する互換フォントモード。
 */
enum class DanmakuFontMode(
    val label: String,
    val description: String,
) {
    /** 端末標準フォント（公式 Android 版と同等） */
    SYSTEM(
        label = "端末標準",
        description = "OS 標準の sans-serif / serif を使用します（追加容量 0 MB）",
    ),

    /** 公式 Noto JP 互換パック */
    NOTO_COMPAT(
        label = "Noto 互換パック",
        description = "Noto Sans JP / Noto Serif JP を使用します（要ダウンロード・約 14.7 MB）",
    ),

    /** 利用者が端末内から選択したカスタムフォント */
    CUSTOM(
        label = "カスタム",
        description = "選択した .ttf / .otf / .ttc ファイルをスロットごとに適用します",
    );

    companion object {
        fun fromName(name: String?): DanmakuFontMode =
            entries.find { it.name == name } ?: SYSTEM
    }
}

/**
 * 弾幕コメントのフォント種別（`defont` / `gothic` / `mincho`）に対応する設定スロット。
 */
enum class DanmakuFontSlot(
    val label: String,
    val roleSummary: String,
    val storageFileName: String,
) {
    DEFONT(
        label = "標準（defont）",
        roleSummary = "通常コメント（太字ゴシック相当）",
        storageFileName = "defont.font",
    ),
    GOTHIC(
        label = "ゴシック（gothic）",
        roleSummary = "gothic 指定（通常ゴシック相当）",
        storageFileName = "gothic.font",
    ),
    MINCHO(
        label = "明朝（mincho）",
        roleSummary = "mincho 指定（職人コメント用）",
        storageFileName = "mincho.font",
    ),
}

/**
 * 永続化対象のコメント互換フォント設定。
 *
 * @property mode 現在の適用モード
 * @property customFileNames カスタムスロット別の表示用ファイル名（未設定はキーなし）
 */
data class DanmakuFontConfig(
    val mode: DanmakuFontMode = DanmakuFontMode.SYSTEM,
    val customFileNames: Map<DanmakuFontSlot, String> = emptyMap(),
) {
    fun customFileNameOf(slot: DanmakuFontSlot): String? =
        customFileNames[slot]?.takeIf { it.isNotBlank() }

    val hasAnyCustomFile: Boolean
        get() = DanmakuFontSlot.entries.any { customFileNameOf(it) != null }

    fun withCustomFileName(slot: DanmakuFontSlot, fileName: String?): DanmakuFontConfig {
        val next = customFileNames.toMutableMap()
        val normalized = fileName?.trim()?.takeIf { it.isNotEmpty() }
        if (normalized == null) {
            next.remove(slot)
        } else {
            next[slot] = normalized
        }
        return copy(customFileNames = next)
    }
}

/**
 * 端末内に保存されている互換フォントファイルの状態スナップショット。
 */
data class DanmakuFontPackStatus(
    val installedFileCount: Int = 0,
    val totalExpectedCount: Int = DanmakuFontSpecs.NOTO_PACK_FILE_COUNT,
    val notoTotalBytes: Long = 0L,
    val customSlotBytes: Map<DanmakuFontSlot, Long> = emptyMap(),
) {
    val isComplete: Boolean
        get() = totalExpectedCount > 0 && installedFileCount >= totalExpectedCount

    val hasPartialNotoFiles: Boolean
        get() = installedFileCount in 1 until totalExpectedCount

    val totalCustomBytes: Long
        get() = customSlotBytes.values.sum()

    val totalUsedBytes: Long
        get() = notoTotalBytes + totalCustomBytes
}

/**
 * コメント互換フォントの共通仕様・検証ルール・案内文言定数。
 */
object DanmakuFontSpecs {
    const val NOTO_PACK_FILE_COUNT = 3
    const val MAX_NOTO_FILE_BYTES = 25L * 1024L * 1024L
    const val MAX_CUSTOM_FILE_BYTES = 30L * 1024L * 1024L
    const val MAX_DISPLAY_FILE_NAME_LENGTH = 120

    val ALLOWED_CUSTOM_EXTENSIONS: Set<String> = setOf("ttf", "otf", "ttc")

    const val COMPAT_GUIDE_MESSAGE =
        "Pixel などの一般的な Android（AOSP ベース）端末では標準で Noto フォントが使われているため、" +
            "通常は変更不要です。端末のフォントを変更している場合や、明朝体が正しく表示されない端末で" +
            "職人コメントの崩れを抑えたい場合にご利用ください。"

    const val NOTO_LICENSE_NOTICE =
        "互換フォントパック（Noto Sans JP / Noto Serif JP）は SIL Open Font License 1.1 で提供されています。"

    const val COMMERCIAL_FONT_NOTICE =
        "MS Pゴシック / 游ゴシック / 游明朝 などの商用フォントはアプリに含まれません。" +
            "利用者が正当に保有するフォントファイルをご自身で選択してご利用ください。"

    /**
     * ファイル名が許可されたフォント拡張子（`.ttf` / `.otf` / `.ttc`）かどうかを判定する。
     */
    fun isAllowedCustomFontExtension(fileName: String): Boolean {
        val cleanName = fileName.trim()
        val dotIndex = cleanName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex >= cleanName.lastIndex) return false
        val extension = cleanName.substring(dotIndex + 1).lowercase(Locale.US)
        return extension in ALLOWED_CUSTOM_EXTENSIONS
    }

    /**
     * 表示用ファイル名からパス区切りや制御文字を取り除き、安全な長さへ正規化する。
     */
    fun sanitizeDisplayFileName(rawName: String?, fallback: String = "custom.font"): String {
        val base = rawName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.replace(Regex("[\\r\\n\\t\\p{Cntrl}]"), "")
            ?.trim()
            .orEmpty()
        return if (base.isEmpty()) fallback else base.take(MAX_DISPLAY_FILE_NAME_LENGTH)
    }

    /**
     * バイト数を設定画面向けの短い容量表記へ整形する。
     */
    fun formatFontSizeBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> String.format(Locale.US, "%d KB", (safe + 512L) / 1024L)
            else -> "$safe B"
        }
    }
}
