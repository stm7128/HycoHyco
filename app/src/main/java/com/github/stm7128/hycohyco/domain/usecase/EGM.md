# domain.usecase

## Overview
保存済み動画の再生に必要なデータの解決と、クラウド視聴履歴の取り込み・同期ユースケースを提供する。

## Interface
- `[OfflinePlaybackResolver.kt:OfflinePlaybackData]` は映像・音声・再生リストのパス、再生時間、コメント、音声専用かどうかとコメント復元の成否を保持する。
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver]` の `resolve(videoId: String)` は再生可能なときに `OfflinePlaybackData` を返す。
- `[SyncWatchHistoryUseCase.kt:SyncWatchHistoryUseCase]` は `WatchHistorySyncRepository` を介して `progress: StateFlow<WatchHistorySyncProgress>`、`observeSyncState(accountId)`、`getSyncState(accountId)`、`execute(trigger, fullReimport, expectedSession)`、`cancel()`、`cancel(runId)` を公開する。

## Invariants
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver.resolve]` は `DownloadRepository` のレコードが `COMPLETED` で、保存先の親ディレクトリに空でない `video.mp4`、`audio.m4a`、`master.m3u8` のいずれかがあることを確認する。条件を満たさなければ `null` を返す。
- 音声専用の保存、または映像ファイルが存在しないか空の場合は `isAudioOnly=true` とする。
- `[SyncWatchHistoryUseCase.kt:SyncWatchHistoryUseCase]` は手動取り込み・起動時同期・定期同期のすべてで同一の `WatchHistorySyncRepository` 調停経路を使用する。

## Side Effects
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver.resolve]` は DB 照会、ファイル確認、コメント解析を `Dispatchers.IO` で行う。コメントの復元に失敗してもメディアは再生でき、`commentsAvailable=false` で呼び出し元へ伝える。
- `[SyncWatchHistoryUseCase.kt:SyncWatchHistoryUseCase]` は `WatchHistorySyncRepository` の同期実行・キャンセル・状態監視を委譲呼び出しする。

## Verification
- `OfflinePlaybackResolverTest` と `LocalCommentsLoadResultTest` で再生可否とコメントの復元結果を確認する。
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
