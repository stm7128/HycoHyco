package com.github.stm7128.hycohyco.ui

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings

/** 起動時の設定読込失敗時に表示する固定メッセージ */
const val THEME_SETTINGS_LOAD_ERROR_MESSAGE = "設定を読み込めませんでした"

/** 初回セットアップ保存失敗時に表示する固定メッセージ */
const val FIRST_LAUNCH_SAVE_ERROR_MESSAGE = "設定を保存できませんでした。もう一度お試しください。"

/** 初回セットアップ完了値の再確認に失敗した時の固定メッセージ */
const val FIRST_LAUNCH_CONFIRM_ERROR_MESSAGE = "完了状態を確認できませんでした。もう一度お試しください。"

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

    /** 読み込み完了 */
    data class Success(val settings: ThemeSettings) : ThemeUiState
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
