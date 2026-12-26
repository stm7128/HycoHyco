package com.github.stm7128.hycohyco.domain.model

import com.github.stm7128.hycohyco.domain.util.DateTimeFormatters
import java.util.Locale

/**
 * ダウンロード保存済み動画のドメインモデル
 */
data class DownloadedVideoItem(
    val videoId: String,
    val title: String,
    val durationMs: Long,
    val ownerName: String = "",
    val thumbnailUrl: String = "",
    val downloadType: DownloadType = DownloadType.VIDEO_AND_DANMAKU,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progressPercent: Int = 0,
    val mediaFilePath: String? = null,
    val commentsFilePath: String? = null,
    val thumbnailFilePath: String? = null,
    val mediaSizeBytes: Long = 0L,
    val commentsSizeBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val errorMessage: String? = null,
    val ownerAccountKey: String = ACCOUNT_KEY_UNKNOWN,
    val reservationId: String = "",
) {
    /** メディア + コメントの合計ファイル容量 (バイト) */
    val totalSizeBytes: Long
        get() = mediaSizeBytes + commentsSizeBytes

    /** 人間可読なフォーマット済み合計ファイルサイズ (例: "45.2 MB") */
    val formattedTotalSize: String
        get() = formatFileSize(totalSizeBytes)

    /** フォーマット済み再生時間 (例: "04:15", 1 時間以上は "1:04:15") */
    val formattedDuration: String
        get() = DateTimeFormatters.formatDurationMs(durationMs)

    companion object {
        const val ACCOUNT_KEY_GUEST = "GUEST"
        const val ACCOUNT_KEY_UNKNOWN = "UNKNOWN"

        fun accountKeyForSession(userId: Long, isLoggedIn: Boolean): String =
            if (isLoggedIn && userId > 0L) "user:$userId" else ACCOUNT_KEY_GUEST

        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB")
            var size = bytes.toDouble()
            var unitIndex = 0
            while (size >= 1024.0 && unitIndex < units.size - 1) {
                size /= 1024.0
                unitIndex++
            }
            return String.format(Locale.getDefault(), "%.1f %s", size, units[unitIndex])
        }
    }
}
