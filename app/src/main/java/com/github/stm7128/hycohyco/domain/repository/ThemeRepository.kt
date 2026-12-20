package com.github.stm7128.hycohyco.domain.repository

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import kotlinx.coroutines.flow.Flow

/**
 * ホームタブ配置の保存時に、編集開始時の基準状態から他の操作により設定が変更されていたことを表す競合例外。
 */
class HomeTabLayoutConflictException(
    message: String = "ホームタブ設定が他の操作により変更されました。最新の設定を再読込してください",
) : IllegalStateException(message)

/**
 * テーマ設定の取得・更新を司るリポジトリインターフェース
 */
interface ThemeRepository {
    /** テーマ設定の監視 Flow（読込失敗時は既定値へフォールバック） */
    val themeSettings: Flow<ThemeSettings>

    /**
     * テーマ設定の厳格な監視 Flow。
     *
     * DataStore 読込失敗（`IOException` 等）を既定値で吸収せず、監視側へそのまま通知する。
     */
    val themeSettingsStrict: Flow<ThemeSettings>

    /**
     * ホーム上部タブ配置専用の監視 Flow。
     *
     * DataStore 読込失敗（`IOException` 等）を既定値で吸収せず、監視側へそのまま通知する。
     */
    val homeTabLayout: Flow<HomeTabLayout>

    /**
     * テーマモード（HyperOS / Material You）を変更する
     *
     * @param mode 新しいテーマモード
     */
    suspend fun setThemeMode(mode: AppThemeMode)

    /**
     * ダークテーマ設定を変更する
     *
     * @param config 新しいダークテーマ設定
     */
    suspend fun setDarkThemeConfig(config: DarkThemeConfig)

    /**
     * Material You ダイナミックカラーの有効/無効を切り替える
     *
     * @param enabled 有効にする場合は true
     */
    suspend fun setDynamicColor(enabled: Boolean)

    /**
     * AMOLED ピュアブラックモードの有効/無効を切り替える
     *
     * @param enabled 有効にする場合は true
     */
    suspend fun setAmoledBlack(enabled: Boolean)

    /**
     * クロームブラー効果（API 33+ すりガラス表示）の有効/無効を切り替える
     *
     * @param enabled 有効にする場合は true
     */
    suspend fun setBlurEnabled(enabled: Boolean)

    /**
     * 選択されたテーマモードと初回起動セットアップ完了フラグを単一トランザクションで保存する。
     *
     * すでに完了済みの場合は上書きせず、失敗時は [Result.failure] を返す（キャンセルは再送出）。
     */
    suspend fun completeFirstLaunch(themeMode: AppThemeMode): Result<Unit>

    /**
     * 起動時のデフォルトホーム画面モードを変更する
     *
     * 現在のホームタブ表示設定に基づき、非表示タブが指定された場合は表示順先頭へ補正する。
     */
    suspend fun setDefaultHomeMode(mode: HomeMode)

    /**
     * 永続化ストレージから現在の正規化済みホームタブ配置を直接読み込む。
     *
     * 読込失敗時は暫定値を返さず失敗の [Result] を返す。
     */
    suspend fun loadHomeTabLayout(): Result<HomeTabLayout>

    /**
     * ホームタブの並び順・非表示設定・起動先を検証のうえ単一トランザクションで保存する。
     *
     * [expectedBaseLayout] が非 null の場合、保存直前の設定値が一致するか照合し、
     * 競合時は上書きせず [HomeTabLayoutConflictException] を含む失敗の [Result] を返す。
     */
    suspend fun saveHomeTabLayout(
        layout: HomeTabLayout,
        expectedBaseLayout: HomeTabLayout? = null,
    ): Result<HomeTabLayout>
}
