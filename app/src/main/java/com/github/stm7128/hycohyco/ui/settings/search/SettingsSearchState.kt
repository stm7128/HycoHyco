package com.github.stm7128.hycohyco.ui.settings.search

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * シート閉鎖アニメーション完了後に実行予定の移動要求。
 */
data class SettingsPendingNavigation(
    val requestId: Long,
    val target: SettingsSearchTarget,
)

/**
 * 実行中の自動スクロール要求。
 */
data class SettingsScrollRequest(
    val requestId: Long,
    val target: SettingsSearchTarget,
)

/**
 * 到着後の一時ハイライト状態。
 */
data class SettingsHighlightState(
    val requestId: Long,
    val target: SettingsSearchTarget,
)

/**
 * 設定検索のUI状態。Coordinate・Activity・CoroutineScope は一切保持しない。
 */
data class SettingsSearchUiState(
    val isSheetVisible: Boolean = false,
    val query: String = "",
    val requestId: Long = 0L,
    val closingRequestId: Long? = null,
    val pendingNavigation: SettingsPendingNavigation? = null,
    val activeScrollRequest: SettingsScrollRequest? = null,
    val highlightedTarget: SettingsHighlightState? = null,
    val results: List<SettingsSearchResult> = emptyList(),
    val announcement: String? = null,
)

/**
 * 設定画面の合成期間に限定して利用する純 Kotlin 検索状態ホルダー。
 */
class SettingsSearchStateHolder(
    private val matcher: SettingsSearchMatcher = SettingsSearchMatcher(),
    initialContext: SettingsAvailabilityContext,
) {
    private val _uiState = MutableStateFlow(SettingsSearchUiState())
    val uiState: StateFlow<SettingsSearchUiState> = _uiState.asStateFlow()

    private var currentContext: SettingsAvailabilityContext = initialContext
    private var lastAccountKey: Pair<Long, Long>? = null
    private var lastQuery: String = ""
    private var lastResultContext: SettingsAvailabilityContext? = null

    /**
     * テーマ・OS・ログイン・同期・更新設定などの表示条件を更新する。
     * 条件が変化しクエリが非空の場合のみ結果を再計算する。
     */
    fun updateAvailabilityContext(context: SettingsAvailabilityContext) {
        if (currentContext == context) return
        currentContext = context
        val state = _uiState.value
        if (state.isSheetVisible && state.query.isNotBlank()) {
            val recomputed = computeResultsIfNeeded(state.query, context)
            _uiState.update { it.copy(results = recomputed) }
        }
    }

    /**
     * アカウント ID またはセッション世代の変化時に検索・予約移動・強調をすべて破棄する。
     * 同一アカウントの再認証（generation のみ更新）も含めて安全に初期化する。
     */
    fun onAccountSessionChanged(accountId: Long, sessionGeneration: Long) {
        val nextKey = accountId to sessionGeneration
        val previous = lastAccountKey
        lastAccountKey = nextKey
        if (previous == null || previous == nextKey) return

        lastQuery = ""
        lastResultContext = null
        _uiState.update { state ->
            SettingsSearchUiState(requestId = state.requestId + 1L)
        }
    }

    /**
     * 検索シートを開き、進行中の旧移動要求や強調を中止する。
     */
    fun openSheet() {
        lastQuery = ""
        lastResultContext = null
        _uiState.update { state ->
            SettingsSearchUiState(
                isSheetVisible = true,
                query = "",
                requestId = state.requestId + 1L,
            )
        }
    }

    /**
     * 検索語を更新し、同期的に結果を再計算する。閉鎖中は入力を無視する。
     */
    fun updateQuery(raw: String) {
        val state = _uiState.value
        if (!state.isSheetVisible || state.query == raw) return
        val nextResults = computeResultsIfNeeded(raw, currentContext)
        _uiState.update { current ->
            if (!current.isSheetVisible) current
            else current.copy(query = raw, results = nextResults)
        }
    }

    /**
     * シートを開いたまま検索語を消去し、カテゴリ一覧状態に戻す。
     */
    fun clearQuery() {
        val state = _uiState.value
        if (!state.isSheetVisible) return
        lastQuery = ""
        lastResultContext = currentContext
        _uiState.update { current ->
            if (!current.isSheetVisible) current
            else current.copy(query = "", results = emptyList())
        }
    }

    /**
     * 検索結果またはカテゴリ行の選択を受理し、シートを閉じて移動を予約する。
     * 閉鎖中または既に選択済みの場合は二重受理しない。
     */
    fun selectTarget(target: SettingsSearchTarget) {
        val state = _uiState.value
        if (!state.isSheetVisible || state.pendingNavigation != null) return

        val executable = resolveExecutableTarget(target, currentContext)
        val closingId = state.requestId
        _uiState.update { current ->
            if (!current.isSheetVisible || current.requestId != closingId) current
            else current.copy(
                isSheetVisible = false,
                closingRequestId = closingId,
                pendingNavigation = executable?.let { SettingsPendingNavigation(closingId, it) },
            )
        }
    }

    /**
     * 閉じるボタン・外側タップ・スワイプ・戻る操作による閉鎖要求（移動予約なし）。
     */
    fun dismissSheet() {
        val state = _uiState.value
        if (!state.isSheetVisible) return
        val closingId = state.requestId
        _uiState.update { current ->
            if (!current.isSheetVisible || current.requestId != closingId) current
            else current.copy(
                isSheetVisible = false,
                closingRequestId = closingId,
                pendingNavigation = null,
            )
        }
    }

    /**
     * シート閉鎖アニメーション完了通知を現在の閉鎖要求に対して一度だけ消費する。
     * 古い閉鎖通知（新規にシートを開き直した後など）は無視する。
     */
    fun onSheetDismissFinished(expectedRequestId: Long? = null) {
        val state = _uiState.value
        val closingId = state.closingRequestId ?: return
        if (state.isSheetVisible) return
        if (expectedRequestId != null && expectedRequestId != closingId) return

        lastQuery = ""
        lastResultContext = null

        val pending = state.pendingNavigation?.takeIf { it.requestId == closingId }
        val executable = pending?.let { resolveExecutableTarget(it.target, currentContext) }
        _uiState.update { current ->
            if (current.closingRequestId != closingId || current.isSheetVisible) current
            else current.copy(
                query = "",
                results = emptyList(),
                closingRequestId = null,
                pendingNavigation = null,
                activeScrollRequest = executable?.let { SettingsScrollRequest(closingId, it) },
            )
        }
    }

    /**
     * 移動先へのスクロール到着を確定し、強調表示と読み上げ案内を設定する。
     */
    fun onScrollArrived(requestId: Long, target: SettingsSearchTarget) {
        val label = when (target) {
            is SettingsSearchTarget.Category -> target.id.title
            is SettingsSearchTarget.Item -> SettingsCatalog.titleOf(target.id)
        }
        _uiState.update { current ->
            if (current.activeScrollRequest?.requestId != requestId) current
            else current.copy(
                activeScrollRequest = null,
                highlightedTarget = SettingsHighlightState(requestId, target),
                announcement = "「$label」へ移動しました",
            )
        }
    }

    /**
     * 対象消失・手動スクロール・中断などによりスクロール要求を終了する。
     */
    fun onScrollCancelled(requestId: Long) {
        _uiState.update { current ->
            if (current.activeScrollRequest?.requestId != requestId) current
            else current.copy(activeScrollRequest = null)
        }
    }

    /**
     * 一時ハイライト表示の終了を通知する。
     */
    fun onHighlightFinished(requestId: Long) {
        _uiState.update { current ->
            if (current.highlightedTarget?.requestId != requestId) current
            else current.copy(highlightedTarget = null)
        }
    }

    /**
     * アクセシビリティ読み上げ案内の消費を通知する。
     */
    fun onAnnouncementConsumed(requestId: Long) {
        _uiState.update { current ->
            if (current.announcement == null) current
            else if (current.highlightedTarget?.requestId == requestId || current.highlightedTarget == null) {
                current.copy(announcement = null)
            } else {
                current
            }
        }
    }

    /**
     * 外部オーバーレイ表示、画面離脱、手動スクロール時に予約移動・スクロール・強調を中止する。
     */
    fun cancelNavigation() {
        _uiState.update { current ->
            if (current.pendingNavigation == null &&
                current.activeScrollRequest == null &&
                current.highlightedTarget == null &&
                current.announcement == null
            ) {
                current
            } else {
                current.copy(
                    pendingNavigation = null,
                    activeScrollRequest = null,
                    highlightedTarget = null,
                    announcement = null,
                )
            }
        }
    }

    private fun computeResultsIfNeeded(
        query: String,
        context: SettingsAvailabilityContext,
    ): List<SettingsSearchResult> {
        if (query.isBlank()) {
            lastQuery = query
            lastResultContext = context
            return emptyList()
        }
        if (query == lastQuery && context == lastResultContext) {
            return _uiState.value.results
        }
        lastQuery = query
        lastResultContext = context
        return matcher.search(query, context)
    }
}
