package com.github.stm7128.hycohyco.ui.common

import com.github.stm7128.hycohyco.data.update.ApkDownloadProgress
import com.github.stm7128.hycohyco.data.update.ApkInstallOutcome
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.AppUpdateCheckInterval
import com.github.stm7128.hycohyco.domain.model.InstallMethodAvailability
import com.github.stm7128.hycohyco.domain.model.ParsedReleaseNotes
import com.github.stm7128.hycohyco.domain.model.SemanticVersion
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import kotlinx.coroutines.CancellationException
import java.util.Locale

internal const val UNAPPLIED_RELEASES_FETCH_LIMIT = 20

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
    val unappliedReleases: List<AppReleaseInfo> = emptyList(),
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

/**
 * 直近リリース一覧から現在版より新しい未適用リリースを最新降順で抽出する。
 * 重複タグを排除し、先頭が必ず [activeRelease] になるよう保証する。
 */
internal fun resolveUnappliedReleases(
    currentVersion: String,
    activeRelease: AppReleaseInfo,
    recentReleases: List<AppReleaseInfo>?,
): List<AppReleaseInfo> {
    if (recentReleases.isNullOrEmpty()) return listOf(activeRelease)
    val activeTagKey = activeRelease.tagName.trim().lowercase(Locale.ROOT)
    val seenTags = mutableSetOf(activeTagKey)
    val olderUnapplied = recentReleases
        .asSequence()
        .filter { SemanticVersion.isNewer(currentVersion, it.tagName) }
        .filter { !SemanticVersion.isNewer(activeRelease.tagName, it.tagName) }
        .filter { release -> seenTags.add(release.tagName.trim().lowercase(Locale.ROOT)) }
        .sortedByDescending { SemanticVersion.parse(it.tagName) }
        .toList()
    return buildList {
        add(activeRelease)
        addAll(olderUnapplied)
    }
}

/** 未適用リリース一覧から「推奨更新」バッジの点灯有無を集約する */
internal fun hasImportantRelease(
    activeRelease: AppReleaseInfo,
    unappliedReleases: List<AppReleaseInfo>,
): Boolean = unappliedReleases.ifEmpty { listOf(activeRelease) }.any { it.notes.important }

/**
 * 未適用リリース一覧を API から取得して降順整形する。
 * 一覧取得失敗時は [activeRelease] の 1 件のみへフォールバックし、`CancellationException` は再送出する。
 */
internal suspend fun fetchUnappliedReleases(
    repository: AppUpdateRepository,
    currentVersion: String,
    activeRelease: AppReleaseInfo,
): List<AppReleaseInfo> {
    val recent = try {
        repository.fetchRecentReleases(limit = UNAPPLIED_RELEASES_FETCH_LIMIT).getOrNull()
    } catch (e: CancellationException) {
        throw e
    }
    return resolveUnappliedReleases(currentVersion, activeRelease, recent)
}

/** Debug ビルド専用の Morphe 風更新シートサンプルデータ（複数バージョン）を生成する */
internal fun createDebugSampleReleases(): List<AppReleaseInfo> = listOf(
    AppReleaseInfo(
        tagName = "v9.9.9",
        displayVersion = "v9.9.9",
        htmlUrl = "https://github.com/stm7128/HycoHyco/releases",
        downloadUrl = "https://github.com/stm7128/HycoHyco/releases/latest",
        publishedAtIso = "2026-12-08T18:00:00Z",
        displayDate = "2026/12/08",
        notes = ParsedReleaseNotes(
            important = false,
            notice = "これは Debug 版専用の複数バージョンサンプル表示です。",
            features = listOf("未適用バージョンのタイムライン一括表示に対応"),
            fixes = listOf("一時停止中シークへの弾幕追従を改善"),
            improvements = listOf("更新通知シートの視認性を向上"),
            isStructuredFromJson = true,
        ),
    ),
    AppReleaseInfo(
        tagName = "v9.9.8",
        displayVersion = "v9.9.8",
        htmlUrl = "https://github.com/stm7128/HycoHyco/releases",
        downloadUrl = "https://github.com/stm7128/HycoHyco/releases/latest",
        publishedAtIso = "2026-12-01T12:00:00Z",
        displayDate = "2026/12/01",
        notes = ParsedReleaseNotes(
            important = true,
            notice = "途中バージョンに重要な案内が含まれる場合もヘッダーに「推奨更新」が表示されます。",
            features = listOf("アプリ内 APK ダウンロードと 4 方式インストーラーに対応"),
            improvements = listOf("共有 URL・Deep Link の対応範囲を拡張"),
            isStructuredFromJson = true,
        ),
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
