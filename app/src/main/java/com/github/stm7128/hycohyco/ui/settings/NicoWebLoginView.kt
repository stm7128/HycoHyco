package com.github.stm7128.hycohyco.ui.settings

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoLinearProgressIndicator
import kotlinx.coroutines.delay
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.util.WebLoginCookieClearResult
import com.github.stm7128.hycohyco.util.awaitClearWebLoginCookies
import com.github.stm7128.hycohyco.util.clearWebLoginCookies
import java.io.ByteArrayInputStream

internal fun resolveCookieClearFailureMessage(result: WebLoginCookieClearResult): String? = when (result) {
    WebLoginCookieClearResult.CLEARED -> null
    WebLoginCookieClearResult.START_FAILED -> "ログイン用 Cookie の消去を開始できませんでした。再試行してください。"
    WebLoginCookieClearResult.COOKIES_REMAIN -> "前回のログイン用 Cookie を消去できませんでした。再試行してください。"
}

/**
 * ニコニコ公式ログイン画面を表示し、user_session Cookie を自動/手動で検知・抽出するコンポーネント。
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun NicoWebLoginView(
    onSessionExtracted: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var webViewInstance by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var isLoading by remember { mutableStateOf(true) }
    var isReadyToLoad by remember { mutableStateOf(false) }
    var clearFailure by remember { mutableStateOf<WebLoginCookieClearResult?>(null) }
    var clearAttempt by remember { mutableIntStateOf(0) }
    var isDisposed by remember { mutableStateOf(false) }
    var hasExtracted by remember { mutableStateOf(false) }

    fun destroyLoginView() {
        val view = webViewInstance ?: return
        webViewInstance = null
        view.stopLoading()
        view.clearHistory()
        view.clearCache(true)
        view.clearFormData()
        WebStorage.getInstance().deleteAllData()
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
        clearWebLoginCookies()
    }

    fun checkAndExtractSession(currentUrl: String?): Boolean {
        if (!isReadyToLoad || hasExtracted) return hasExtracted
        val targets = nicoLoginCookieUrls(currentUrl)
        if (targets.isEmpty()) return false
        val cm = CookieManager.getInstance()

        for (target in targets) {
            val cookies = cm.getCookie(target) ?: continue
            val candidate = cookies.split(";")
                .map { it.trim() }
                .firstOrNull { it.startsWith("user_session=") }
                ?.substringAfter("user_session=")
                ?.trim()

            if (!candidate.isNullOrBlank() && !candidate.equals("deleted", ignoreCase = true)) {
                hasExtracted = true
                // セッション抽出直後に WebView と Cookie を即座に破棄・消去 (AGENTS.md ルール3)
                destroyLoginView()
                onSessionExtracted("user_session=$candidate")
                return true
            }
        }
        return false
    }

    // 異常終了後の残留 Cookie や直前の遅延消去完了を待ってから認証画面を開く。
    // 開始失敗・残留時は WebView を生成せず再試行導線を出す。
    LaunchedEffect(clearAttempt) {
        isReadyToLoad = false
        clearFailure = null
        val result = awaitClearWebLoginCookies()
        if (isDisposed || hasExtracted) return@LaunchedEffect
        if (result == WebLoginCookieClearResult.CLEARED) {
            isReadyToLoad = true
        } else {
            clearFailure = result
        }
    }

    LaunchedEffect(isReadyToLoad, hasExtracted) {
        if (!isReadyToLoad || hasExtracted) return@LaunchedEffect
        while (!hasExtracted) {
            delay(1000)
            if (webViewInstance != null) checkAndExtractSession(webViewInstance?.url)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            isDisposed = true
            destroyLoginView()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HycoButton(
                onClick = { if (webViewInstance != null) checkAndExtractSession(webViewInstance?.url) },
                enabled = isReadyToLoad && !hasExtracted,
                modifier = Modifier.weight(1f).height(38.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                HycoIcon(HycoIcons.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                HycoText("ログイン完了 (Cookie取得)", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.width(8.dp))
            HycoIconButton(
                onClick = { webViewInstance?.reload() },
                enabled = isReadyToLoad && !hasExtracted,
                modifier = Modifier.size(38.dp)
            ) {
                HycoIcon(HycoIcons.Refresh, contentDescription = "再読み込み")
            }
        }

        if (!isReadyToLoad && clearFailure == null) {
            HycoLinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = HycoTheme.colors.primary
            )
        } else if (isReadyToLoad && isLoading && progress < 1.0f) {
            HycoLinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = HycoTheme.colors.primary
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val failureMessage = clearFailure?.let(::resolveCookieClearFailureMessage)
            if (failureMessage != null) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    HycoText(failureMessage, color = HycoTheme.colors.error, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    HycoButton(onClick = { clearAttempt++ }) {
                        HycoText("再試行", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else if (isReadyToLoad && !hasExtracted) AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
                            allowFileAccess = false
                            allowContentAccess = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        }

                        val cookieManager = CookieManager.getInstance()
                        cookieManager.setAcceptCookie(true)
                        cookieManager.setAcceptThirdPartyCookies(this, true)

                        setOnTouchListener { v, event ->
                            when (event.action) {
                                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                }
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                    v.parent?.requestDisallowInterceptTouchEvent(false)
                                }
                            }
                            false
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress / 100f
                                isLoading = newProgress < 100
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                !isRequestAllowed(request)

                            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                                // POST など、shouldOverrideUrlLoading を通らない初回リクエストも検査する。
                                return if (isRequestAllowed(request)) null
                                else WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(byteArrayOf()))
                            }

                            private fun isRequestAllowed(request: WebResourceRequest): Boolean {
                                val url = request.url.toString()
                                return if (request.isForMainFrame) isNicoLoginNavigationAllowed(url)
                                else isNicoLoginResourceAllowed(request.url.scheme, url)
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                if (url == null || !isNicoLoginNavigationAllowed(url)) {
                                    view?.stopLoading()
                                    return
                                }
                                super.onPageStarted(view, url, favicon)
                                isLoading = true
                                checkAndExtractSession(url)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                isLoading = false
                                checkAndExtractSession(url)
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                super.doUpdateVisitedHistory(view, url, isReload)
                                checkAndExtractSession(url)
                            }
                        }

                        webViewInstance = this
                        loadUrl("https://account.nicovideo.jp/login?site=niconico")
                    }
                }
            )
        }
    }
}
