package com.github.stm7128.hycohyco.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsAnalyticsBuilder
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDailyHourSummary
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDashboardData
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDateRange
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodKind
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodSelection
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsRankingSort
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoMeta
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import com.github.stm7128.hycohyco.util.safeLogW
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class StatsLoadedSnapshot(
    val period: PlaybackStatsPeriodSelection,
    val totals: List<PlaybackStatsTotal>,
    val dailyHourSummaries: List<PlaybackStatsDailyHourSummary>,
    val previousTotalDurationMs: Long,
    val firstWatchedDates: Map<String, LocalDate>,
    val resolvedMetas: Map<String, PlaybackStatsVideoMeta>,
)

/**
 * 視聴統計ダッシュボードと設定入口カードの状態を管理する ViewModel。
 * DB・履歴を即時表示しつつ、欠損メタデータのみ上位 300 本までオンデマンド補完する。
 */
class PlaybackStatsViewModel(
    private val store: PlaybackStatsStore,
    private val libraryRepository: LibraryRepository,
    private val videoRepository: VideoRepository,
    private val todayProvider: () -> LocalDate = { LocalDate.now() },
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    requestScope: CoroutineScope? = null,
) : ViewModel() {

    private val scope = requestScope ?: viewModelScope
    private val _uiState = MutableStateFlow(PlaybackStatsUiState())
    val uiState: StateFlow<PlaybackStatsUiState> = _uiState.asStateFlow()

    private val sessionMetaCache = LinkedHashMap<String, PlaybackStatsVideoMeta>()
    private val attemptedMetaIds = LinkedHashSet<String>()

    private var entryJob: Job? = null
    private var loadJob: Job? = null
    private var enrichJob: Job? = null
    private var sortJob: Job? = null
    private var loadGeneration = 0L
    private var enrichGeneration = 0L
    private var lastDateRange: PlaybackStatsDateRange? = null
    private var lastSnapshot: StatsLoadedSnapshot? = null

    /** 設定画面先頭の入口カード用サマリー（今月合計・直近 14 日）を読み込む。 */
    fun loadEntrySummary() {
        entryJob?.cancel()
        _uiState.update { it.copy(isEntryLoading = true) }
        entryJob = scope.launch {
            try {
                val today = todayProvider()
                val ym = YearMonth.from(today)
                val recentStart = today.minusDays((PlaybackStatsAnalyticsBuilder.ENTRY_RECENT_DAYS - 1).toLong())
                val dateRange = store.getDateRange()
                lastDateRange = dateRange
                val monthTotals = store.getTotalsByPeriod(ym.atDay(1), ym.atEndOfMonth())
                val recentSummaries = store.getDailyHourSummariesByPeriod(recentStart, today)
                val summary = withContext(computeDispatcher) {
                    PlaybackStatsAnalyticsBuilder.buildEntrySummary(today, monthTotals, recentSummaries, dateRange != null)
                }
                _uiState.update {
                    it.copy(entrySummary = summary, hasAnyRecord = dateRange != null, isEntryLoading = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                safeLogW(TAG, "入口サマリーの読み込みに失敗しました", e)
                _uiState.update { it.copy(isEntryLoading = false) }
            }
        }
    }

    /** 現在の選択状態でダッシュボードを読み込む。 */
    fun openDashboard() {
        val current = _uiState.value
        reloadDashboard(current.selectedKind, current.periodOffset)
    }

    /** 集計期間種別を切り替え、最新期間（offset=0）から再読み込みする。 */
    fun selectPeriodKind(kind: PlaybackStatsPeriodKind) {
        if (_uiState.value.selectedKind == kind && lastSnapshot != null) return
        reloadDashboard(kind, 0)
    }

    /** 期間を前後へ移動する。未来期間や全期間・記録範囲外への移動は抑止する。 */
    fun movePeriod(delta: Int) {
        val current = _uiState.value
        if (current.selectedKind == PlaybackStatsPeriodKind.ALL || delta == 0) return
        val currentPeriod = lastSnapshot?.period
        if (delta < 0 && currentPeriod != null && !currentPeriod.canMovePrevious) return
        val nextOffset = (current.periodOffset + delta).coerceAtMost(0)
        if (nextOffset == current.periodOffset) return
        reloadDashboard(current.selectedKind, nextOffset)
    }

    /** 最新の期間（offset=0）へ戻る。 */
    fun jumpToLatestPeriod() {
        val current = _uiState.value
        if (current.selectedKind == PlaybackStatsPeriodKind.ALL || current.periodOffset == 0) return
        reloadDashboard(current.selectedKind, 0)
    }

    /** 動画ランキングの並び順を切り替える（DB 再読込なしで再集計）。 */
    fun selectRankingSort(sort: PlaybackStatsRankingSort) {
        if (_uiState.value.rankingSort == sort) return
        _uiState.update { it.copy(rankingSort = sort) }
        val snapshot = lastSnapshot ?: return
        val generation = loadGeneration
        sortJob?.cancel()
        sortJob = scope.launch {
            val dashboard = computeDashboard(snapshot, sort)
            if (generation != loadGeneration) return@launch
            _uiState.update { it.copy(dashboardData = dashboard) }
        }
    }

    /** 失敗した動画メタデータの API 補完を再試行する。 */
    fun retryMetadataEnrichment() {
        val snapshot = lastSnapshot ?: return
        startMetadataEnrichment(snapshot, loadGeneration, forceRetry = true)
    }

    private fun reloadDashboard(kind: PlaybackStatsPeriodKind, requestedOffset: Int) {
        loadJob?.cancel()
        enrichJob?.cancel()
        sortJob?.cancel()
        val generation = ++loadGeneration
        val safeOffset = if (kind == PlaybackStatsPeriodKind.ALL) 0 else requestedOffset.coerceAtMost(0)
        _uiState.update {
            it.copy(
                selectedKind = kind,
                periodOffset = safeOffset,
                isLoading = true,
                isEnrichingMetadata = false,
                metadataEnrichmentFailed = false,
                errorMessage = null,
            )
        }
        loadJob = scope.launch {
            try {
                val today = todayProvider()
                val dateRange = store.getDateRange()
                lastDateRange = dateRange
                val period = PlaybackStatsAnalyticsBuilder.resolvePeriod(kind, safeOffset, today, dateRange)
                val totals = store.getTotalsByPeriod(period.startDate, period.endDate)
                val summaries = store.getDailyHourSummariesByPeriod(period.startDate, period.endDate)
                val previousDurationMs = PlaybackStatsAnalyticsBuilder.resolvePreviousPeriod(period)
                    ?.let { (s, e) -> store.getTotalsByPeriod(s, e).sumOf { it.watchDurationMs.coerceAtLeast(0L) } }
                    ?: 0L
                val videoIds = totals.map { it.videoId }
                val storedMetas = if (videoIds.isEmpty()) emptyMap() else store.getVideoMetas(videoIds)
                val firstWatchedDates = if (videoIds.isEmpty()) emptyMap() else store.getFirstWatchedDates(videoIds)
                val historyById = suspendRunCatching {
                    libraryRepository.getWatchHistory().first().associateBy { it.videoId }
                }.getOrDefault(emptyMap())
                val resolvedMetas = mergePlaybackStatsMetas(videoIds, storedMetas, historyById, sessionMetaCache)
                val snapshot = StatsLoadedSnapshot(
                    period = period,
                    totals = totals,
                    dailyHourSummaries = summaries,
                    previousTotalDurationMs = previousDurationMs,
                    firstWatchedDates = firstWatchedDates,
                    resolvedMetas = resolvedMetas,
                )
                val dashboard = computeDashboard(snapshot, _uiState.value.rankingSort)
                if (generation != loadGeneration) return@launch
                lastSnapshot = snapshot
                _uiState.update {
                    it.copy(
                        periodOffset = period.offset,
                        isLoading = false,
                        hasAnyRecord = dateRange != null,
                        dashboardData = dashboard,
                    )
                }
                startMetadataEnrichment(snapshot, generation, forceRetry = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation != loadGeneration) return@launch
                safeLogW(TAG, "視聴統計の読み込みに失敗しました", e)
                _uiState.update { it.copy(isLoading = false, errorMessage = "視聴統計の読み込みに失敗しました") }
            }
        }
    }

    private fun startMetadataEnrichment(
        snapshot: StatsLoadedSnapshot,
        expectedLoadGeneration: Long,
        forceRetry: Boolean,
    ) {
        val missingIds = snapshot.totals
            .filter { it.watchDurationMs > 0L || it.playCount > 0 }
            .sortedByDescending { it.watchDurationMs }
            .map { it.videoId }
            .filter { id ->
                val meta = snapshot.resolvedMetas[id]
                val needsFetch = meta == null || meta.genre.isBlank() || meta.tags.isEmpty()
                needsFetch && (forceRetry || id !in attemptedMetaIds)
            }
            .take(PlaybackStatsAnalyticsBuilder.MAX_METADATA_ENRICH_COUNT)

        if (missingIds.isEmpty()) {
            _uiState.update { it.copy(isEnrichingMetadata = false, metadataEnrichmentFailed = false) }
            return
        }

        enrichJob?.cancel()
        val currentEnrichGen = ++enrichGeneration
        _uiState.update { it.copy(isEnrichingMetadata = true, metadataEnrichmentFailed = false) }
        val newlyAttempted = missingIds.filter { it !in attemptedMetaIds }.toSet()
        enrichJob = scope.launch {
            try {
                if (!forceRetry) attemptedMetaIds.addAll(newlyAttempted)
                val result = videoRepository.getVideoSummaries(missingIds)
                val fetched = result.getOrElse { error ->
                    if (error is CancellationException) throw error
                    if (!forceRetry) attemptedMetaIds.removeAll(newlyAttempted)
                    safeLogW(TAG, "動画メタデータのAPI補完に失敗しました", error)
                    if (expectedLoadGeneration == loadGeneration && currentEnrichGen == enrichGeneration) {
                        _uiState.update { it.copy(metadataEnrichmentFailed = true) }
                    }
                    return@launch
                }
                attemptedMetaIds.addAll(missingIds)
                val fetchedMetas = fetched.map { it.toPlaybackStatsMeta() }
                if (fetchedMetas.isNotEmpty()) {
                    store.upsertVideoMetas(fetchedMetas)
                    fetchedMetas.forEach { meta ->
                        sessionMetaCache[meta.videoId] = mergePlaybackStatsVideoMeta(meta, sessionMetaCache[meta.videoId])
                    }
                }
                if (expectedLoadGeneration != loadGeneration || currentEnrichGen != enrichGeneration) return@launch
                val updatedMetas = snapshot.resolvedMetas.toMutableMap()
                fetchedMetas.forEach { meta ->
                    updatedMetas[meta.videoId] = mergePlaybackStatsVideoMeta(meta, updatedMetas[meta.videoId])
                }
                val updatedSnapshot = snapshot.copy(resolvedMetas = updatedMetas)
                val dashboard = computeDashboard(updatedSnapshot, _uiState.value.rankingSort)
                if (expectedLoadGeneration != loadGeneration || currentEnrichGen != enrichGeneration) return@launch
                lastSnapshot = updatedSnapshot
                _uiState.update { it.copy(dashboardData = dashboard, metadataEnrichmentFailed = false) }
            } catch (e: CancellationException) {
                if (!forceRetry) attemptedMetaIds.removeAll(newlyAttempted)
                throw e
            } finally {
                if (expectedLoadGeneration == loadGeneration && currentEnrichGen == enrichGeneration) {
                    _uiState.update { it.copy(isEnrichingMetadata = false) }
                }
            }
        }
    }

    private suspend fun computeDashboard(
        snapshot: StatsLoadedSnapshot,
        sort: PlaybackStatsRankingSort,
    ): PlaybackStatsDashboardData = withContext(computeDispatcher) {
        PlaybackStatsAnalyticsBuilder.buildDashboardData(
            period = snapshot.period,
            totals = snapshot.totals,
            dailyHourSummaries = snapshot.dailyHourSummaries,
            previousTotalDurationMs = snapshot.previousTotalDurationMs,
            videoMetas = snapshot.resolvedMetas,
            firstWatchedDates = snapshot.firstWatchedDates,
            rankingSort = sort,
        )
    }

    companion object {
        private const val TAG = "PlaybackStatsViewModel"
    }
}
