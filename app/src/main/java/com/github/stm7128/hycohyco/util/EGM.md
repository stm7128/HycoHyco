# util

## Overview
アプリ全体で共有するプラットフォーム補助・安全ログ出力・WebView Cookie 後始末ユーティリティを提供するパッケージ。

## Interface
- `[NetworkHelper.kt:NetworkHelper]` / `[NetworkHelper.kt:NetworkHelper.isWifiConnected]` — `ConnectivityManager` 経由で Wi-Fi / 有線 LAN 接続を判定する。
- `[SafeLog.kt:SafeLogConfig]` / `[SafeLog.kt:safeLogD]` / `[SafeLog.kt:safeLogI]` / `[SafeLog.kt:safeLogW]` / `[SafeLog.kt:safeLogE]` — `SafeLogConfig.isDebugBuild` に応じてログ出力を制御し、`sanitizeLogText` で認証 Cookie（キー付き・生の `user_session_` 形式）・Bearer トークン・URL クエリをマスクする共通ログヘルパー。
- `[WebLoginCookies.kt:WebLoginCookieClearQueue]` / `[WebLoginCookies.kt:clearWebLoginCookies]` / `[WebLoginCookies.kt:awaitClearWebLoginCookies]` — 認証用 WebView の `CookieManager` 消去要求を直列化し、消去中の再要求は前消去完了後に再実行してから完了通知するヘルパー。

## Invariants
- `SafeLogConfig.isDebugBuild == false`（Release ビルド）時は `safeLogD` を抑止し、`safeLogW` / `safeLogE` は生 `Throwable` や例外メッセージ全文を渡さず「サニタイズ済み要約 + `[例外クラス名]`」のみ出力する。
- `[NetworkHelper.kt:NetworkHelper.isWifiConnected]` はシステムサービス未取得時に例外を投げず `false` を返す。

## Side Effects
- `[SafeLog.kt]` は設定された `logSink`（既定 `android.util.Log`）へ出力する。
- `[WebLoginCookies.kt:clearWebLoginCookies]` は `CookieManager.removeAllCookies` と `flush()` を直列実行する。開始失敗時も待機中コールバックを解放して復旧する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
