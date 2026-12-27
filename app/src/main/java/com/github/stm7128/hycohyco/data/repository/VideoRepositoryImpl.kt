package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.NicoCommentApiClient
import com.github.stm7128.hycohyco.data.api.NicoCommonsApiClient
import com.github.stm7128.hycohyco.data.api.NicoDicApiClient
import com.github.stm7128.hycohyco.data.api.NicoRecommendApiClient
import com.github.stm7128.hycohyco.data.api.NicoSearchApiClient
import com.github.stm7128.hycohyco.data.api.NicoShortsApiClient
import com.github.stm7128.hycohyco.data.api.NicoStoryboardApiClient
import com.github.stm7128.hycohyco.data.api.NicoTagApiClient
import com.github.stm7128.hycohyco.data.api.NicoVideoApiClient
import com.github.stm7128.hycohyco.data.api.NicoWatchApiClient
import com.github.stm7128.hycohyco.data.api.toDomainComments
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.*
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * [VideoRepository] の実装クラス
 */
class VideoRepositoryImpl(
    private val apiClient: NicoWatchApiClient,
    private val commentApiClient: NicoCommentApiClient = NicoCommentApiClient(),
    private val searchApiClient: NicoSearchApiClient = NicoSearchApiClient(),
    private val authPreferencesDataSource: AuthPreferencesDataSource? = null,
    private val recommendApiClient: NicoRecommendApiClient = NicoRecommendApiClient(),
    private val shortsApiClient: NicoShortsApiClient = NicoShortsApiClient(),
    private val tagApiClient: NicoTagApiClient = NicoTagApiClient(),
    private val dicApiClient: NicoDicApiClient = NicoDicApiClient(),
    private val videoApiClient: NicoVideoApiClient = NicoVideoApiClient(),
    private val commonsApiClient: NicoCommonsApiClient = NicoCommonsApiClient(),
    private val watchDataCache: WatchDataCache = WatchDataCache(apiClient),
    private val sessionTracker: AccountSessionTracker? = null,
    private val storyboardApiClient: NicoStoryboardApiClient = NicoStoryboardApiClient(),
) : VideoRepository {
    private val tagMutationHelper by lazy {
        VideoTagMutationHelper(tagApiClient = tagApiClient, watchDataCache = watchDataCache)
    }

    private suspend fun verifySessionCookie(
        expectedSession: SessionRequestGuard?,
        requireLoggedIn: Boolean = false,
        loginMessage: String = "タグを編集するにはニコニコアカウントへのログインが必要です",
    ): String = resolveVerifiedSessionCookie(
        authPreferencesDataSource = authPreferencesDataSource,
        sessionTracker = sessionTracker,
        expectedSession = expectedSession,
        requireLoggedIn = requireLoggedIn,
        loginRequiredMessage = loginMessage,
    )

    override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?): Result<VideoDetail> = suspendRunCatching {
        val sessionCookie = verifySessionCookie(expectedSession)
        val (rootDto, _) = watchDataCache.getWatchData(videoId, userSessionCookie = sessionCookie)
        VideoDetailMapper.mapToVideoDetail(rootDto)
    }

    override suspend fun getStreamSession(
        videoId: String,
        preferredQualityId: String?,
        qualityPreference: QualityPreference,
        expectedSession: SessionRequestGuard?,
    ): Result<VideoStreamSession> = suspendRunCatching {
        val sessionCookie = verifySessionCookie(expectedSession)
        val (rootDto, nicosid) = watchDataCache.getWatchData(videoId, userSessionCookie = sessionCookie)
        val plan = resolveDomandStreamPlan(rootDto, preferredQualityId, qualityPreference)

        val verifiedCookie = verifySessionCookie(expectedSession)
        val (contentUrl, domandBidCookie) = apiClient.fetchDomandHlsAccessRight(
            videoId = videoId,
            watchTrackId = plan.watchTrackId,
            accessRightKey = plan.accessRightKey,
            outputs = plan.outputs,
            nicosid = nicosid,
            userSessionCookie = verifiedCookie,
        )

        VideoStreamSession(
            videoId = videoId,
            masterPlaylistUrl = contentUrl,
            domandBidCookie = domandBidCookie,
            selectedVideoQualityId = plan.selectedVideoId,
            selectedAudioQualityId = plan.selectedAudioId,
        )
    }

    override suspend fun getVideoComments(
        videoId: String,
        whenTimestampSec: Long?,
        expectedSession: SessionRequestGuard?,
    ): Result<List<CommentItem>> = suspendRunCatching {
        val sessionCookie = verifySessionCookie(expectedSession)
        val (rootDto, _) = watchDataCache.getWatchData(videoId, userSessionCookie = sessionCookie)
        val payload = rootDto.data
            ?: throw IllegalStateException("動画メタデータの取得に失敗しました")
        val nvComment = payload.comment?.nvComment
            ?: throw IllegalStateException("nvComment 情報が含まれていません")
        val params = nvComment.params
            ?: throw IllegalStateException("nvComment.params が含まれていません")

        val sendCookie = verifySessionCookie(expectedSession)
        val response = commentApiClient.fetchThreads(
            server = nvComment.server,
            threadKey = nvComment.threadKey,
            params = params,
            userSessionCookie = sendCookie,
            whenTimestampSec = whenTimestampSec
        )

        response.toDomainComments()
    }

    override suspend fun searchVideos(
        query: String,
        target: SearchTarget,
        sort: SearchSort,
        offset: Int,
        limit: Int,
        filter: SearchFilterCriteria
    ): Result<List<VideoSummary>> = suspendRunCatching {
        val response = searchApiClient.searchVideos(
            query = query,
            target = target,
            sort = sort,
            offset = offset,
            limit = limit,
            startTimeGte = filter.postedDate.startTimeGteIso(),
            lengthSecondsGte = filter.duration.minSeconds,
            lengthSecondsLte = filter.duration.maxSeconds,
            viewCounterGte = filter.minViewCount.minCount
        )
        response.data.map { it.toDomain() }
    }

    override suspend fun getGenreRanking(
        genre: RankingGenre,
        term: RankingTerm,
        limit: Int
    ): Result<List<VideoSummary>> = suspendRunCatching {
        val startTimeGte = term.daysAgo?.let { days ->
            ZonedDateTime.now(ZoneId.of("Asia/Tokyo"))
                .minusDays(days.toLong())
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        }
        val query = if (genre == RankingGenre.ALL && term.daysAgo != null) "" else genre.genreTag
        val target = if (genre == RankingGenre.ALL && term.daysAgo != null) SearchTarget.KEYWORD else SearchTarget.TAG_EXACT
        val response = searchApiClient.searchVideos(
            query = query, target = target, sort = SearchSort.VIEW_COUNT, offset = 0, limit = limit, startTimeGte = startTimeGte
        )
        response.data.map { it.toDomain() }
    }

    override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> =
        suspendRunCatching {
            val sessionCookie = verifySessionCookie(expectedSession)
            recommendApiClient.fetchRecommendVideos(
                videoId = videoId,
                userSessionCookie = sessionCookie
            ).getOrThrow()
        }

    override suspend fun getVideoSummaries(videoIds: List<String>): Result<List<VideoSummary>> = suspendRunCatching {
        val snapshotList = searchApiClient.fetchVideoSummariesByContentIds(videoIds)
        val foundIds = snapshotList.map { it.contentId }.toSet()
        val missingIds = videoIds.filter { it !in foundIds }
        if (missingIds.isEmpty()) {
            snapshotList
        } else {
            // スナップショット検索 API 未反映の最新動画を nvapi v1/videos で並列取得して補完
            coroutineScope {
                val fallbackList = missingIds.map { id ->
                    async { videoApiClient.fetchVideoEssential(id) }
                }.awaitAll().filterNotNull()
                snapshotList + fallbackList
            }
        }
    }

    override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> =
        suspendRunCatching {
            shortsApiClient.fetchRecommendedShorts(userSessionCookie = verifySessionCookie(expectedSession), limit = limit).getOrThrow()
        }

    override suspend fun getShortsPlaylist(seedVideoId: String, expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> =
        suspendRunCatching {
            shortsApiClient.fetchShortsPlaylist(seedVideoId = seedVideoId, userSessionCookie = verifySessionCookie(expectedSession)).getOrThrow()
        }

    override suspend fun searchShorts(
        query: String,
        sort: SearchSort,
        page: Int,
        pageSize: Int,
        isTagSearch: Boolean,
        expectedSession: SessionRequestGuard?,
    ): Result<List<VideoSummary>> = suspendRunCatching {
        shortsApiClient.searchShorts(
            query = query, sort = sort, page = page, pageSize = pageSize,
            userSessionCookie = verifySessionCookie(expectedSession), isTagSearch = isTagSearch
        ).getOrThrow()
    }

    override suspend fun addVideoTag(
        videoId: String,
        tag: String,
        tagEditKey: String?,
        expectedSession: SessionRequestGuard?,
    ): Result<List<VideoTag>> = mutateVideoTag(videoId, TagMutationOperation.Add(tag), tagEditKey, expectedSession)

    override suspend fun deleteVideoTag(
        videoId: String,
        tag: String,
        tagEditKey: String?,
        expectedSession: SessionRequestGuard?,
    ): Result<List<VideoTag>> = mutateVideoTag(videoId, TagMutationOperation.Delete(tag), tagEditKey, expectedSession)

    override suspend fun setVideoTagLock(
        videoId: String,
        tag: String,
        isLocked: Boolean,
        tagEditKey: String?,
        expectedSession: SessionRequestGuard?,
    ): Result<List<VideoTag>> = mutateVideoTag(videoId, TagMutationOperation.SetLock(tag, isLocked), tagEditKey, expectedSession)

    private suspend fun mutateVideoTag(
        videoId: String,
        operation: TagMutationOperation,
        tagEditKey: String?,
        expectedSession: SessionRequestGuard?,
    ) = suspendRunCatching {
        tagMutationHelper.mutateTag(videoId, operation, tagEditKey) { verifySessionCookie(expectedSession, requireLoggedIn = true) }
    }

    override suspend fun executeVideoTagOperations(
        videoId: String,
        operations: List<TagMutationOperation>,
        initialTags: List<VideoTag>,
        tagEditKey: String?,
        expectedSession: SessionRequestGuard?,
        onProgress: (TagBatchMutationResult) -> Unit
    ): Result<TagBatchMutationResult> = suspendRunCatching {
        tagMutationHelper.executeBatch(
            videoId, operations, initialTags, tagEditKey,
            { verifySessionCookie(expectedSession, requireLoggedIn = true) }, onProgress
        )
    }

    override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>): List<VideoTag> =
        dicApiClient.resolveTags(tags)

    override suspend fun getHomeRecommendFeed(limit: Int, expectedSession: SessionRequestGuard?): Result<HomeRecommendFeed> =
        suspendRunCatching {
            recommendApiClient.fetchHomeRecommendFeed(userSessionCookie = verifySessionCookie(expectedSession), limit = limit).getOrThrow()
        }

    override suspend fun getContentTreeRelatives(videoId: String, limit: Int): Result<ContentTreeRelatives> =
        commonsApiClient.fetchRelatives(videoId = videoId, limit = limit)

    override suspend fun getContentTreePage(
        videoId: String,
        isParents: Boolean,
        offset: Int,
        limit: Int
    ): Result<ContentTreePage> = commonsApiClient.fetchRelativesPage(
        videoId = videoId,
        isParents = isParents,
        offset = offset,
        limit = limit
    )

    override suspend fun getVideoStoryboard(
        videoId: String,
        expectedSession: SessionRequestGuard?,
    ): Result<VideoStoryboard?> = suspendRunCatching {
        fetchVideoStoryboardWithCache(videoId, watchDataCache, storyboardApiClient) {
            verifySessionCookie(expectedSession)
        }
    }

    override suspend fun fetchStoryboardSheetBytes(
        sheetUrl: String,
        domandBidCookie: String,
    ): Result<ByteArray> = suspendRunCatching {
        storyboardApiClient.fetchStoryboardSheetBytes(sheetUrl, domandBidCookie)
    }
}
