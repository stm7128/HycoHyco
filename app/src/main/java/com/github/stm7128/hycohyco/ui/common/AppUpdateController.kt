package com.github.stm7128.hycohyco.ui.common

import android.content.Context
import android.content.pm.ApplicationInfo
import android.widget.Toast
import com.github.stm7128.hycohyco.data.local.AppUpdatePreferencesDataSource
import com.github.stm7128.hycohyco.data.update.ApkDownloadProgress
import com.github.stm7128.hycohyco.data.update.ApkInstallCoordinator
import com.github.stm7128.hycohyco.data.update.ApkInstallOutcome
import com.github.stm7128.hycohyco.data.update.ApkUpdateDownloader
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.AppUpdatePolicy
import com.github.stm7128.hycohyco.domain.model.SemanticVersion
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.io.File

/**
 * 起動時サイレントチェック・設定画面からの手動確認・APK 直接 DL ＆インストール連携を統括するコントローラー
 */
class AppUpdateController(
    private val appUpdateRepository: AppUpdateRepository,
    private val appUpdatePreferences: AppUpdatePreferencesDataSource,
    private val apkUpdateDownloader: ApkUpdateDownloader = ApkUpdateDownloader(),
    private val apkInstallCoordinator: ApkInstallCoordinator = ApkInstallCoordinator(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val _uiState = MutableStateFlow(AppUpdateUiState())
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private var hasAttemptedLaunchCheck = false
    private var downloadInstallJob: Job? = null

    init {
        appUpdatePreferences.state
            .onEach { prefs ->
                _uiState.value = _uiState.value.copy(
                    autoCheckEnabled = prefs.autoCheckEnabled,
                    installMethod = prefs.installMethod,
                )
            }
            .launchIn(scope)
    }

    /** 端末上の各インストール方式の利用可否・権限状態を最新化する */
    fun refreshInstallAvailability(context: Context) {
        val availabilities = apkInstallCoordinator.inspectAvailability(context.applicationContext)
        _uiState.value = _uiState.value.copy(methodAvailabilities = availabilities)
    }

    /** 設定またはシートからアップデート適用方式を変更して永続化する */
    fun setInstallMethod(method: AppInstallMethod, context: Context? = null) {
        scope.launch {
            appUpdatePreferences.setInstallMethod(method)
        }
        if (context != null) {
            refreshInstallAvailability(context)
        }
    }

    /** 起動時に 1 回だけ、設定 ON かつ 24 時間クールダウン経過時のみバックグラウンド確認を実行する */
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
                refreshInstallAvailability(appContext)
                _uiState.value = _uiState.value.copy(
                    activeRelease = release,
                    currentVersion = currentVersion,
                    updatePhase = AppUpdatePhase.Idle,
                )
            } else {
                apkUpdateDownloader.cleanupUpdateCache(appContext)
            }
        }
    }

    /** 設定画面からユーザーが明示的に最新アップデートを確認する */
    fun checkManually(context: Context) {
        if (_uiState.value.isChecking) return
        val appContext = context.applicationContext
        val currentVersion = resolveInstalledAppVersionName(appContext)
        _uiState.value = _uiState.value.copy(isChecking = true)
        scope.launch {
            val release = appUpdateRepository.fetchLatestRelease().getOrNull()
            if (release == null) {
                _uiState.value = _uiState.value.copy(isChecking = false)
                Toast.makeText(appContext, "アップデートの確認に失敗しました", Toast.LENGTH_SHORT).show()
                return@launch
            }
            appUpdatePreferences.recordCheckTimestamp(System.currentTimeMillis())
            if (SemanticVersion.isNewer(currentVersion, release.tagName)) {
                refreshInstallAvailability(appContext)
                _uiState.value = _uiState.value.copy(
                    isChecking = false,
                    activeRelease = release,
                    currentVersion = currentVersion,
                    updatePhase = AppUpdatePhase.Idle,
                )
            } else {
                _uiState.value = _uiState.value.copy(isChecking = false)
                val display = SemanticVersion.normalizeDisplay(currentVersion)
                Toast.makeText(appContext, "最新バージョン ($display) を利用中です", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** 表示中リリースの APK をダウンロードし、検証後に選択中方式でインストールを起動する */
    fun startDownloadAndInstall(context: Context) {
        val release = _uiState.value.activeRelease ?: return
        val appContext = context.applicationContext
        val method = _uiState.value.installMethod
        downloadInstallJob?.cancel()
        downloadInstallJob = scope.launch {
            try {
                _uiState.value = _uiState.value.copy(
                    updatePhase = AppUpdatePhase.Downloading(ApkDownloadProgress(0L, -1L))
                )
                val downloadResult = apkUpdateDownloader.downloadApk(
                    context = appContext,
                    tagName = release.tagName,
                    downloadUrl = release.downloadUrl,
                    onProgress = { progress ->
                        _uiState.value = _uiState.value.copy(
                            updatePhase = AppUpdatePhase.Downloading(progress)
                        )
                    }
                )
                val apkFile = downloadResult.getOrElse { error ->
                    _uiState.value = _uiState.value.copy(
                        updatePhase = AppUpdatePhase.Error(
                            message = error.localizedMessage ?: "APK のダウンロードに失敗しました",
                            canFallbackToNative = false,
                        )
                    )
                    return@launch
                }
                executeInstall(appContext, apkFile, method)
            } catch (ce: CancellationException) {
                _uiState.value = _uiState.value.copy(updatePhase = AppUpdatePhase.Idle)
                throw ce
            }
        }
    }

    /** 既にダウンロード・検証済みの APK を標準インストーラーで開き直す */
    fun installCachedWithNative(context: Context) {
        val appContext = context.applicationContext
        val cachedPath = when (val phase = _uiState.value.updatePhase) {
            is AppUpdatePhase.Error -> phase.downloadedApkPath
            is AppUpdatePhase.WaitingUnknownAppPermission -> phase.apkPath
            else -> null
        } ?: return
        launchCachedNativeInstall(appContext, cachedPath)
    }

    /** 「不明なアプリのインストール」設定画面への自動起動を消費済みにする */
    fun markUnknownSourcesPromptLaunched() {
        val waiting = _uiState.value.updatePhase as? AppUpdatePhase.WaitingUnknownAppPermission ?: return
        if (waiting.autoLaunchSettings) {
            _uiState.value = _uiState.value.copy(
                updatePhase = waiting.copy(autoLaunchSettings = false)
            )
        }
    }

    /** インストール許可画面から戻ったときに許可済みなら自動でインストールを再開する */
    fun onReturnedFromUnknownSourcesSettings(context: Context) {
        val appContext = context.applicationContext
        refreshInstallAvailability(appContext)
        val waiting = _uiState.value.updatePhase as? AppUpdatePhase.WaitingUnknownAppPermission ?: return
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            _uiState.value = _uiState.value.copy(
                updatePhase = AppUpdatePhase.Error(
                    message = "「不明なアプリのインストール」が未許可のためインストールを開始できませんでした",
                    canFallbackToNative = false,
                    downloadedApkPath = waiting.apkPath,
                )
            )
            return
        }
        launchCachedNativeInstall(appContext, waiting.apkPath)
    }

    private fun launchCachedNativeInstall(appContext: Context, apkPath: String) {
        val file = File(apkPath)
        if (!file.exists()) {
            startDownloadAndInstall(appContext)
            return
        }
        downloadInstallJob?.cancel()
        downloadInstallJob = scope.launch {
            executeInstall(appContext, file, AppInstallMethod.NATIVE)
        }
    }

    fun cancelDownload() {
        downloadInstallJob?.cancel()
        downloadInstallJob = null
        _uiState.value = _uiState.value.copy(updatePhase = AppUpdatePhase.Idle)
    }

    private suspend fun executeInstall(
        appContext: Context,
        apkFile: File,
        method: AppInstallMethod,
    ) {
        _uiState.value = _uiState.value.copy(updatePhase = AppUpdatePhase.Installing(method))
        val outcome = apkInstallCoordinator.install(appContext, apkFile, method)
        if (outcome !is ApkInstallOutcome.NeedsUnknownAppSourcesPermission) {
            refreshInstallAvailability(appContext)
        }
        val nextPhase = when (outcome) {
            is ApkInstallOutcome.Launched -> AppUpdatePhase.Idle
            is ApkInstallOutcome.Completed -> AppUpdatePhase.Completed(
                method = outcome.method,
                message = "${outcome.method.displayName} によるアップデートを適用しました",
            )
            is ApkInstallOutcome.NeedsUnknownAppSourcesPermission ->
                AppUpdatePhase.WaitingUnknownAppPermission(apkFile.absolutePath)
            is ApkInstallOutcome.Unavailable -> AppUpdatePhase.Error(
                message = outcome.reason,
                canFallbackToNative = outcome.method != AppInstallMethod.NATIVE,
                downloadedApkPath = apkFile.absolutePath,
            )
            is ApkInstallOutcome.Failed -> AppUpdatePhase.Error(
                message = outcome.message,
                canFallbackToNative = outcome.allowNativeFallback && method != AppInstallMethod.NATIVE,
                downloadedApkPath = apkFile.absolutePath,
            )
        }
        _uiState.value = _uiState.value.copy(updatePhase = nextPhase)
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        scope.launch { appUpdatePreferences.setAutoCheckEnabled(enabled) }
    }

    fun dismissSheet() {
        cancelDownload()
        _uiState.value = _uiState.value.copy(activeRelease = null)
    }

    fun skipActiveVersion() {
        val tag = _uiState.value.activeRelease?.tagName.orEmpty()
        cancelDownload()
        _uiState.value = _uiState.value.copy(activeRelease = null)
        if (tag.isNotBlank()) {
            scope.launch { appUpdatePreferences.setIgnoredTag(tag) }
        }
    }

    /** Debug ビルド限定のサンプルシート表示 */
    fun showDebugSampleSheet(context: Context) {
        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebuggable) return
        val appContext = context.applicationContext
        refreshInstallAvailability(appContext)
        _uiState.value = _uiState.value.copy(
            activeRelease = createDebugSampleRelease(),
            currentVersion = resolveInstalledAppVersionName(appContext),
            updatePhase = AppUpdatePhase.Idle,
        )
    }
}
