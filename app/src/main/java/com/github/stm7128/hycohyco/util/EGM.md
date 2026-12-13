# util

## Overview
アプリ全体で共有するプラットフォーム補助・安全ログ出力・WebView Cookie 後始末ユーティリティを提供するパッケージ。

## Interface
- `[NetworkHelper.kt:NetworkHelper]` / `[NetworkHelper.kt:NetworkHelper.isWifiConnected]` — `ConnectivityManager` 経由で Wi-Fi / 有線 LAN 接続を判定する。
- `[SafeLog.kt:SafeLogConfig]` / `[SafeLog.kt:safeLogD]` / `[SafeLog.kt:safeLogI]` / `[SafeLog.kt:safeLogW]` / `[SafeLog.kt:safeLogE]` — `SafeLogConfig.isDebugBuild` に応じてログ出力を制御し、`sanitizeLogText` で認証 Cookie・Bearer トークン・URL クエリをマスクする共通ログヘルパー。
- `[WebLoginCookies.kt:clearWebLoginCookies]` — 認証用 WebView の `CookieManager` 内の Cookie を全消去して保存する。

## Invariants
- `SafeLogConfig.isDebugBuild == false`（Release ビルド）時は `safeLogD` を抑止し、`safeLogW` / `safeLogE` は生 `Throwable` や例外メッセージ全文を渡さず「サニタイズ済み要約 + `[例外クラス名]`」のみ出力する。
- `[NetworkHelper.kt:NetworkHelper.isWifiConnected]` はシステムサービス未取得時に例外を投げず `false` を返す。

## Side Effects
- `[SafeLog.kt]` は設定された `logSink`（既定 `android.util.Log`）へ出力する。
- `[WebLoginCookies.kt:clearWebLoginCookies]` は `CookieManager.removeAllCookies` と `flush()` を実行する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
