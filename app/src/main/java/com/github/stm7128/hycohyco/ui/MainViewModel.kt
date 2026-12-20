package com.github.stm7128.hycohyco.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import com.github.stm7128.hycohyco.ui.main.MainTab
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * アプリ全体およびメイン画面の ViewModel
 *
 * @param themeRepository テーマ設定リポジトリ
 */
class MainViewModel(
    private val themeRepository: ThemeRepository,
    private val playerPreferencesDataSource: PlayerPreferencesDataSource? = null,
) : ViewModel() {

    /** 選択中のメインタブ (テーマ再構成時も保持される) */
    private val _selectedTab = MutableStateFlow(MainTab.HOME)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    /** Deep Link 等から開かれているユーザーページ ID */
    private val _openedUserId = MutableStateFlow<Long?>(null)
    val openedUserId: StateFlow<Long?> = _openedUserId.asStateFlow()

    /** Deep Link 等から開かれているマイリスト ID */
    private val _openedMylistId = MutableStateFlow<Long?>(null)
    val openedMylistId: StateFlow<Long?> = _openedMylistId.asStateFlow()

    /** Deep Link 等から開かれているシリーズ ID */
    private val _openedSeriesId = MutableStateFlow<Long?>(null)
    val openedSeriesId: StateFlow<Long?> = _openedSeriesId.asStateFlow()

    /** スライドジェスチャー有効モード */
    val gestureMode: StateFlow<PlayerGestureMode> = (playerPreferencesDataSource?.gestureMode
        ?: kotlinx.coroutines.flow.flowOf(PlayerGestureMode.FULLSCREEN_ONLY))
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = PlayerGestureMode.FULLSCREEN_ONLY
        )

    /** ボトムバーに「ショート」タブを表示するかどうか */
    val showShortsBottomTab: StateFlow<Boolean> = (playerPreferencesDataSource?.showShortsBottomTab
        ?: kotlinx.coroutines.flow.flowOf(true))
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    /** テーマ状態の StateFlow */
    private val _uiState = MutableStateFlow<ThemeUiState>(ThemeUiState.Loading)
    val uiState: StateFlow<ThemeUiState> = _uiState.asStateFlow()

    /** 初回セットアップ画面専用の草稿・保存状態 */
    private val _firstLaunchState = MutableStateFlow(FirstLaunchUiState())
    val firstLaunchState: StateFlow<FirstLaunchUiState> = _firstLaunchState.asStateFlow()

    private var themeObservationJob: Job? = null
    private var observationGeneration = 0L
    private var hasReceivedThemeSettings = false

    init {
        playerPreferencesDataSource?.showShortsBottomTab
            ?.onEach { visible ->
                if (!visible && _selectedTab.value == MainTab.SHORTS) {
                    _selectedTab.value = MainTab.HOME
                }
            }
            ?.launchIn(viewModelScope)
        startThemeObservation()
    }

    private fun startThemeObservation() {
        val generation = ++observationGeneration
        themeObservationJob?.cancel()
        themeObservationJob = viewModelScope.launch {
            try {
                themeRepository.themeSettingsStrict.collect { settings ->
                    if (generation != observationGeneration) return@collect
                    val current = (_uiState.value as? ThemeUiState.Success)?.settings
                    val effective = if (current?.isFirstLaunchCompleted == true && !settings.isFirstLaunchCompleted) {
                        // 一度完了済みと確認できた状態を画面上で未完了へ巻き戻さない
                        settings.copy(isFirstLaunchCompleted = true)
                    } else {
                        settings
                    }
                    hasReceivedThemeSettings = true
                    _uiState.value = ThemeUiState.Success(effective)
                    if (effective.isFirstLaunchCompleted) {
                        _firstLaunchState.value = FirstLaunchUiState()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                if (generation != observationGeneration) return@launch
                if (!hasReceivedThemeSettings) {
                    _uiState.value = ThemeUiState.LoadError(
                        message = THEME_SETTINGS_LOAD_ERROR_MESSAGE,
                        isRetrying = false,
                    )
                } else if (_firstLaunchState.value.isSaving) {
                    _firstLaunchState.value = _firstLaunchState.value.copy(
                        isSaving = false,
                        saveError = FIRST_LAUNCH_CONFIRM_ERROR_MESSAGE,
                    )
                }
            }
        }
    }

    /**
     * 初回読込失敗後にテーマ設定の監視を再試行する
     */
    fun retryThemeObservation() {
        val errorState = _uiState.value as? ThemeUiState.LoadError ?: return
        if (errorState.isRetrying) return
        _uiState.value = errorState.copy(isRetrying = true)
        startThemeObservation()
    }

    /**
     * メイン画面のタブを切り替える
     */
    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    /**
     * Deep Link 等で指定されたユーザー ID のユーザー詳細シートを開く
     */
    fun openUserPage(userId: Long) {
        if (userId > 0L) {
            _openedUserId.value = userId
        }
    }

    /**
     * ユーザー詳細シートを閉じる
     */
    fun closeUserPage() {
        _openedUserId.value = null
    }

    /**
     * Deep Link 等で指定されたマイリスト ID のマイリスト詳細シートを開く
     */
    fun openMylist(mylistId: Long) {
        if (mylistId > 0L) {
            _openedMylistId.value = mylistId
        }
    }

    /**
     * マイリスト詳細シートを閉じる
     */
    fun closeMylist() {
        _openedMylistId.value = null
    }

    /**
     * Deep Link 等で指定されたシリーズ ID のシリーズ詳細シートを開く
     */
    fun openSeries(seriesId: Long) {
        if (seriesId > 0L) {
            _openedSeriesId.value = seriesId
        }
    }

    /**
     * シリーズ詳細シートを閉じる
     */
    fun closeSeries() {
        _openedSeriesId.value = null
    }

    /**
     * テーマモード（HyperOS / Material You）を変更する
     */
    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            themeRepository.setThemeMode(mode)
        }
    }

    /**
     * ダークテーマ設定を変更する
     */
    fun setDarkThemeConfig(config: DarkThemeConfig) {
        viewModelScope.launch {
            themeRepository.setDarkThemeConfig(config)
        }
    }

    /**
     * 壁紙連動ダイナミックカラー (Monet) 設定を変更する
     */
    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            themeRepository.setDynamicColor(enabled)
        }
    }

    /**
     * AMOLED ピュアブラック設定を変更する
     */
    fun setAmoledBlack(enabled: Boolean) {
        viewModelScope.launch {
            themeRepository.setAmoledBlack(enabled)
        }
    }

    /**
     * クロームブラー効果（すりガラス表示）の有効/無効を変更する
     */
    fun setBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            themeRepository.setBlurEnabled(enabled)
        }
    }

    /**
     * 初回セットアップ画面でプレビューするテーマ草稿を更新する
     */
    fun selectFirstLaunchThemeMode(mode: AppThemeMode) {
        val currentState = _uiState.value as? ThemeUiState.Success ?: return
        if (currentState.settings.isFirstLaunchCompleted) return
        val draftState = _firstLaunchState.value
        if (draftState.isSaving) return
        _firstLaunchState.value = draftState.copy(draftThemeMode = mode, saveError = null)
    }

    /**
     * 初回セットアップのテーマ選択と完了フラグを単一トランザクションで保存する。
     *
     * 永続値の反映（`isFirstLaunchCompleted == true`）が監視 Flow から届くまで画面遷移しない。
     */
    fun confirmFirstLaunch() {
        val currentState = _uiState.value as? ThemeUiState.Success ?: return
        if (currentState.settings.isFirstLaunchCompleted) return
        val draftState = _firstLaunchState.value
        if (draftState.isSaving) return
        val targetMode = draftState.draftThemeMode ?: currentState.settings.themeMode
        _firstLaunchState.value = draftState.copy(isSaving = true, saveError = null)
        viewModelScope.launch {
            val result = themeRepository.completeFirstLaunch(targetMode)
            if (result.isFailure) {
                _firstLaunchState.value = _firstLaunchState.value.copy(
                    isSaving = false,
                    saveError = FIRST_LAUNCH_SAVE_ERROR_MESSAGE,
                )
                return@launch
            }
            val latest = (_uiState.value as? ThemeUiState.Success)?.settings
            if (latest?.isFirstLaunchCompleted == true) {
                _firstLaunchState.value = FirstLaunchUiState()
            } else if (themeObservationJob?.isActive != true) {
                startThemeObservation()
            }
        }
    }

    /**
     * スライドジェスチャー有効モードを変更する
     */
    fun setGestureMode(mode: PlayerGestureMode) {
        viewModelScope.launch {
            playerPreferencesDataSource?.setGestureMode(mode)
        }
    }

    /**
     * 起動時のデフォルトホーム画面モードを変更する
     */
    fun setDefaultHomeMode(mode: HomeMode) {
        viewModelScope.launch {
            themeRepository.setDefaultHomeMode(mode)
        }
    }
}
