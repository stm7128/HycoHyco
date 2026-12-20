package com.github.stm7128.hycohyco.ui.settings.search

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
 * 到着後のアクセシビリティ通知状態。
 * [requestId] で同一要求の重複通知を防ぎ、同一項目の再検索時は再通知する。
 */
data class SettingsSearchAnnouncement(
    val requestId: Long,
    val target: SettingsSearchTarget,
    val message: String,
)

/**
 * 設定検索のUI状態。Coordinate・Activity・CoroutineScope は一切保持しない。
 */
data class SettingsSearchUiState(
    val isSheetVisible: Boolean = false,
    val query: String = "",
    val requestId: Long = 0L,
    val closingRequestId: Long? = null,
    val reopenAfterDismiss: Boolean = false,
    val pendingNavigation: SettingsPendingNavigation? = null,
    val activeScrollRequest: SettingsScrollRequest? = null,
    val highlightedTarget: SettingsHighlightState? = null,
    val results: List<SettingsSearchResult> = emptyList(),
    val announcement: SettingsSearchAnnouncement? = null,
)
