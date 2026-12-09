package com.github.stm7128.hycohyco.domain.model

import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

enum class PostedDateRange(val label: String, val daysAgo: Int?) {
    ALL("指定なし", null),
    WITHIN_24_HOURS("24時間以内", 1),
    WITHIN_1_WEEK("1週間以内", 7),
    WITHIN_1_MONTH("1ヶ月以内", 30),
    WITHIN_1_YEAR("1年以内", 365);

    fun startTimeGteIso(now: ZonedDateTime = ZonedDateTime.now(TOKYO)): String? =
        daysAgo?.let {
            now.withZoneSameInstant(TOKYO)
                .minusDays(it.toLong())
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        }

    private companion object {
        val TOKYO: ZoneId = ZoneId.of("Asia/Tokyo")
    }
}

enum class VideoDurationRange(val label: String, val minSeconds: Int?, val maxSeconds: Int?) {
    ALL("指定なし", null, null),
    UNDER_5_MIN("5分以内", null, 300),
    FIVE_TO_20_MIN("5〜20分", 300, 1200),
    OVER_20_MIN("20分以上", 1200, null)
}

enum class MinViewCountFilter(val label: String, val minCount: Int?) {
    ALL("指定なし", null),
    AT_LEAST_1K("1,000以上", 1_000),
    AT_LEAST_10K("1万以上", 10_000),
    AT_LEAST_50K("5万以上", 50_000),
    AT_LEAST_100K("10万以上", 100_000)
}

data class SearchFilterCriteria(
    val postedDate: PostedDateRange = PostedDateRange.ALL,
    val duration: VideoDurationRange = VideoDurationRange.ALL,
    val minViewCount: MinViewCountFilter = MinViewCountFilter.ALL
) {
    val activeCount: Int
        get() = listOf(postedDate.daysAgo, duration.minSeconds ?: duration.maxSeconds, minViewCount.minCount)
            .count { it != null }
    val isActive: Boolean get() = activeCount > 0
}
