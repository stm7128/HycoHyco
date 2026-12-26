# download

関連する処理と回帰テストは [ダウンロード予約と復旧](../../../../../../../../../../doc/flows/downloads.md) を参照。

## Overview
Domand HLS ストリームの解析・AES-128-CBC 復号・fMP4 結合とローカル `EXT-X-BYTERANGE` VOD プレイリスト生成、コメント JSON およびサムネイルの保存、ならびに Foreground Service によるキュー実行・進捗通知を統合管理するオフラインダウンロードパッケージ。

## Interface
- `[OfflineDownloadManager.kt:OfflineDownloadManager]` は `allDownloads: Flow<List<DownloadedVideoItem>>`、`recoverInterruptedDownloadsAsync()`, `recoverInterruptedDownloads()`, `suspend enqueueDownload(): DownloadEnqueueResult`、`enqueueBatch()`、`cancelDownload()`、`deleteDownload()`、`suspend deleteDownloadTarget(): DownloadDeleteOutcome`、`suspend deleteDownloads(): BatchDownloadDeleteResult`、`isDownloaded()`、`getDownload()`、`getDownloadFlow()`、`getTotalSizeBytes()` を提供する。
- `[OfflineDownloadBatchDelete.kt:deleteSingleDownloadTarget]`, `[OfflineDownloadBatchDelete.kt:deleteDownloadTargetsBatch]` が予約識別子一致を検証した単体／一括削除調停と結果集計を担う。
- `[OfflineDownloadRecovery.kt:resolveStartupDownloadRecoveryPlan]`, `[OfflineDownloadRecovery.kt:verifySessionForDownload]` が起動時 DL 復旧計画および DL 実行直前アカウント照合を担う。
- `[OfflineBatchEnqueueHelper.kt:filterEnqueueableVideos]`, `[OfflineBatchEnqueueHelper.kt:BatchEnqueueAccumulator]`, `[OfflineBatchEnqueueHelper.kt:BatchEnqueueAccountBinding]`, `[OfflineBatchEnqueueHelper.kt:executeBatchEnqueue]` が対象を選別し、クラウド由来の所有者キー・世代固定と予約直前照合、未試行件数の分離集計、`AlreadyRegistered` をスキップ・削除中や開始失敗等を失敗件数へ集計する。`[OfflineDownloadQueueSync.kt:readQueuedDownloadTasks]` は非空 `reservationId` の待機項目を読み、`[OfflineDownloadQueueSync.kt:DownloadReservationKey]`・`[OfflineDownloadQueueSync.kt:OfflineDownloadQueueSyncNotifier]`・`[OfflineDownloadQueueSync.kt:appendUnqueued]` が `(videoId, reservationId)` 単位の通知と重複除外を行う。
- `[OfflineDownloadSyncCoordinator.kt:confirmExpectedReservations]` が同期結果を `confirmed` / `failed` / `obsolete` の互いに素な 3 集合へ分類し、`[OfflineDownloadSyncCoordinator.kt:ServiceQueueSyncController]` が実行中タスクキー保持・2 フェーズ再読込・停止時 waiter 解放を制御する。
- `[OfflineDownloadService.kt:OfflineDownloadService]`: Foreground Service として `startDownload()` で保存を開始し、`cancelDownload()` をプロセス内で処理する。
- `[OfflineDownloadServiceNotifications.kt:OfflineProgressThrottle]`・通知ビルダー群・`[OfflineDownloadServiceNotifications.kt:executeReservedDownload]`・`[OfflineDownloadServiceNotifications.kt:recordReservedDownloadFailure]` が通知構築と予約一致に基づく実行・失敗記録を担当する。
- `[OfflineDownloadOperations.kt:OfflineDownloadOperations]`: 対象 ID の実行中ジョブ、後始末の完了、削除待ちを管理する。
- `[OfflineDownloader.kt:OfflineDownloader]`: `DownloadResult`, `downloadVideo()`, `getDownloadDir()`, `deleteDownloadedFiles()` を提供する。
- `[OfflineDownloadHttp.kt:OfflineDownloadHttp]`: HLS とサムネイル取得先を検証し、保存専用クライアントで取得する。
- `[HlsPlaylistParser.kt:HlsPlaylistParser]`: `EncryptionKeyInfo`, `StreamInfo`, `SegmentItem`, `MediaSegments`, `parseMasterStreams()`, `parseMasterPlaylist()`, `parseMediaPlaylist()`, `resolveUrl()` を提供する。
- `[HlsSegmentDecryptor.kt:HlsSegmentDecryptor]`: `decrypt()`, `parseIvHex()`, `createSequenceIv()` を提供する。
- `[LocalHlsPlaylistGenerator.kt:LocalHlsPlaylistGenerator]`: `ByteRangeSegment`, `generateMediaPlaylist()`, `generateMasterPlaylist()` を提供する。

## Invariants
- `[HlsPlaylistParser.kt:parseMasterStreams]`: 映像ストリームは解像度に `"720"` を含むものを優先し、該当なしの場合は最大 `bandwidth` のストリームを選択する。`[HlsPlaylistParser.kt:resolveUrl]` は OkHttp `HttpUrl.resolve` でルート相対パスや `../` を正規化し、同一スキーム・同一ホストの相対 URI が独自クエリを持たない場合のみ親プレイリストのクエリ（Domand 認証等）を引き継ぐ。
- `[HlsSegmentDecryptor.kt:decrypt]`, `[HlsSegmentDecryptor.kt:createSequenceIv]`: `"AES/CBC/PKCS7Padding"` で復号し、`IV` 未指定時は RFC 8216 準拠で上位 8 バイト `0`・下位 8 バイト Big-Endian シーケンス番号の 16 バイト IV を生成する。
- `[OfflineDownloader.kt:downloadAndDecryptStream]`: 初期化セグメント（`initSegmentUrl`）は平文のまま先頭へ書き込み、各メディアセグメントの復号後バイト長とオフセットを記録して `[LocalHlsPlaylistGenerator.kt:generateMediaPlaylist]` で `EXT-X-BYTERANGE` 形式 VOD プレイリストを作成する。
- `[OfflineDownloadHttp.kt:OfflineDownloadHttp]`: HLS 参照を解決した後、各リクエストの URL を公式ドメインの HTTPS に限定する。自動リダイレクトを無効化し、プレイリスト 2 MiB、画像 8 MiB、初期化・メディアセグメント各 64 MiB を上限とする。AES-128 鍵は実データが 16 バイトのときだけ受理する。
- `[OfflineDownloadService.kt:OfflineDownloadService]`: メインスレッドで `[OfflineDownloadSyncCoordinator.kt:ServiceQueueSyncController]` を介しキューと実行中の操作（2 フェーズ再読込・実行中キー含む同期・waiter 全解放）を管理し、保存・DB 書き込み・ファイル削除を IO スレッドで行う。実行・進捗・完了・失敗・通知のすべてを `reservationId` 完全一致の条件付き遷移に限定し、待機中の中止は予約を失敗状態にする。通常停止時は `onStartCommand` で保持した `lastStartId` に対する `stopSelfResult(startId)` が `true` のときだけ `stopForeground(STOP_FOREGROUND_REMOVE)` を行い、新規 `startForegroundService()` 到達済みのサービスを誤停止しない（`onTimeout` は強制停止）。
- `[OfflineDownloadManager.kt:recoverInterruptedDownloads]` は `HycoHycoApp.onCreate` からのバックグラウンド起動時（新規予約 0 件含む）および予約直前に `stateMutex` 下で一度だけ実行される。失敗遷移は `[OfflineDownloadRecovery.kt:applyStartupRecoveryFailActions]` により `offlineDownloadOperations.recover` の動画 ID 排他下で行われ、空予約 ID は `updateStatusIfLegacyEmptyReservation`、非空予約 ID は `updateStatusIfCurrent(..., expectedReservationId)` で厳密一致更新する（途中ファイル削除や DB 更新で例外が起きても項目単位で継続）。旧空 `reservationId` の `QUEUED` 行は `[OfflineDownloadRecovery.kt:prepareResumableTasksWithReservationIds]` で新規 UUID を採番して `resumableTasks` へ反映し、同一アカウントのみ `syncMutex` 直列化下で再同期する。
- `[OfflineDownloadManager.kt:enqueueBatch]` は `cancelledOrSupersededCount` と `unattemptedCount` を分離し、`videos.size == enqueuedCount + skippedCount + failedCount + cancelledOrSupersededCount + unattemptedCount` を保証する。また予約ループ内の `ensureActive()` で取消後の追加予約を止め、予約後〜`confirmQueueSync` 待機中の `CancellationException` 時は `confirmExpectedReservations` により既予約分を回収可能（`FAILED` 遷移、削除・差し替え済みは `OBSOLETE` 非干渉）にして再送出する。`isBatchBindingCurrent` は `accountBinding != null` かつ `AccountSessionTracker == null` の場合に `false` を返す。
- `[OfflineDownloadDownloader]` 記述の前に位置する既定処理:
- `[OfflineDownloader.kt:downloadVideo]` は通信前に `resolveVerifiedDownloadCookie` で `ownerAccountKey` と現在セッションの一致を検証し、不一致・`UNKNOWN` 時は `DownloadAccountMismatchException` で通信前に中断する。開始時は既存一時ディレクトリを初期化し、残骸混入を防ぐ。
- `[OfflineDownloader.kt:downloadVideo]` は保存先の初期化失敗を通信前にエラーにし、`[OfflineSegmentFetcher.kt:fetchOfflineSegmentWithRetry]` が HLS セグメントの 4xx を除く IOException を 400 ms 後に一度再試行する。コメント取得不能は `DownloadResult.commentsAvailable=false` で完了通知に反映し、メディア保存を維持する。セグメント復号では暗号化・復号後の配列を同時保持する。
- `[OfflineDownloadServiceNotifications.kt:OfflineProgressThrottle]` は保存項目ごとに初期値 0% から始め、増加した進捗を、前回の反映から 500 ms 以上経過、5 ポイント以上の増加、初回の 100% 到達（かつ `updateProgressIfCurrent` 成功時のみ通知更新）のいずれかで DB と通知に反映する。時刻は `SystemClock.elapsedRealtime()` を使う。
- `[OfflineDownloadOperations.kt:OfflineDownloadOperations]`: `running` / `reserving` / `deleting` 全マップの参照・更新を `reservationLock` 保護下へ統一し（ロック内で I/O・suspend を行わない）、`delete()` は 1. 削除中フラグ設定 → 2. 先行予約待機 → 3. `shouldProceedDelete`（予約識別子一致確認）→ 4. 一致時のみ Worker キャンセル待機 → 5. ファイル削除 → 6. 条件付き DB 削除 → 7. finally 解除の順序で `DownloadDeleteOutcome` を返す。
- `[OfflineDownloader.kt:getDownloadDir]`: 英数字・アンダースコア・ハイフン 1〜32 文字の ID を許可し、正規化後も基準ディレクトリ直下の同じ ID に解決されることを確認する。コメント・サムネイル取得のキャンセルは呼び出し側へ伝播する。
- `[OfflineDownloadQueueSync.kt:runOfflineDownloadTask]`: 項目の例外を `supervisorScope` 内で回収する。失敗時は不完全なファイルの削除、`DownloadStatus.FAILED` の記録、失敗通知を試みて次の予約へ進む。利用者による中止は失敗通知を出さず、サービス停止によるキャンセルは実行中の項目を後始末してから伝播する。
- **一括保存**: ショート、重複、保存済み・進行中を除く。各予約へ一意な `reservationId` を付与して DB 予約を終えてから `ACTION_SYNC_QUEUED` を一回送る。開始できない場合・同期未確認時は `updateStatusIfCurrent(..., expectedReservationId)` で同一予約かつ `QUEUED` の場合のみ `FAILED` に遷移させ、削除後の再予約や既に `DOWNLOADING` / `COMPLETED` へ進んだ項目を上書き・誤集計しない。

## Side Effects
- `[OfflineDownloader.kt:downloadVideo]`: Watch / Domand HLS / セグメント / 暗号鍵 / コメント / サムネイル各 URL へ HTTP 通信を行い、`getDownloadDir(videoId)`（`getExternalFilesDir("downloads")/{videoId}` または `filesDir/downloads/{videoId}`）配下に `video.mp4`, `audio.m4a`, `video.m3u8`, `audio.m3u8`, `master.m3u8`, `comments.json`, `thumbnail.jpg` を保存する。
- `[OfflineDownloadService.kt:OfflineDownloadService]`: `FOREGROUND_SERVICE_TYPE_DATA_SYNC` で Foreground Service を実行し、`NotificationManager` に進捗・完了・失敗通知を発行して DB 進捗を更新する。
- `[OfflineDownloadManager.kt:deleteDownload]`, `[OfflineDownloader.kt:deleteDownloadedFiles]`: 対象動画ディレクトリを再帰削除し、`DownloadRepository` 経由で DB レコードを削除する。

## Verification
- Run: `./gradlew assembleDebug`

セグメント取得は HTTP ステータス専用例外で 4xx を即時失敗とし、通信例外とその他の HTTP 失敗を一度だけ再試行する。キャンセルは再送出する。OfflineSegmentFetcherTest で検証する。
