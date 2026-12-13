package com.github.stm7128.hycohyco.ui.common

import com.github.stm7128.hycohyco.data.update.ApkDownloadProgress
import com.github.stm7128.hycohyco.data.update.ApkInstallOutcome
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.AppUpdateCheckInterval
import com.github.stm7128.hycohyco.domain.model.InstallMethodAvailability
import com.github.stm7128.hycohyco.domain.model.ParsedReleaseNotes
import java.util.Locale

/**
 * アプリ内アップデートのダウンロード・適用進行状態
 */
sealed interface AppUpdatePhase {
    data object Idle : AppUpdatePhase

    data class Downloading(val progress: ApkDownloadProgress) : AppUpdatePhase

    data class Installing(val method: AppInstallMethod) : AppUpdatePhase

    data class WaitingUnknownAppPermission(
        val apkPath: String,
        val autoLaunchSettings: Boolean = true,
    ) : AppUpdatePhase

    data class Completed(
        val method: AppInstallMethod,
        val message: String,
    ) : AppUpdatePhase

    data class Error(
        val message: String,
        val canFallbackToNative: Boolean = false,
        val downloadedApkPath: String? = null,
    ) : AppUpdatePhase
}

/**
 * アプリ内アップデート確認およびインストーラー連携の共有 UI 状態
 */
data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val autoCheckEnabled: Boolean = true,
    val checkInterval: AppUpdateCheckInterval = AppUpdateCheckInterval.TWENTY_FOUR_HOURS,
    val activeRelease: AppReleaseInfo? = null,
    val currentVersion: String = "",
    val installMethod: AppInstallMethod = AppInstallMethod.NATIVE,
    val methodAvailabilities: List<InstallMethodAvailability> = emptyList(),
    val updatePhase: AppUpdatePhase = AppUpdatePhase.Idle,
) {
    fun availabilityOf(method: AppInstallMethod): InstallMethodAvailability? =
        methodAvailabilities.firstOrNull { it.method == method }
}

/** ダウンロード進捗のサイズ表示文字列を生成する */
internal fun formatUpdateProgressText(progress: ApkDownloadProgress): String {
    val downloadedMb = progress.downloadedBytes / (1024.0 * 1024.0)
    return if (progress.totalBytes > 0L) {
        val totalMb = progress.totalBytes / (1024.0 * 1024.0)
        val percent = ((progress.fraction ?: 0f) * 100f).toInt().coerceIn(0, 100)
        String.format(Locale.ROOT, "%.1f / %.1f MB (%d%%)", downloadedMb, totalMb, percent)
    } else {
        String.format(Locale.ROOT, "%.1f MB ダウンロード中…", downloadedMb)
    }
}

/** Debug ビルド専用の Morphe 風更新シートサンプルデータを生成する */
internal fun createDebugSampleRelease(): AppReleaseInfo = AppReleaseInfo(
    tagName = "v9.9.9",
    displayVersion = "v9.9.9",
    htmlUrl = "https://github.com/stm7128/HycoHyco/releases",
    downloadUrl = "https://github.com/stm7128/HycoHyco/releases/latest",
    publishedAtIso = "2026-12-08T18:00:00Z",
    displayDate = "2026/12/08",
    notes = ParsedReleaseNotes(
        important = true,
        notice = "これは Debug 版専用のサンプル表示です。セキュリティ更新や重要な案内がある場合はこのように強調カードが表示されます。",
        features = listOf("アプリ内 APK ダウンロードと 4 方式インストーラーに対応"),
        fixes = listOf("一時停止中シークへの弾幕追従を改善"),
        improvements = listOf("共有 URL・Deep Link を nicovideo.gay に対応"),
        isStructuredFromJson = true,
    ),
)

/** インストーラー実行結果からシート表示フェーズへ変換する */
internal fun ApkInstallOutcome.toAppUpdatePhase(
    method: AppInstallMethod,
    apkPath: String,
    autoLaunchSettings: Boolean,
): AppUpdatePhase = when (this) {
    is ApkInstallOutcome.Launched -> AppUpdatePhase.Idle
    is ApkInstallOutcome.Completed -> AppUpdatePhase.Completed(
        method = this.method,
        message = "${this.method.displayName} によるアップデートを適用しました",
    )
    is ApkInstallOutcome.NeedsUnknownAppSourcesPermission ->
        AppUpdatePhase.WaitingUnknownAppPermission(apkPath, autoLaunchSettings)
    is ApkInstallOutcome.Unavailable -> AppUpdatePhase.Error(
        message = reason,
        canFallbackToNative = this.method != AppInstallMethod.NATIVE,
        downloadedApkPath = apkPath,
    )
    is ApkInstallOutcome.Failed -> AppUpdatePhase.Error(
        message = message,
        canFallbackToNative = allowNativeFallback && method != AppInstallMethod.NATIVE,
        downloadedApkPath = apkPath,
    )
}
