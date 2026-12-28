package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.SemanticVersion
import java.util.Locale

internal const val CHANGELOG_PAGE_SIZE = 20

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
    ) : SettingsChangelogUiState
    data class Error(
        val message: String,
        val isRateLimited: Boolean = false,
    ) : SettingsChangelogUiState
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
    val isRateLimited = message.contains("レート制限") || message.contains("429") || message.contains("403")
    return message to isRateLimited
}

/** [currentVersion] と [release] のバージョンが一致するかを判定する純粋関数。 */
internal fun isCurrentReleaseVersion(currentVersion: String, release: AppReleaseInfo): Boolean {
    val current = SemanticVersion.parse(currentVersion) ?: return false
    val target = SemanticVersion.parse(release.tagName) ?: return false
    return current == target
}
