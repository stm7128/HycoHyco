package com.github.stm7128.hycohyco.domain.repository

import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo

/**
 * アプリ最新リリースの取得契約
 */
interface AppUpdateRepository {
    /** GitHub Releases から最新の安定版リリース情報を取得する */
    suspend fun fetchLatestRelease(): Result<AppReleaseInfo>

    /** GitHub Releases から直近の安定版リリース一覧を取得する */
    suspend fun fetchRecentReleases(limit: Int = 10): Result<List<AppReleaseInfo>>
}
