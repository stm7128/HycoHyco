package com.github.stm7128.hycohyco.ui.common

import android.content.Context
import android.content.pm.ApplicationInfo
import android.widget.Toast
import com.github.stm7128.hycohyco.data.local.AppUpdatePreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.AppUpdatePolicy
import com.github.stm7128.hycohyco.domain.model.ParsedReleaseNotes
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

    /** Debug ビルド限定で、埋め込み JSON 相当のサンプルデータを使った Morphe 風シートを表示する */
    fun showDebugSampleSheet(context: Context) {
        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebuggable) return
        val currentVersion = resolveInstalledAppVersionName(context.applicationContext)
        _uiState.value = _uiState.value.copy(
            activeRelease = AppReleaseInfo(
                tagName = "v9.9.9",
                displayVersion = "v9.9.9",
                htmlUrl = "https://github.com/stm7128/HycoHyco/releases",
                downloadUrl = "https://github.com/stm7128/HycoHyco/releases/latest",
                publishedAtIso = "2026-12-08T18:00:00Z",
                displayDate = "2026/12/08",
                notes = ParsedReleaseNotes(
                    important = true,
                    notice = "これは Debug 版専用のサンプル表示です。セキュリティ更新や重要な案内がある場合はこのように強調カードが表示されます。",
                    features = listOf(
                        "アプリ内アップデート確認と Morphe 風タイムラインシートを追加",
                        "動画カード長押し＆右上 ⋮ ケバブメニューを全一覧へ展開",
                        "再生キューへの即時追加・次に再生ショートカットに対応",
                        "API 31+ シームレス自動 PiP 遷移パラメータ同期に対応",
                        "設定画面に不具合報告用の環境情報プリフィル導線を追加",
                        "6件目以降は「すべて表示」ボタンで折りたたみ展開を確認可能",
                    ),
                    fixes = listOf(
                        "ミニプレイヤーから PiP へ移行する際の残像チラつきを解消",
                        "Material You シートのバー高さ調整・閉鎖アニメーションを統一",
                    ),
                    improvements = listOf(
                        "認証トークンを Android Keystore 暗号化ストアへ分離保護",
                        "compileSdk 37.1 引き上げと AAR メタデータ検査を再有効化",
                    ),
                    isStructuredFromJson = true,
                ),
            ),
            currentVersion = currentVersion,
        )
    }
}
