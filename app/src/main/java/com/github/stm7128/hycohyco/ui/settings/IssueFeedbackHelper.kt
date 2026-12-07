package com.github.stm7128.hycohyco.ui.settings

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * 不具合報告時に共有する最小限の非個人診断情報
 */
data class DiagnosticInfo(
    val appVersion: String,
    val osVersion: String,
    val deviceModel: String,
    val themeModeOption: String,
)

/**
 * GitHub Issues への遷移 URL およびクリップボード貼り付け用環境情報の生成ヘルパー。
 * 認証 Cookie・ユーザー ID・視聴履歴などの個人情報は一切扱わない。
 */
object IssueFeedbackHelper {

    const val REPOSITORY_URL = "https://github.com/stm7128/HycoHyco"
    const val ISSUES_URL = "https://github.com/stm7128/HycoHyco/issues"
    const val FEATURE_REQUEST_URL =
        "https://github.com/stm7128/HycoHyco/issues/new?template=feature_request.yml"

    private const val BUG_REPORT_BASE_URL = "https://github.com/stm7128/HycoHyco/issues/new"
    private const val BUG_REPORT_TEMPLATE = "bug_report.yml"
    private const val THEME_OPTION_HYPER_OS = "HyperOS"
    private const val THEME_OPTION_MATERIAL_YOU = "Material You"

    /** `.github/ISSUE_TEMPLATE/bug_report.yml` の `theme_mode` 選択肢と一致する文字列を返す */
    fun resolveThemeOption(themeMode: AppThemeMode): String =
        when (themeMode) {
            AppThemeMode.HYPER_OS -> THEME_OPTION_HYPER_OS
            AppThemeMode.MATERIAL_YOU -> THEME_OPTION_MATERIAL_YOU
        }

    /** メーカー名の重複を避けた端末機種表記を生成する */
    fun formatDeviceModel(manufacturer: String, model: String): String {
        val cleanManufacturer = manufacturer.trim()
        val cleanModel = model.trim()
        return when {
            cleanModel.isBlank() && cleanManufacturer.isBlank() -> "Unknown"
            cleanModel.isBlank() -> cleanManufacturer
            cleanManufacturer.isBlank() -> cleanModel
            cleanModel.startsWith(cleanManufacturer, ignoreCase = true) -> cleanModel
            else -> "$cleanManufacturer $cleanModel"
        }
    }

    /** Android OS バージョンと API レベル表記を生成する */
    fun formatOsVersion(release: String, sdkInt: Int): String {
        val cleanRelease = release.trim().ifBlank { "?" }
        return "Android $cleanRelease (API $sdkInt)"
    }

    /** 端末上の現在情報から [DiagnosticInfo] を組み立てる */
    fun collectDiagnosticInfo(
        context: Context,
        themeMode: AppThemeMode,
    ): DiagnosticInfo = DiagnosticInfo(
        appVersion = resolveAppVersionName(context),
        osVersion = formatOsVersion(Build.VERSION.RELEASE.orEmpty(), Build.VERSION.SDK_INT),
        deviceModel = formatDeviceModel(Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty()),
        themeModeOption = resolveThemeOption(themeMode),
    )

    /** インストール済みアプリの `versionName` を取得する */
    fun resolveAppVersionName(context: Context): String {
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
        }.getOrNull()
        return pkgInfo?.versionName.orEmpty().ifBlank { "1.0.0" }
    }

    /** クリップボードコピー用の環境情報テキストを組み立てる */
    fun buildDiagnosticSummaryText(info: DiagnosticInfo): String = buildString {
        appendLine("- アプリバージョン: ${info.appVersion}")
        appendLine("- Android OS: ${info.osVersion}")
        appendLine("- 端末機種: ${info.deviceModel}")
        append("- デザインシステム: ${info.themeModeOption}")
    }

    /** 環境情報をクエリパラメータで自動入力した `bug_report.yml` 起動 URL を生成する */
    fun buildBugReportUrl(info: DiagnosticInfo): String {
        val params = listOf(
            "template" to BUG_REPORT_TEMPLATE,
            "app_version" to info.appVersion,
            "os_version" to info.osVersion,
            "device_model" to info.deviceModel,
            "theme_mode" to info.themeModeOption,
        )
        val query = params.joinToString("&") { (key, value) ->
            "${encodeQueryValue(key)}=${encodeQueryValue(value)}"
        }
        return "$BUG_REPORT_BASE_URL?$query"
    }

    private fun encodeQueryValue(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}
