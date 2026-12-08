package com.github.stm7128.hycohyco.ui.common

import android.content.Context
import android.widget.Toast
import com.github.stm7128.hycohyco.data.local.AppUpdatePreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.AppUpdatePolicy
import com.github.stm7128.hycohyco.domain.model.SemanticVersion
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * アプリ内アップデート確認の共有 UI 状態
 */
data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val autoCheckEnabled: Boolean = true,
    val activeRelease: AppReleaseInfo? = null,
    val currentVersion: String = "",
)

/**
 * 起動時サイレントチェック・設定画面からの手動確認・更新シート開閉を統括するアプリ共有コントローラー
 */
class AppUpdateController(
    private val appUpdateRepository: AppUpdateRepository,
    private val appUpdatePreferences: AppUpdatePreferencesDataSource,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _uiState = MutableStateFlow(AppUpdateUiState())
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private var hasAttemptedLaunchCheck = false

    init {
        appUpdatePreferences.state
            .onEach { prefs ->
                _uiState.value = _uiState.value.copy(autoCheckEnabled = prefs.autoCheckEnabled)
            }
            .launchIn(scope)
    }

    /**
     * 起動時に 1 回だけ、設定 ON かつ 24 時間クールダウン経過時のみバックグラウンド確認を実行する。
     */
    fun checkOnLaunchIfNeeded(context: Context) {
        if (hasAttemptedLaunchCheck || _uiState.value.isChecking) return
        hasAttemptedLaunchCheck = true
        val appContext = context.applicationContext
        val currentVersion = resolveInstalledAppVersionName(appContext)
        scope.launch {
            val prefs = appUpdatePreferences.state.first()
            val now = System.currentTimeMillis()
            if (!AppUpdatePolicy.shouldRunAutoCheck(prefs.autoCheckEnabled, prefs.lastCheckEpochMs, now)) {
                return@launch
            }
            val release = appUpdateRepository.fetchLatestRelease().getOrNull() ?: return@launch
            appUpdatePreferences.recordCheckTimestamp(now)
            if (AppUpdatePolicy.shouldShowAutoPrompt(currentVersion, release, prefs.ignoredTag)) {
                _uiState.value = _uiState.value.copy(
                    activeRelease = release,
                    currentVersion = currentVersion,
                )
            }
        }
    }

    /**
     * 設定画面からユーザーが明示的に最新アップデートを確認する（常に結果をフィードバックする）。
     */
    fun checkManually(context: Context) {
        if (_uiState.value.isChecking) return
        val appContext = context.applicationContext
        val currentVersion = resolveInstalledAppVersionName(appContext)
        _uiState.value = _uiState.value.copy(isChecking = true)
        scope.launch {
            val result = appUpdateRepository.fetchLatestRelease()
            val release = result.getOrNull()
            if (release == null) {
                _uiState.value = _uiState.value.copy(isChecking = false)
                Toast.makeText(appContext, "アップデートの確認に失敗しました", Toast.LENGTH_SHORT).show()
                return@launch
            }
            appUpdatePreferences.recordCheckTimestamp(System.currentTimeMillis())
            if (SemanticVersion.isNewer(currentVersion, release.tagName)) {
                _uiState.value = _uiState.value.copy(
                    isChecking = false,
                    activeRelease = release,
                    currentVersion = currentVersion,
                )
            } else {
                _uiState.value = _uiState.value.copy(isChecking = false)
                val display = SemanticVersion.normalizeDisplay(currentVersion)
                Toast.makeText(appContext, "最新バージョン ($display) を利用中です", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** 起動時自動アップデート確認の有効/無効を切り替える */
    fun setAutoCheckEnabled(enabled: Boolean) {
        scope.launch {
            appUpdatePreferences.setAutoCheckEnabled(enabled)
        }
    }

    /** 更新案内シートを閉じる */
    fun dismissSheet() {
        _uiState.value = _uiState.value.copy(activeRelease = null)
    }

    /** 表示中のバージョンを起動時自動通知対象からスキップして閉じる */
    fun skipActiveVersion() {
        val tag = _uiState.value.activeRelease?.tagName.orEmpty()
        _uiState.value = _uiState.value.copy(activeRelease = null)
        if (tag.isNotBlank()) {
            scope.launch {
                appUpdatePreferences.setIgnoredTag(tag)
            }
        }
    }
}
