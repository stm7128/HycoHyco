package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.data.api.GitHubRateLimitException
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.SemanticVersion
import java.util.Locale

internal const val CHANGELOG_PAGE_SIZE = 20
internal const val MAX_CONSECUTIVE_EMPTY_CHANGELOG_PAGES = 3

/**
 * アプリ内更新履歴ボトムシートの表示状態。
 */
internal sealed interface SettingsChangelogUiState {
    data object Loading : SettingsChangelogUiState
    data class Success(
        val releases: List<AppReleaseInfo>,
        val nextPage: Int = 2,
        val hasNextPage: Boolean = false,
        val isLoadingMore: Boolean = false,
        val loadMoreError: String? = null,
        val isLoadMoreRateLimited: Boolean = false,
        val consecutiveEmptyPages: Int = 0,
        val autoLoadPausedForEmptyPages: Boolean = false,
    ) : SettingsChangelogUiState
    data class Error(
        val message: String,
        val isRateLimited: Boolean = false,
    ) : SettingsChangelogUiState
}

/** 先頭ページの取得結果から成功状態の初期値を生成する純粋関数。 */
internal fun createInitialChangelogSuccessState(
    incoming: List<AppReleaseInfo>,
    pageNumber: Int,
    hasNextPage: Boolean,
): SettingsChangelogUiState.Success {
    val merged = mergeChangelogReleases(emptyList(), incoming)
    val emptyStreak = if (merged.isEmpty() && hasNextPage) 1 else 0
    return SettingsChangelogUiState.Success(
        releases = merged,
        nextPage = pageNumber + 1,
        hasNextPage = hasNextPage,
        consecutiveEmptyPages = emptyStreak,
        autoLoadPausedForEmptyPages = hasNextPage && emptyStreak >= MAX_CONSECUTIVE_EMPTY_CHANGELOG_PAGES,
    )
}

/** 次ページの取得結果を反映し、連続空ページ上限に達したら自動追従を停止する純粋関数。 */
internal fun SettingsChangelogUiState.Success.applyNextChangelogPage(
    incoming: List<AppReleaseInfo>,
    pageNumber: Int,
    hasNextPage: Boolean,
): SettingsChangelogUiState.Success {
    val merged = mergeChangelogReleases(releases, incoming)
    val addedNew = merged.size > releases.size
    val nextEmptyStreak = if (addedNew) 0 else consecutiveEmptyPages + 1
    return copy(
        releases = merged,
        nextPage = pageNumber + 1,
        hasNextPage = hasNextPage,
        isLoadingMore = false,
        loadMoreError = null,
        isLoadMoreRateLimited = false,
        consecutiveEmptyPages = nextEmptyStreak,
        autoLoadPausedForEmptyPages = hasNextPage && nextEmptyStreak >= MAX_CONSECUTIVE_EMPTY_CHANGELOG_PAGES,
    )
}

/** 既存一覧と新規ページを `tagName` 重複排除しながら連結する純粋関数。 */
internal fun mergeChangelogReleases(
    existing: List<AppReleaseInfo>,
    incoming: List<AppReleaseInfo>,
): List<AppReleaseInfo> {
    if (incoming.isEmpty()) return existing
    val seen = existing.mapTo(mutableSetOf()) { it.tagName.trim().lowercase(Locale.ROOT) }
    val appended = incoming.filter { release ->
        seen.add(release.tagName.trim().lowercase(Locale.ROOT))
    }
    return if (appended.isEmpty()) existing else existing + appended
}

/** 取得失敗例外から表示メッセージとレート制限フラグを解決する純粋関数。 */
internal fun resolveChangelogError(error: Throwable): Pair<String, Boolean> {
    val message = error.message?.takeIf { it.isNotBlank() } ?: "更新履歴の取得に失敗しました"
    val isRateLimited = error is GitHubRateLimitException ||
        message.contains("レート制限") || message.contains("429") || message.contains("403")
    return message to isRateLimited
}

/** [currentVersion] と [release] のバージョンが一致するかを判定する純粋関数。 */
internal fun isCurrentReleaseVersion(currentVersion: String, release: AppReleaseInfo): Boolean {
    val current = SemanticVersion.parse(currentVersion) ?: return false
    val target = SemanticVersion.parse(release.tagName) ?: return false
    return current == target
}
