# util

## Overview
アプリ全体で共有するプラットフォーム補助・安全ログ出力・WebView Cookie 後始末ユーティリティを提供するパッケージ。

## Interface
- `[NetworkHelper.kt:NetworkHelper]` / `[NetworkHelper.kt:NetworkHelper.isWifiConnected]` — `ConnectivityManager` 経由で Wi-Fi / 有線 LAN 接続を判定する。
- `[SafeLog.kt:SafeLogConfig]` / `[SafeLog.kt:createAndroidLogSink]` / `[SafeLog.kt:safeLogD]` / `[SafeLog.kt:safeLogI]` / `[SafeLog.kt:safeLogW]` / `[SafeLog.kt:safeLogE]` — `SafeLogConfig.isDebugBuild` に応じてログ出力を制御し、`sanitizeLogText` で認証 Cookie（キー付き・クォート付き・生の `user_session_` 形式）・Bearer トークン・機密パラメータ（JSON の引用符付きキーを含む）・URL クエリをマスクする共通ログヘルパー。
- `[WebLoginCookies.kt:WebLoginCookieClearResult]` / `[WebLoginCookies.kt:WebLoginCookieClearQueue]` / `[WebLoginCookies.kt:executeCookieManagerClear]` / `[WebLoginCookies.kt:clearWebLoginCookies]` / `[WebLoginCookies.kt:awaitClearWebLoginCookies]` — 認証用 WebView の `CookieManager` 消去要求を直列化し、結果（`CLEARED` / `START_FAILED` / `COOKIES_REMAIN`）を通知するヘルパー。

## Invariants
- `SafeLogConfig.isDebugBuild == false`（Release ビルド）時は `safeLogD` を抑止し、`safeLogW` / `safeLogE` は「サニタイズ済み要約 + `[例外クラス名]`」のみ出力する。Debug ビルドでも未加工 `Throwable` を `logSink` や `android.util.Log` へ渡さず、原因例外 (`cause`)・`suppressed`・スタックトレースをマスクした文字列のみ出力する（循環参照ガード・深さ/文字数上限付き）。
- `[WebLoginCookies.kt:executeCookieManagerClear]` は Cookie が元から存在せず残留もない場合（`removed == false` でも `hasCookies() == false`）を `CLEARED` とし、開始失敗・残留・`flush()` / 確認失敗は非成功結果を返す。
- `[NetworkHelper.kt:NetworkHelper.isWifiConnected]` はシステムサービス未取得時に例外を投げず `false` を返す。

## Side Effects
- `[SafeLog.kt]` は設定された `logSink`（既定 `createAndroidLogSink()` → `android.util.Log` の 3 引数オーバーロード）へ出力する。
- `[WebLoginCookies.kt:clearWebLoginCookies]` は `CookieManager.removeAllCookies` と `flush()`・残留確認を直列実行する。開始失敗時も待機中コールバックへ `START_FAILED` を返して解放し復旧する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
