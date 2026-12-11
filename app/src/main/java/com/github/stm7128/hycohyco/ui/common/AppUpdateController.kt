package com.github.stm7128.hycohyco.ui.common

import android.content.Context
import android.content.pm.ApplicationInfo
import android.widget.Toast
import com.github.stm7128.hycohyco.data.local.AppUpdatePreferencesDataSource
import com.github.stm7128.hycohyco.data.update.ApkDownloadProgress
import com.github.stm7128.hycohyco.data.update.ApkInstallCoordinator
import com.github.stm7128.hycohyco.data.update.ApkInstallOutcome
import com.github.stm7128.hycohyco.data.update.ApkPackageVerifier
import com.github.stm7128.hycohyco.data.update.ApkUpdateDownloader
import com.github.stm7128.hycohyco.data.update.ApkVerificationResult
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.AppUpdatePolicy
import com.github.stm7128.hycohyco.domain.model.SemanticVersion
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
                _uiState.update {
                    it.copy(autoCheckEnabled = prefs.autoCheckEnabled, installMethod = prefs.installMethod)
                }
            }
            .launchIn(scope)
    }

    /** 端末上の各インストール方式の利用可否・権限状態を最新化する */
    fun refreshInstallAvailability(context: Context) {
        val availabilities = apkInstallCoordinator.inspectAvailability(context.applicationContext)
        _uiState.update { it.copy(methodAvailabilities = availabilities) }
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
                _uiState.update {
                    if (it.activeRelease == null) {
                        it.copy(activeRelease = release, currentVersion = currentVersion, updatePhase = AppUpdatePhase.Idle)
                    } else it
                }
            } else if (_uiState.value.activeRelease == null) {
                apkUpdateDownloader.cleanupUpdateCache(appContext)
            }
        }
    }

    /** 設定画面からユーザーが明示的に最新アップデートを確認する */
    fun checkManually(context: Context) {
        if (_uiState.value.isChecking || _uiState.value.activeRelease != null) return
        val appContext = context.applicationContext
        val currentVersion = resolveInstalledAppVersionName(appContext)
        _uiState.update { it.copy(isChecking = true) }
        scope.launch {
            val release = appUpdateRepository.fetchLatestRelease().getOrNull()
            if (release == null) {
                _uiState.update { it.copy(isChecking = false) }
                Toast.makeText(appContext, "アップデートの確認に失敗しました", Toast.LENGTH_SHORT).show()
                return@launch
            }
            appUpdatePreferences.recordCheckTimestamp(System.currentTimeMillis())
            if (SemanticVersion.isNewer(currentVersion, release.tagName)) {
                refreshInstallAvailability(appContext)
                _uiState.update {
                    if (it.activeRelease == null) {
                        it.copy(
                            isChecking = false,
                            activeRelease = release,
                            currentVersion = currentVersion,
                            updatePhase = AppUpdatePhase.Idle,
                        )
                    } else it.copy(isChecking = false)
                }
            } else {
                _uiState.update { it.copy(isChecking = false) }
                val display = SemanticVersion.normalizeDisplay(currentVersion)
                Toast.makeText(appContext, "最新バージョン ($display) を利用中です", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** 表示中リリースの APK をダウンロードし、検証後に選択中方式でインストールを起動する */
    fun startDownloadAndInstall(context: Context) {
        val state = _uiState.value
        val release = state.activeRelease ?: return
        if (downloadInstallJob?.isCompleted == false || state.updatePhase is AppUpdatePhase.WaitingUnknownAppPermission) {
            return
        }
        val appContext = context.applicationContext
        val method = state.installMethod
        refreshInstallAvailability(appContext)
        if (_uiState.value.availabilityOf(method)?.isAvailable == false) return
        downloadInstallJob = scope.launch {
            val downloadContext = currentCoroutineContext()
            setUpdatePhase(AppUpdatePhase.Downloading(ApkDownloadProgress(0L, -1L)))
            val downloadResult = apkUpdateDownloader.downloadApk(
                context = appContext,
                tagName = release.tagName,
                downloadUrl = release.downloadUrl,
                onProgress = { progress ->
                    _uiState.update {
                        if (downloadContext.isActive) it.copy(updatePhase = AppUpdatePhase.Downloading(progress)) else it
                    }
                }
            )
            downloadContext.ensureActive()
            val apkFile = downloadResult.getOrElse { error ->
                setUpdatePhase(AppUpdatePhase.Error(error.localizedMessage ?: "APK のダウンロードに失敗しました"))
                return@launch
            }
            executeInstall(appContext, apkFile, method)
        }
    }

    /** キャッシュ済み APK を再検証して標準インストーラーで開き直す */
    fun installCachedWithNative(context: Context) {
        if (downloadInstallJob?.isCompleted == false) return
        val appContext = context.applicationContext
        val phase = _uiState.value.updatePhase
        val cachedPath = when (phase) {
            is AppUpdatePhase.Error -> phase.downloadedApkPath
            is AppUpdatePhase.WaitingUnknownAppPermission -> phase.apkPath
            else -> null
        } ?: return
        downloadInstallJob = scope.launch {
            val file = File(cachedPath)
            setUpdatePhase(AppUpdatePhase.Installing(AppInstallMethod.NATIVE))
            if (!verifyInstallApk(appContext, file)) return@launch
            executeInstall(appContext, file, AppInstallMethod.NATIVE, autoLaunchSettings = phase is AppUpdatePhase.Error)
        }
    }

    /** 「不明なアプリのインストール」設定画面への自動起動を消費済みにする */
    fun markUnknownSourcesPromptLaunched() {
        _uiState.update {
            val waiting = it.updatePhase as? AppUpdatePhase.WaitingUnknownAppPermission
            if (waiting?.autoLaunchSettings == true) it.copy(updatePhase = waiting.copy(autoLaunchSettings = false)) else it
        }
    }

    /** インストール許可画面から戻ったときに許可済みなら自動でインストールを再開する */
    fun onReturnedFromUnknownSourcesSettings(context: Context) {
        val appContext = context.applicationContext
        refreshInstallAvailability(appContext)
        if (_uiState.value.updatePhase is AppUpdatePhase.WaitingUnknownAppPermission &&
            appContext.packageManager.canRequestPackageInstalls()
        ) {
            installCachedWithNative(appContext)
        }
    }

    fun cancelDownload() {
        if (_uiState.value.updatePhase !is AppUpdatePhase.Downloading) return
        downloadInstallJob?.cancel()
        setUpdatePhase(AppUpdatePhase.Idle)
    }

    private fun setUpdatePhase(phase: AppUpdatePhase) {
        _uiState.update { it.copy(updatePhase = phase) }
    }

    private suspend fun verifyInstallApk(context: Context, apkFile: File): Boolean {
        val verification = withContext(Dispatchers.IO) { ApkPackageVerifier.verifyApkFile(context, apkFile) }
        if (verification is ApkVerificationResult.Invalid) {
            setUpdatePhase(AppUpdatePhase.Error(verification.reason))
            return false
        }
        return true
    }

    private suspend fun executeInstall(
        appContext: Context,
        apkFile: File,
        method: AppInstallMethod,
        autoLaunchSettings: Boolean = true,
    ) {
        setUpdatePhase(AppUpdatePhase.Installing(method))
        if (!verifyInstallApk(appContext, apkFile)) return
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
                AppUpdatePhase.WaitingUnknownAppPermission(apkFile.absolutePath, autoLaunchSettings)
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
        setUpdatePhase(nextPhase)
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        scope.launch { appUpdatePreferences.setAutoCheckEnabled(enabled) }
    }

    fun dismissSheet() {
        _uiState.update {
            when (it.updatePhase) {
                is AppUpdatePhase.Downloading, is AppUpdatePhase.Installing -> it
                else -> it.copy(activeRelease = null, updatePhase = AppUpdatePhase.Idle)
            }
        }
    }

    fun skipActiveVersion() {
        val tag = _uiState.value.activeRelease?.tagName.orEmpty()
        dismissSheet()
        if (tag.isNotBlank() && _uiState.value.activeRelease == null) {
            scope.launch { appUpdatePreferences.setIgnoredTag(tag) }
        }
    }

    /** Debug ビルド限定のサンプルシート表示 */
    fun showDebugSampleSheet(context: Context) {
        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!isDebuggable) return
        val appContext = context.applicationContext
        refreshInstallAvailability(appContext)
        val currentVersion = resolveInstalledAppVersionName(appContext)
        _uiState.update {
            it.copy(
                activeRelease = createDebugSampleRelease(),
                currentVersion = currentVersion,
                updatePhase = AppUpdatePhase.Idle,
            )
        }
    }
}
