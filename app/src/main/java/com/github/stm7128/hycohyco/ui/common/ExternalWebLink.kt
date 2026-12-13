package com.github.stm7128.hycohyco.ui.common

import android.content.Context
import com.github.stm7128.hycohyco.util.safeLogW
import android.widget.Toast
import androidx.compose.ui.platform.UriHandler
import java.net.URI

internal fun isExternalWebLink(value: String): Boolean {
    val uri = runCatching { URI(value) }.getOrNull() ?: return false
    return (uri.scheme.equals("https", ignoreCase = true) || uri.scheme.equals("http", ignoreCase = true)) &&
        !uri.host.isNullOrBlank() && uri.rawUserInfo == null
}

internal fun openExternalWebLink(
    context: Context,
    uriHandler: UriHandler,
    url: String,
    afterOpen: () -> Unit = {}
) {
    if (!isExternalWebLink(url)) {
        Toast.makeText(context, "無効なリンクです", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        uriHandler.openUri(url)
    } catch (_: RuntimeException) {
        safeLogW("ExternalWebLink", "外部リンクを開けませんでした")
        Toast.makeText(context, "リンクを開けませんでした", Toast.LENGTH_SHORT).show()
        return
    }
    afterOpen()
}
