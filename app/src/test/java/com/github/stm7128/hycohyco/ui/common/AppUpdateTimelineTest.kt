package com.github.stm7128.hycohyco.ui.common

import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.AppReleasePage
import com.github.stm7128.hycohyco.domain.model.ParsedReleaseNotes
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 未適用バージョンのタイムライン抽出・重複排除・フォールバック・推奨更新集約の単体テスト
 */
class AppUpdateTimelineTest {

    private fun release(tag: String, important: Boolean = false): AppReleaseInfo = AppReleaseInfo(
        tagName = tag,
        displayVersion = tag,
        htmlUrl = "https://github.com/stm7128/HycoHyco/releases/tag/$tag",
        downloadUrl = "https://github.com/stm7128/HycoHyco/releases/download/$tag/app.apk",
        publishedAtIso = "2026-12-08T00:00:00Z",
        displayDate = "2026/12/08",
        notes = ParsedReleaseNotes(important = important),
    )

    private class FakeAppUpdateRepository(
        private val recentHandler: suspend (Int) -> Result<List<AppReleaseInfo>>,
    ) : AppUpdateRepository {
        var lastRequestedLimit: Int? = null
        override suspend fun fetchLatestRelease(): Result<AppReleaseInfo> =
            Result.failure(UnsupportedOperationException())

        override suspend fun fetchRecentReleases(limit: Int): Result<List<AppReleaseInfo>> {
            lastRequestedLimit = limit
            return recentHandler(limit)
        }

        override suspend fun fetchReleasesPage(page: Int, perPage: Int): Result<AppReleasePage> {
            lastRequestedLimit = perPage
            return recentHandler(perPage).map { AppReleasePage(it, page, hasNextPage = false) }
        }
    }

    @Test
    fun `現在版より新しい未適用リリースだけを最新降順かつ重複排除で抽出する`() {
        val active = release("v1.17.0")
        val recent = listOf(
            release("v1.15.0"),
            release("v1.16.0"),
            release("V1.16.0"),
            release("v1.14.0"),
            release("v1.13.0"),
            release("v1.17.0"),
        )
        val result = resolveUnappliedReleases(
            currentVersion = "1.14.0-debug",
            activeRelease = active,
            recentReleases = recent,
        )
        assertEquals(listOf("v1.17.0", "v1.16.0", "v1.15.0"), result.map { it.tagName })
    }

    @Test
    fun `一覧に最新リリースが含まれない場合でも先頭にactiveReleaseを保持する`() {
        val active = release("v1.17.0")
        val recent = listOf(release("v1.16.0"), release("v1.15.0"))
        val result = resolveUnappliedReleases("1.14.0", active, recent)
        assertEquals(listOf("v1.17.0", "v1.16.0", "v1.15.0"), result.map { it.tagName })
    }

    @Test
    fun `recentReleasesにactiveReleaseより新しい版が混在していても除外する`() {
        val active = release("v1.17.0")
        val recent = listOf(release("v1.18.0"), release("v1.17.1"), release("v1.16.0"), release("v1.15.0"))
        val result = resolveUnappliedReleases("1.14.0", active, recent)
        assertEquals(listOf("v1.17.0", "v1.16.0", "v1.15.0"), result.map { it.tagName })
    }

    @Test
    fun `一覧取得失敗または空リスト時はactiveReleaseの1件へフォールバックする`() = runTest {
        val active = release("v1.17.0")
        val failingRepo = FakeAppUpdateRepository { Result.failure(IllegalStateException("timeout")) }
        val result = fetchUnappliedReleases(failingRepo, "1.14.0", active)
        assertEquals(UNAPPLIED_RELEASES_FETCH_LIMIT, failingRepo.lastRequestedLimit)
        assertEquals(listOf(active), result)

        assertEquals(listOf(active), resolveUnappliedReleases("1.14.0", active, emptyList()))
    }

    @Test(expected = CancellationException::class)
    fun `一覧取得時のCancellationExceptionは握りつぶさず再送出する`() = runTest {
        val repo = FakeAppUpdateRepository { throw CancellationException("cancelled") }
        fetchUnappliedReleases(repo, "1.14.0", release("v1.17.0"))
    }

    @Test
    fun `途中バージョンにimportantが含まれる場合も推奨更新バッジが点灯する`() {
        val latest = release("v1.17.0", important = false)
        val middle = release("v1.16.0", important = true)
        assertTrue(hasImportantRelease(latest, listOf(latest, middle)))
        assertFalse(hasImportantRelease(latest, listOf(latest, release("v1.16.0"))))
        assertTrue(hasImportantRelease(release("v1.17.0", important = true), emptyList()))
    }

    @Test
    fun `Debugサンプル表示は複数バージョンを降順で返す`() {
        val samples = createDebugSampleReleases()
        assertTrue(samples.size >= 2)
        assertTrue(hasImportantRelease(samples.first(), samples))
    }
}
