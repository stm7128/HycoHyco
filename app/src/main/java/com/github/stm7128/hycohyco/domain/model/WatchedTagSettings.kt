package com.github.stm7128.hycohyco.domain.model

import java.util.Locale

const val MAX_WATCHED_TAGS = 50
const val MAX_WATCHED_TAG_LENGTH = 64

/**
 * タグウォッチタブの並び替え種別（既存スナップショット検索 API の [SearchSort] へ対応）。
 */
enum class TagWatchSortOption(
    val label: String,
    val shortLabel: String,
    val searchSort: SearchSort,
) {
    NEWEST("投稿が新しい順", "新着", SearchSort.START_TIME_DESC),
    MOST_VIEWED("再生数が多い順", "再生数", SearchSort.VIEW_COUNT),
    MOST_COMMENTED("コメントが多い順", "コメント", SearchSort.COMMENT_COUNT),
    MOST_LIKED("いいねが多い順", "いいね", SearchSort.LIKE_COUNT);

    companion object {
        fun fromName(name: String?): TagWatchSortOption =
            entries.firstOrNull { it.name == name } ?: NEWEST
    }
}

/**
 * ウォッチタグの追加・トグル操作結果
 */
sealed interface WatchedTagMutationResult {
    data class Added(val tags: List<String>, val tag: String) : WatchedTagMutationResult
    data class Removed(val tags: List<String>, val tag: String) : WatchedTagMutationResult
    data class AlreadyExists(val tags: List<String>, val tag: String) : WatchedTagMutationResult
    data class LimitExceeded(val tags: List<String>, val maxCount: Int = MAX_WATCHED_TAGS) : WatchedTagMutationResult
    data class Invalid(val tags: List<String>, val reason: String) : WatchedTagMutationResult
}

/**
 * お気に入りタグ（タグウォッチ）の正規化・重複排除・追加・削除・並び替え・トグル純粋ロジック。
 */
object WatchedTagSettings {

    /** 比較用の正規化キー（前後空白除去＋小文字化）。 */
    fun normalizeKey(raw: String): String = raw.trim().lowercase(Locale.ROOT)

    /** 単一タグを検証・正規化する（空文字または [MAX_WATCHED_TAG_LENGTH] 文字超は null）。 */
    fun normalizeTag(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_WATCHED_TAG_LENGTH) return null
        return trimmed
    }

    /** 任意リストを正規化・重複排除し、[MAX_WATCHED_TAGS] 件上限へ収める。 */
    fun normalizeList(rawTags: List<String>): List<String> {
        val seenKeys = HashSet<String>(minOf(rawTags.size, MAX_WATCHED_TAGS))
        val result = ArrayList<String>(minOf(rawTags.size, MAX_WATCHED_TAGS))
        for (raw in rawTags) {
            val tag = normalizeTag(raw) ?: continue
            val key = normalizeKey(tag)
            if (seenKeys.add(key)) {
                result.add(tag)
                if (result.size >= MAX_WATCHED_TAGS) break
            }
        }
        return result
    }

    /** 指定タグが登録済みか（前後空白・大小無視）を返す。 */
    fun containsTag(tags: List<String>, rawTag: String): Boolean {
        val key = normalizeKey(rawTag)
        if (key.isEmpty()) return false
        return tags.any { normalizeKey(it) == key }
    }

    /** タグを追加する（空・64文字超・重複・50件上限を検証）。 */
    fun addTag(tags: List<String>, rawTag: String): WatchedTagMutationResult {
        val normalizedList = normalizeList(tags)
        val trimmed = rawTag.trim()
        if (trimmed.isEmpty()) {
            return WatchedTagMutationResult.Invalid(normalizedList, "タグ名を入力してください")
        }
        if (trimmed.length > MAX_WATCHED_TAG_LENGTH) {
            return WatchedTagMutationResult.Invalid(
                normalizedList,
                "タグ名は${MAX_WATCHED_TAG_LENGTH}文字以内で入力してください",
            )
        }
        val key = normalizeKey(trimmed)
        if (normalizedList.any { normalizeKey(it) == key }) {
            return WatchedTagMutationResult.AlreadyExists(normalizedList, trimmed)
        }
        if (normalizedList.size >= MAX_WATCHED_TAGS) {
            return WatchedTagMutationResult.LimitExceeded(normalizedList, MAX_WATCHED_TAGS)
        }
        return WatchedTagMutationResult.Added(normalizedList + trimmed, trimmed)
    }

    /** タグを削除する（前後空白・大小無視）。 */
    fun removeTag(tags: List<String>, rawTag: String): List<String> {
        val key = normalizeKey(rawTag)
        if (key.isEmpty()) return normalizeList(tags)
        return normalizeList(tags).filterNot { normalizeKey(it) == key }
    }

    /** 登録済みなら削除、未登録なら追加するトグル操作。 */
    fun toggleTag(tags: List<String>, rawTag: String): WatchedTagMutationResult {
        val normalizedList = normalizeList(tags)
        val key = normalizeKey(rawTag)
        if (key.isEmpty()) {
            return WatchedTagMutationResult.Invalid(normalizedList, "タグ名を入力してください")
        }
        return if (normalizedList.any { normalizeKey(it) == key }) {
            WatchedTagMutationResult.Removed(
                tags = normalizedList.filterNot { normalizeKey(it) == key },
                tag = rawTag.trim(),
            )
        } else {
            addTag(normalizedList, rawTag)
        }
    }

    /** 指定位置のタグを [toIndex] へ移動する。 */
    fun moveTag(tags: List<String>, fromIndex: Int, toIndex: Int): List<String> {
        val mutable = normalizeList(tags).toMutableList()
        if (fromIndex !in mutable.indices || toIndex !in mutable.indices || fromIndex == toIndex) {
            return mutable
        }
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return mutable
    }
}
