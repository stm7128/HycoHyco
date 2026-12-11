# Batch M64-3 再生描画とオフライン保存の負荷軽減

## 責務と概要

監査 `Q-01` の弾幕描画と `Q-02` のオフライン保存を対象とする。フレームごとの補間位置は描画時に参照し、保存予約と進捗更新によるメインスレッドや SQLite への負荷を抑える。

## 作業ステップと関連ファイル

1. `DanmakuCanvas.kt` を `positionProvider` へ切り替え、`VideoPlayerSurface.kt`、`FloatingMiniPlayer.kt`、`ShortsPagerScreen.kt`、`ShortPageContent.kt` の呼び出しを同期する。`ShortsOverlayControls.kt` と `ShortsControlComponents.kt` でシークバーの滑らかな描画を維持し、`ShortsDialogsAndSheets.kt` の共有にはプレイヤーが通知する実位置を使う。コンパイルを確認してコミットする。
2. `LibraryViewModel.kt` は保存完了項目の容量を監視中の一覧から集計する。`OfflineDownloadManager.kt` は単体予約を中断関数とし、予約の成否を呼び出し側へ返す。`PlayerViewModel.kt`、`PlayerPlaybackControls.kt`、`MainShellVideoActionHost.kt`、`ShortsInteractionOperations.kt` の呼び出しに必要なコルーチン起動と結果の受け渡しを行う。
3. `OfflineDownloadService.kt` 内の `OfflineProgressThrottle` で、単調時計による進捗の間引きを行う。`OfflineProgressThrottleTest.kt` で判定の境界を確認する。契約文書を同期し、必須ゲートを実行してコミットする。

## データフローと状態遷移

- 再生中は画面のフレームクロックが位置を更新し、弾幕とショートのシークバーが `Canvas` 内で取得する。一時停止中は観測した実位置を描画へ渡し、シークを反映する。
- ライブラリは保存一覧と同じスナップショットから完了済みの映像・音声とコメントのバイト数を合算する。
- 単体保存は `Dispatchers.IO` で予約を書き込んだ後に保存サービスを起動する。既存の重複防止を利用し、起動に失敗した場合は待機中の予約に失敗を記録する。
- 進捗が増加し、前回の反映から 500 ms 以上経過した場合、5 ポイント以上進んだ場合、または初めて 100% に達した場合に、DB と通知に同じ値を反映する。保存サービスが完了状態とファイル情報を続けて記録する。

## 注意点と検証

- `P2-4` の一時停止中のシークとショートのページ切り替えを考慮する。共有の時刻表示と URL は秒単位で生成する。
- `MainShellScreen` の約 200 ms ごとの再生状態購読と `PlayerUiState` の構造変更（`Q-03`）は残課題とする。

## 検証結果

- Windows PowerShell で `:app:assembleDebug`、`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:compileDebugAndroidTestKotlin` が成功した。JVM 単体テストは 176 件で失敗・スキップともに 0 件。
- デザインシステム隔離は Stage 4 で違反 0 件。Kotlin は 399 ファイルで 300 行超過 0 件。
- 一時停止中のシーク追従と再生中の負荷について、端末での確認は未実施。
