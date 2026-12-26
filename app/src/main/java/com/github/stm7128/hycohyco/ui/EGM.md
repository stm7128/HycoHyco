# ui

## Overview
プレゼンテーション層のルートパッケージ。`MainActivity`、アプリ共有状態（`MainViewModel`, `ThemeUiState`）、PiP 状態提供 (`LocalIsInPipMode`)、およびテーマ・ナビゲーションシェル・各種一覧・検索・ライブラリ・通常プレイヤー・ショート・ユーザー/シリーズ詳細・設定・Glance ウィジェットの全 UI サブパッケージを統括する。

## Interface
- `[MainActivity.kt:LocalIsInPipMode]`: 現在の Picture-in-Picture モード状態を子 Composable へ供給する `staticCompositionLocalOf { false }`。
- `[MainActivity.kt:MainActivity]`: Edge-to-Edge 描画、再生・保存導線向けの機能別説明付き `POST_NOTIFICATIONS` 権限確認（`LocalNotificationPermissionRequester`）、`NicoUrlParser` を用いた Deep Link / `ACTION_SEND` 解析、`ThemeStartupGate` を介した初回読込エラー／初回テーマ選択／メインシェルの切替、API `< 31` `onUserLeaveHint` 経路と API 31+ `PipAutoEnterCoordinator`（`LocalPipSourceRectReporter` 供給）による自動 PiP 制御、PiP 終了時クリーンアップを担う `ComponentActivity`。
- `[ThemeStartupState.kt:ThemeUiState]`, `[ThemeStartupState.kt:FirstLaunchUiState]`: テーマ初期化状態（`Loading` / `LoadError` / `Success(settings, observationError, isRetryingObservation)`）、初回専用草稿・保存状態、固定日本語エラー文言・再試行上限/待機定数・安定継続リセット時間（`THEME_OBSERVATION_STABLE_RESET_MS`）。
- `[MainThemeObserver.kt:MainThemeObserver]`: `themeSettingsStrict` の世代管理付き監視、初回失敗時の `LoadError` 遷移、正常取得後失敗時の直近設定維持＋`IOException` 限定の有限自動再購読（3回・段階待機・安定期間経過後のリセット・`Error` 非捕捉）＋手動再試行、初回保存成功後の再確認競合保護を担う。
- `[MainViewModel.kt:MainViewModel]`: `uiState: StateFlow<ThemeUiState>`, `firstLaunchState: StateFlow<FirstLaunchUiState>`, `selectedTab: StateFlow<MainTab>`, `openedUserId`, `openedMylistId`, `openedSeriesId`, `gestureMode`, `showShortsBottomTab` と設定更新・`MainThemeObserver` 委譲・初回確定を管理する共有 `ViewModel`。
- `./common/EGM.md`: 共有 URL シート、`HycoAsyncImage`、画像ガード、権限・アプリ更新コントローラー、動画共通 UI 部品（`./common/video/EGM.md`）。
- `./designsystem/EGM.md`: デュアルデザインシステム（`HycoTheme`, `HycoDarkThemeScope`, `HycoColorScheme`, `./designsystem/components/EGM.md`）。
- `./home/EGM.md`: ホームフィード（おすすめ・ランキング・フォロー新着・ショート）。
- `./library/EGM.md`: 端末視聴履歴、ローカルプレイリスト、オフラインダウンロード（完了済み絞り込み・一括安全削除）、認証済みクラウドライブラリ・各種履歴。
- `./main/EGM.md`: メインシェル骨格（`MainShellScreen`）、トップバー、プレイヤー/ショート/補助オーバーレイホスト。
- `./player/EGM.md`: 通常・2 ペイン・全画面プレイヤー、キュー前後操作、フローティングミニプレイヤー、弾幕ヒートマップシークバー、コメント/設定/共有/プレイリスト追加シート。
- `./search/EGM.md`: 動画・タグ・ショート・ユーザー検索、詳細条件絞り込み、並び替え、直接遷移カード。
- `./series/EGM.md`: 単体シリーズ詳細シート `SeriesDetailSheet`。
- `./settings/EGM.md`: アカウント認証（一時 WebView / 手動 Cookie）、テーマ・再生・弾幕・NG・画質・バックアップ・ストレージ・アプリ更新設定。
- `./guide/EGM.md`: 初回画面と設定画面で共通利用するオフライン操作ガイド・操作アニメーション。
- `./setup/EGM.md`: 起動時の読込エラー表示・`ThemeStartupGate`・`FirstLaunchHost`・初回起動時の `FirstLaunchScreen` / `ThemeSetupScreen`。
- `./shorts/EGM.md`: 全画面縦スワイプ `VerticalPager` ショート視聴画面（`ShortsPagerScreen`, `ShortsViewModel`）。
- `./stats/EGM.md`: 視聴統計ダッシュボードシート・Canvas グラフ・全画面ダーク振り返りストーリー（`PlaybackStatsSheet`, `PlaybackStatsStoryOverlay`, `PlaybackStatsViewModel`）。
- `./user/EGM.md`: 投稿者詳細シート `UserDetailSheet`（投稿動画・シリーズ・公開マイリスト・フォロー関係タブ）。
- `./widget/EGM.md`: Jetpack Glance ホーム画面ウィジェット（`HycoPlayerWidget`, `HycoWidgetUpdater`, `HycoWidgetPlaybackAction`）。

## Invariants
- `[MainActivity.kt:MainActivity]`: API 31+ では `PipAutoEnterCoordinator`（`LocalPipSourceRectReporter` 供給）に OS 側の自動 PiP パラメータ同期を集約し、`onUserLeaveHint` 内の `PipHelper.enterPip` は `Build.VERSION.SDK_INT < Build.VERSION_CODES.S` に限定して二重発火を防ぐ。両経路とも共通の `PipHelper.shouldAutoEnterPip(...)` で発火可否を判定する。
- `[MainActivity.kt:MainActivity.onStop]`: 画面消灯中（`!(powerManager?.isInteractive ?: true)`）はバックグラウンド再生を維持し、画面点灯のまま PiP が閉じられた場合のみ `handlePipDismissed()`（`isPipDismissed` ガード付き）で停止処理を行う。
- `[MainActivity.kt:MainActivity.handleIncomingIntent]`: `resolveExternalNicoIntent` で `ACTION_VIEW`（URL 厳密検証のみ）と `ACTION_SEND`（共有文解析）を分離し、対応外入力は再生・履歴を変更せず無視する。`onCreate` では `savedInstanceState == null` 時のみ処理し再生成時の二重実行を防ぐ。通常再生とショート再生の排他を維持し、一方が開く前に他方を閉じる（`releaseShortsForStandardPlayback` / `playerViewModel.closePlayer()`）。通常動画の外部リンクでもショートタブの取得を取り消し、必要ならホームへ戻す。
- `[MainViewModel.kt:MainViewModel]` / `[MainThemeObserver.kt:MainThemeObserver]`: `themeRepository.themeSettingsStrict` を世代管理付きで監視し、初回読込失敗時は空設定を書き込まず `ThemeUiState.LoadError` へ遷移する。正常取得後の失敗では直近の `Success` 画面・完了済みフラグ・初回草稿を維持する。自動リトライ対象は一時的な `IOException` に限定し、`Error` は捕捉せず伝播させ、`CancellationException` は常に再送出する。正常値 1 件受信だけでは失敗回数を消さず、単調増加時刻で 30 秒以上（`THEME_OBSERVATION_STABLE_RESET_MS`）の安定継続後に次の障害が発生した場合のみ自動復旧回数をリセットする（上限 3 回・段階待機 500ms / 1500ms / 3000ms、常駐タイマー不使用）。非一時例外または上限到達時は `observationError` に固定文言を設定して手動再試行を案内し、手動再試行では新しい自動復旧サイクルを開始する。再試行連打による多重購読を防ぐ。`confirmFirstLaunch()` は永続値の反映（`isFirstLaunchCompleted == true`）を確認するまで遷移せず、保存成功後に監視が停止・失敗していた場合は1回分の復旧監視を保証し、再確認も失敗したときのみ `FIRST_LAUNCH_CONFIRM_ERROR_MESSAGE` で `isSaving` を解除する。
- `[MainViewModel.kt:MainViewModel.init]`: `showShortsBottomTab` が `false` になると `MainTab.SHORTS` 選択状態を自動的に `MainTab.HOME` へ戻す。
- `[MainViewModel.kt:openUserPage]` / `openMylist` / `openSeries`: 非正 ID（`<= 0L`）を無視する。

## Side Effects
- `[MainActivity.kt:MainActivity]`: `enableEdgeToEdge()`、機能導線時のみの `POST_NOTIFICATIONS`（API 33+）権限要求、PiP 棄却時の `HycoPlaybackService` 停止、および Picture-in-Picture パラメータ更新（`PipHelper` / `PipAutoEnterCoordinator`）を実行する。
- `[MainViewModel.kt:MainViewModel]`: `viewModelScope` 上で `ThemeRepository` および `PlayerPreferencesDataSource` へ設定変更を永続化する。

## Verification
- Run: `./gradlew :app:assembleDebug`
