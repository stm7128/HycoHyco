# M65 Android 17 (`targetSdk = 37`) 移行前チェックリスト & 比較基準メモ

作成日: 2026-12-13  
比較基準: `v1.5.2` (`0d85651`, `compileSdk = 37.1`, `targetSdk = 36`, `minSdk = 26`)

---

## 1. 移行前提と順序

Android 17 (`targetSdk = 37`) では、バックグラウンド音声再生の保護（WIU 能力を持つ Foreground Service 要件）および Widget RemoteViews のメモリ上限厳格化などが強制される。  
そのため、`targetSdk = 37` への変更（Batch M65-1b）に先立ち、Batch M65-2a / 2b で再生サービス起動・ウィジェット状態配信・音声再開経路を整備してから引き上げを確定する。

---

## 2. 項目別 事前チェック結果（`targetSdk = 36` 時点の実コード照合）

| 項目 | 現行コードの状況（`targetSdk = 36`） | リスク・対応方針 | 実機検証ポイント |
| :--- | :--- | :--- | :--- |
| **Background audio hardening** | `HycoPlaybackService`（`MediaSessionService` / `foregroundServiceType="mediaPlayback"`）を利用しているが、`startService()` 呼び出しが `NicoPlaybackManager.kt` と `PlayerViewModel.kt` に分散し失敗を握りつぶしている。ウィジェット操作は `NicoPlaybackManager` を直接叩く構造。 | **高（M65-2a/2b で対応）**: サービス起動窓口を `player/` へ集約し、ウィジェットからの再開を `MediaController` → `MediaSessionService` 経由優先へ変更する（約 10 分の一時停止による FGS 解除後の WIU 再開を含む）。 | ウィジェット一時停止から 10 分以上経過後の再開、画面消灯中のキュー自動遷移で実音声が出ること |
| **Widget Bitmap メモリ上限** | `HycoPlayerWidget` は現在 `R.mipmap.ic_launcher`（`<adaptive-icon>`）とシステムアイコン `ImageProvider` のみ使用し、動的 `Bitmap` 生成なし。`onCompositionError` フォールバック実装済み。 | **中（M65-2b で対応）**: `<adaptive-icon>` 参照を軽量な Vector Drawable（`ic_hyco_widget_icon`）へ置換し、引き続き `Bitmap` 生成を避けて上限内に収める。 | HyperOS 4 上でウィジェット配置・リサイズ・更新がエラーなく描画されること |
| **大画面（`sw >= 600dp`）向き固定無視** | `AndroidManifest.xml` に `android:resizeableActivity="false"` や `screenOrientation` 固定はなく、opt-out 属性も未使用。2 ペイン対応・`configChanges` 設定済み。全画面時のみ `MainShellOverlayHelpers.kt` で `SENSOR_LANDSCAPE` を要求。 | **低（M65-1b で確認）**: Android 17 では大画面での `requestedOrientation` が無視されても全画面レイアウト・2 ペイン表示が破綻しない前提。 | タブレット / 折りたたみ展開時の横・縦全画面表示と PiP 復帰 |
| **BAL（Background Activity Launch）強化** | 通知タップ (`HycoPlaybackService`) とウィジェット（`actionStartActivity<MainActivity>`）は `PendingIntent` 経由。APK 更新はフォアグラウンド UI からインストーラーを起動。 | **低**: サービス／BroadcastReceiver からの直接 `startActivity` トランポリンは未実施。 | 通知・ウィジェットタップからのアプリ復帰、APK インストール起動 |
| **CT デフォルト有効化 / ECH** | Ktor + OkHttp、Media3 `DefaultHttpDataSource`、認証用 WebView、GitHub API 更新チェックを使用。 | **低〜中**: Android 17 環境での実通信確認が必要。 | 動画・HLS 再生、コメント取得、WebView ログイン・2FA、アプリ内更新確認 |
| **Safer Native DCL / `static final` 制限 / `MessageQueue`** | `System.load()` による動的ライブラリロードや `static final` リフレクション、`MessageQueue` 内部リフレクションは自前コードに存在しない。 | **低**: サードパーティ依存ライブラリ（Media3 / Ktor / Glance / Miuix / Shevery）も含め Release（R8 有効）実機で検証。 | Debug / Release 両ビルドでの起動・長時間再生・キュー操作 |
| **ローカルネットワーク権限 (`ACCESS_LOCAL_NETWORK`)** | 公開 HTTPS 通信と Binder IPC（Shizuku / Shevery）のみ使用しており、LAN 探索通信は行っていない。 | **対象外**: 追加権限宣言は不要。 | 通常通信および Shizuku / Shevery 連携が正常動作すること |
| **Deep Link / Predictive Back** | `MainActivity` は `launchMode="singleTop"` かつ `enableOnBackInvokedCallback="true"` 宣言済み。 | **低**: 既存挙動を維持。 | `singleTop` 新規起動・再利用・PiP 中の Deep Link 受信 |

---

## 3. 検証ゲート基準（Android 17 移行時）

Batch M65-1a 以降、各バッチ完了時に Debug 4 タスクだけでなく `:app:assembleRelease`・`:app:lintRelease` もゲートへ含め、R8 有効状態での安全性を確認する。

- **M65-1b 反映済み**: `app/build.gradle.kts` を `targetSdk = 37` へ引き上げ、役目を終えた `app/lint.xml`（`OldTargetApi` 抑止）を削除済み。Android 17 環境での実機動作は第 2 節の実機検証ポイントで確認する。
