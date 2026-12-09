package com.github.stm7128.hycohyco.domain.model

/**
 * アプリ内アップデート時に使用する APK インストール方式
 */
enum class AppInstallMethod(
    val storageName: String,
    val displayName: String,
    val description: String,
) {
    /** Android 標準のパッケージインストーラー（確認画面あり） */
    NATIVE(
        storageName = "NATIVE",
        displayName = "標準インストーラー",
        description = "追加アプリ不要で Android 標準の更新画面を開きます",
    ),

    /** Shizuku 経由での非対話インストール（確認画面なし） */
    SHIZUKU(
        storageName = "SHIZUKU",
        displayName = "Shizuku",
        description = "Shizuku 権限で確認画面なしに更新を適用します",
    ),

    /** Shevery 経由での非対話インストール（確認画面なし） */
    SHEVERY(
        storageName = "SHEVERY",
        displayName = "Shevery",
        description = "Shevery 権限で確認画面なしに更新を適用します",
    ),

    /** InstallerX Revived へダウンロード済み APK を渡して更新 */
    INSTALLER_X_REVIVED(
        storageName = "INSTALLER_X_REVIVED",
        displayName = "InstallerX Revived",
        description = "ダウンロードした APK を InstallerX Revived で開きます",
    );

    companion object {
        fun fromName(raw: String?): AppInstallMethod =
            entries.firstOrNull { it.storageName.equals(raw?.trim(), ignoreCase = true) } ?: NATIVE
    }
}

/**
 * 端末上での各インストール方式の利用可否状態
 */
data class InstallMethodAvailability(
    val method: AppInstallMethod,
    val isAvailable: Boolean,
    val statusLabel: String,
    val needsPermissionGrant: Boolean = false,
)
