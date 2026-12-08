package com.github.stm7128.hycohyco.ui.common

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * インストール済みアプリの `versionName` を取得する共通ヘルパー
 */
internal fun resolveInstalledAppVersionName(context: Context): String {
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
