# Batch M64-3 再生描画とオフライン保存の負荷軽減

## 責務と概要

監査 `Q-01` の弾幕描画と `Q-02` のオフライン保存を対象とする。フレームごとの補間位置は描画時に参照し、保存予約と進捗更新によるメインスレッドや SQLite への負荷を抑える。

## 作業ステップと関連ファイル

1. `DanmakuCanvas.kt` を `positionProvider` へ切り替え、`VideoPlayerSurface.kt`、`FloatingMiniPlayer.kt`、`ShortsPagerScreen.kt`、`ShortPageContent.kt` の呼び出しを同期する。`ShortsOverlayControls.kt` と `ShortsControlComponents.kt` でシークバーの滑らかな描画を維持し、`ShortsDialogsAndSheets.kt` の共有にはプレイヤーが通知する実位置を使う。コンパイルを確認してコミットする。
2. `LibraryViewModel.kt` は保存完了項目の容量を監視中の一覧から集計する。`OfflineDownloadManager.kt` は単体予約を中断関数とし、予約の成否を呼び出し側へ返す。`PlayerViewModel.kt`、`PlayerPlaybackControls.kt`、`MainShellVideoActionHost.kt`、`ShortsInteractionOperations.kt` の呼び出しに必要なコルーチン起動と結果の受け渡しを行う。
3. `OfflineDownloadService.kt` と新設の `OfflineDownloadServiceHelper.kt` で、単調時計による進捗の間引きを行う。進捗判定の境界を JVM 単体テストで確認する。契約文書を同期し、必須ゲートを実行してコミットする。

## データフローと状態遷移

- 再生中は画面のフレームクロックが位置を更新し、弾幕とショートのシークバーが `Canvas` 内で取得する。一時停止中は観測した実位置を描画へ渡し、シークを反映する。
- ライブラリは保存一覧と同じスナップショットから完了済みの映像・音声とコメントのバイト数を合算する。
- 単体保存は `Dispatchers.IO` で予約を書き込んだ後に保存サービスを起動する。既存の重複防止を利用し、起動に失敗した場合は待機中の予約に失敗を記録する。
- 進捗は前回の反映から 500 ms 以上経過した場合、5 ポイント以上進んだ場合、または初回の 100% 到達で DB と通知に同じ値を反映する。進捗の確定とファイル情報の記録は従来通り保存サービスが行う。

## 注意点と検証

- `P2-4` の一時停止中のシークとショートのページ切り替えを考慮する。共有の時刻表示と URL は秒単位で生成する。
- `MainShellScreen` の約 200 ms ごとの再生状態購読と `PlayerUiState` の構造変更（`Q-03`）は残課題とする。
- `:app:assembleDebug`、`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:compileDebugAndroidTestKotlin`、デザインシステム隔離、Kotlin 300 行検査を実施する。
