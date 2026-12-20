package com.github.stm7128.hycohyco.ui.home

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeRecommendFeed
import com.github.stm7128.hycohyco.domain.model.HomeRecommendVideo
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.RankingGenre
import com.github.stm7128.hycohyco.domain.model.RankingTerm
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationEvent
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.junit.Assert.fail

internal fun testHomeSummary(id: String): VideoSummary = VideoSummary(
    contentId = id,
    title = id,
    viewCounter = 10,
    commentCounter = 0,
    likeCounter = 0,
    mylistCounter = 0,
    lengthSeconds = 60,
    thumbnailUrl = "",
    startTime = "",
)

internal fun testHomeUser(id: Long, cookie: String): UserSession = UserSession(
    userId = id,
    nickname = "User$id",
    userSessionCookie = "user_session=$cookie",
)

internal class FakeHomeThemeRepository : ThemeRepository {
    private val settingsFlow = MutableSharedFlow<ThemeSettings>(replay = 1)
    var failNextObservation = false
    var observationCount = 0

    override val themeSettings: Flow<ThemeSettings> = flow {
        observationCount++
        if (failNextObservation) {
            failNextObservation = false
            throw IllegalStateException("設定読込失敗")
        }
        settingsFlow.collect { emit(it) }
    }

    override val themeSettingsStrict: Flow<ThemeSettings> = settingsFlow

    override val homeTabLayout: Flow<HomeTabLayout> = themeSettings.map { it.homeTabLayout }

    suspend fun emitLayout(layout: HomeTabLayout) {
        settingsFlow.emit(
            ThemeSettings(
                defaultHomeMode = layout.defaultHomeMode,
                homeTabOrder = layout.orderedModes,
                hiddenHomeTabs = layout.hiddenModes,
            )
        )
    }

    override suspend fun setThemeMode(mode: AppThemeMode) = Unit
    override suspend fun setDarkThemeConfig(config: DarkThemeConfig) = Unit
    override suspend fun setDynamicColor(enabled: Boolean) = Unit
    override suspend fun setAmoledBlack(enabled: Boolean) = Unit
    override suspend fun setBlurEnabled(enabled: Boolean) = Unit
    override suspend fun completeFirstLaunch(themeMode: AppThemeMode): Result<Unit> = Result.success(Unit)
    override suspend fun setDefaultHomeMode(mode: HomeMode) = Unit
    override suspend fun loadHomeTabLayout(): Result<HomeTabLayout> = Result.success(HomeTabLayout())
    override suspend fun saveHomeTabLayout(layout: HomeTabLayout, expectedBaseLayout: HomeTabLayout?): Result<HomeTabLayout> =
        Result.success(layout)
}

internal class FakeHomeAuthRepository(initial: UserSession = UserSession()) : AuthRepository {
    val session = MutableStateFlow(initial)
    override val userSession: Flow<UserSession> = session
    override suspend fun importSessionCookie(cookieValue: String) = Result.success(session.value)
    override suspend fun refreshProfile() = Result.success(session.value)
    override suspend fun logout() {
        session.value = UserSession()
    }
}

internal class FakeHomeVideoRepository : VideoRepository by unusedHomeProxy() {
    var rankingCalls = 0
    var recommendCalls = 0
    var shortsCalls = 0
    var pendingRecommend: CompletableDeferred<Result<HomeRecommendFeed>>? = null
    var pendingRanking: CompletableDeferred<Result<List<VideoSummary>>>? = null
    var pendingShorts: CompletableDeferred<Result<List<VideoSummary>>>? = null

    override suspend fun getGenreRanking(genre: RankingGenre, term: RankingTerm, limit: Int): Result<List<VideoSummary>> {
        rankingCalls++
        return pendingRanking?.await() ?: Result.success(listOf(testHomeSummary("smRank_${genre.name}")))
    }

    override suspend fun getHomeRecommendFeed(limit: Int, expectedSession: SessionRequestGuard?): Result<HomeRecommendFeed> {
        recommendCalls++
        return pendingRecommend?.await()
            ?: Result.success(HomeRecommendFeed(videos = listOf(HomeRecommendVideo(testHomeSummary("smRec")))))
    }

    override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> {
        shortsCalls++
        return pendingShorts?.await() ?: Result.success(listOf(testHomeSummary("ssShort")))
    }

    override suspend fun getVideoSummaries(videoIds: List<String>): Result<List<VideoSummary>> {
        return Result.success(emptyList())
    }
}

internal class FakeHomeCloudLibraryRepository : CloudLibraryRepository by unusedHomeProxy() {
    override val cloudMutations: Flow<CloudLibraryMutationEvent> = emptyFlow()
    var followCalls = 0
    var pendingFollow: CompletableDeferred<Result<List<VideoSummary>>>? = null

    override suspend fun getFollowFeed(expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> {
        followCalls++
        return pendingFollow?.await() ?: Result.success(listOf(testHomeSummary("smFollow")))
    }
}

private inline fun <reified T> unusedHomeProxy(): T {
    val type = T::class.java
    return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
        fail("想定外のメソッド呼び出し: ${method.name}")
    })!!
}
