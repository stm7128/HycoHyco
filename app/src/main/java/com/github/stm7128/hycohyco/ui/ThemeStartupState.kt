package com.github.stm7128.hycohyco.ui

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings

/** 起動時の設定読込失敗時に表示する固定メッセージ */
const val THEME_SETTINGS_LOAD_ERROR_MESSAGE = "設定を読み込めませんでした"

/** 初回セットアップ保存失敗時に表示する固定メッセージ */
const val FIRST_LAUNCH_SAVE_ERROR_MESSAGE = "設定を保存できませんでした。もう一度お試しください。"

/** 初回セットアップ完了値の再確認に失敗した時の固定メッセージ */
const val FIRST_LAUNCH_CONFIRM_ERROR_MESSAGE = "完了状態を確認できませんでした。もう一度お試しください。"

/** 正常取得後のテーマ設定監視が自動復旧できなかった時の固定メッセージ */
const val THEME_SETTINGS_OBSERVATION_ERROR_MESSAGE = "設定の変更監視が中断されました。再試行してください。"

/** 正常取得後のテーマ設定監視における自動再購読の上限回数 */
const val MAX_THEME_AUTO_RETRY_ATTEMPTS = 3

/** 自動再購読の待機時間（ms）。無限・高頻度再購読を防ぐため有限の段階待機にする。 */
val THEME_AUTO_RETRY_DELAYS_MS: List<Long> = listOf(500L, 1_500L, 3_000L)

/** 正常値を受信した後に自動再試行回数をリセットするのに必要な安定継続時間（ms）。 */
const val THEME_OBSERVATION_STABLE_RESET_MS = 30_000L

/**
 * テーマおよびアプリ共通の UI 状態
 */
sealed interface ThemeUiState {
    /** DataStore 読み込み中 */
    data object Loading : ThemeUiState

    /** 初回読込で失敗し、有効な設定値がまだ得られていない状態 */
    data class LoadError(
        val message: String = THEME_SETTINGS_LOAD_ERROR_MESSAGE,
        val isRetrying: Boolean = false,
    ) : ThemeUiState

    /**
     * 読み込み完了
     *
     * 正常取得後に監視が失敗した場合は直近の [settings] を維持し、
     * 自動復旧できなかった場合のみ [observationError] へ固定メッセージを設定する。
     */
    data class Success(
        val settings: ThemeSettings,
        val observationError: String? = null,
        val isRetryingObservation: Boolean = false,
    ) : ThemeUiState
}

/**
 * 初回セットアップ画面の草稿・保存状態
 *
 * @property draftThemeMode 未確定のテーマ選択草稿（null の場合は保存済みテーマを使用）
 * @property isSaving 確定処理または完了値の反映待ち中か
 * @property saveError 保存失敗時の固定日本語メッセージ
 */
data class FirstLaunchUiState(
    val draftThemeMode: AppThemeMode? = null,
    val isSaving: Boolean = false,
    val saveError: String? = null,
)
