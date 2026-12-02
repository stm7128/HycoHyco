package com.github.stm7128.hycohyco.ui.designsystem.components

import java.util.Calendar
import java.util.TimeZone

internal const val NICONICO_MIN_YEAR = 2007
internal const val MILLIS_PER_DAY = 86_400_000L

private val JST_TIME_ZONE: TimeZone = TimeZone.getTimeZone("Asia/Tokyo")
private val UTC_TIME_ZONE: TimeZone = TimeZone.getTimeZone("UTC")

/**
 * 指定時刻における日本時間（Asia/Tokyo）の「今日 23:59:59.999」に対応する
 * UTC 基準カレンダー日付ミリ秒を返す。
 */
internal fun calculateTodayJstUtcEndMillis(
    nowUtcMillis: Long = System.currentTimeMillis()
): Long {
    val jstNow = Calendar.getInstance(JST_TIME_ZONE).apply {
        timeInMillis = nowUtcMillis
    }
    return Calendar.getInstance(UTC_TIME_ZONE).apply {
        clear()
        set(
            jstNow.get(Calendar.YEAR),
            jstNow.get(Calendar.MONTH),
            jstNow.get(Calendar.DAY_OF_MONTH),
            23,
            59,
            59
        )
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis
}

/**
 * 指定時刻における日本時間（Asia/Tokyo）の西暦年を返す。
 */
internal fun calculateCurrentJstYear(
    nowUtcMillis: Long = System.currentTimeMillis()
): Int {
    val jstNow = Calendar.getInstance(JST_TIME_ZONE).apply {
        timeInMillis = nowUtcMillis
    }
    return jstNow.get(Calendar.YEAR)
}

/**
 * UTC 日付ミリ秒が過去ログ選択上限（JST 当日末尾）以下かを判定する。
 */
internal fun isSelectableNiconicoDate(
    utcTimeMillis: Long,
    maxUtcEndMillis: Long
): Boolean = utcTimeMillis <= maxUtcEndMillis

/**
 * 年がニコニコ動画開始年（2007年）〜上限年の範囲内かを判定する。
 */
internal fun isSelectableNiconicoYear(
    year: Int,
    maxYear: Int,
    minYear: Int = NICONICO_MIN_YEAR
): Boolean = year in minYear..maxYear

/**
 * DatePicker が返す UTC 日付ミリ秒を、日本時間 (Asia/Tokyo) の当日 23:59:59 の UNIX 秒と
 * 表示ラベル（`yyyy/MM/dd`）へ変換する。
 */
fun convertUtcDateMillisToJstEndOfDay(utcMillis: Long): Pair<Long, String> {
    val utcCal = Calendar.getInstance(UTC_TIME_ZONE).apply {
        timeInMillis = utcMillis
    }
    val year = utcCal.get(Calendar.YEAR)
    val month = utcCal.get(Calendar.MONTH)
    val day = utcCal.get(Calendar.DAY_OF_MONTH)

    val jstCal = Calendar.getInstance(JST_TIME_ZONE).apply {
        clear()
        set(year, month, day, 23, 59, 59)
        set(Calendar.MILLISECOND, 0)
    }
    val timestampSec = jstCal.timeInMillis / 1000L
    val dateLabel = "%04d/%02d/%02d".format(year, month + 1, day)
    return timestampSec to dateLabel
}
