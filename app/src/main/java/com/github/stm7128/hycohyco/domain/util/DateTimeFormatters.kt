package com.github.stm7128.hycohyco.domain.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * スレッドセーフかつ高効率な日付・時刻フォーマッター集
 * (SimpleDateFormat の毎度生成による GC 負荷を抑止)
 */
object DateTimeFormatters {
    private val DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.JAPAN)
            .withZone(ZoneId.systemDefault())

    private val DATE_TIME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.ROOT)
            .withZone(ZoneId.systemDefault())

    private val BACKUP_FILENAME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd_HHmm", Locale.ROOT)
            .withZone(ZoneId.systemDefault())

    private val BACKUP_SECOND_FILENAME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT)
            .withZone(ZoneId.systemDefault())

    /**
     * Unix エポックミリ秒を "yyyy-MM-dd" 形式の文字列へ変換
     */
    fun formatEpochMillisToDate(millis: Long): String {
        if (millis <= 0L) return ""
        return try {
            DATE_FORMATTER.format(Instant.ofEpochMilli(millis))
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Unix エポックミリ秒を "yyyy/MM/dd HH:mm" 形式の文字列へ変換
     */
    fun formatEpochMillisToDateTime(millis: Long): String {
        if (millis <= 0L) return ""
        return try {
            DATE_TIME_FORMATTER.format(Instant.ofEpochMilli(millis))
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * 秒数を "mm:ss" または 1 時間以上では "h:mm:ss" 形式の文字列へ変換（Locale.ROOT 基準）
     */
    fun formatDurationSeconds(totalSeconds: Long): String {
        val safeSeconds = totalSeconds.coerceAtLeast(0L)
        val hours = safeSeconds / 3600L
        val minutes = (safeSeconds % 3600L) / 60L
        val seconds = safeSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
        }
    }

    /**
     * ミリ秒を "mm:ss" または 1 時間以上では "h:mm:ss" 形式の文字列へ変換（Locale.ROOT 基準）
     */
    fun formatDurationMs(millis: Long): String =
        formatDurationSeconds((millis / 1000L).coerceAtLeast(0L))

    /**
     * バックアップファイル名用の現在日時文字列 ("yyyyMMdd_HHmm")
     */
    fun formatCurrentForBackup(): String {
        return try {
            BACKUP_FILENAME_FORMATTER.format(Instant.now())
        } catch (_: Exception) {
            "backup"
        }
    }

    /**
     * 自動バックアップファイル名用の秒精度日時文字列 ("yyyyMMdd_HHmmss")
     */
    fun formatEpochMillisForBackup(millis: Long): String {
        if (millis <= 0L) return "backup"
        return try {
            BACKUP_SECOND_FILENAME_FORMATTER.format(Instant.ofEpochMilli(millis))
        } catch (_: Exception) {
            "backup"
        }
    }
}
