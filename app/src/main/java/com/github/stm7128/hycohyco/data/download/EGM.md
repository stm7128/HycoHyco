# download

## Overview
Domand HLS ストリームの解析・AES-128-CBC 復号・fMP4 結合とローカル `EXT-X-BYTERANGE` VOD プレイリスト生成、コメント JSON およびサムネイルの保存、ならびに Foreground Service によるキュー実行・進捗通知を統合管理するオフラインダウンロードパッケージ。

## Interface
- `[OfflineDownloadManager.kt:OfflineDownloadManager]` は `allDownloads: Flow<List<DownloadedVideoItem>>`、`recoverInterruptedDownloadsAsync()`, `recoverInterruptedDownloads()`, `suspend enqueueDownload(): DownloadEnqueueResult`、`enqueueBatch()`、`cancelDownload()`、`deleteDownload()`、`isDownloaded()`、`getDownload()`、`getDownloadFlow()`、`getTotalSizeBytes()` を提供する。
- `[OfflineDownloadRecovery.kt:resolveStartupDownloadRecoveryPlan]`, `[OfflineDownloadRecovery.kt:verifySessionForDownload]` が起動時 DL 復旧計画および DL 実行直前アカウント照合を担う。
- `[OfflineBatchEnqueueHelper.kt:filterEnqueueableVideos]`, `[OfflineBatchEnqueueHelper.kt:BatchEnqueueAccumulator]` が対象を選別し、`AlreadyRegistered` をスキップ・削除中や開始失敗等を失敗件数へ集計する。`[OfflineDownloadQueueSync.kt:readQueuedDownloadTasks]` は DB から待機項目を読み、`[OfflineDownloadQueueSync.kt:OfflineDownloadQueueSyncNotifier]` と `[OfflineDownloadQueueSync.kt:appendUnqueued]` が一意な `syncRequestId` 単位のキュー反映通知と重複除外を行う。
- `[OfflineDownloadService.kt:OfflineDownloadService]`: Foreground Service として `startDownload()` で保存を開始し、`cancelDownload()` をプロセス内で処理する。
- `[OfflineDownloadOperations.kt:OfflineDownloadOperations]`: 対象 ID の実行中ジョブ、後始末の完了、削除待ちを管理する。
- `[OfflineDownloader.kt:OfflineDownloader]`: `DownloadResult`, `downloadVideo()`, `getDownloadDir()`, `deleteDownloadedFiles()` を提供する。
- `[OfflineDownloadHttp.kt:OfflineDownloadHttp]`: HLS とサムネイル取得先を検証し、保存専用クライアントで取得する。
- `[HlsPlaylistParser.kt:HlsPlaylistParser]`: `EncryptionKeyInfo`, `StreamInfo`, `SegmentItem`, `MediaSegments`, `parseMasterStreams()`, `parseMasterPlaylist()`, `parseMediaPlaylist()`, `resolveUrl()` を提供する。
- `[HlsSegmentDecryptor.kt:HlsSegmentDecryptor]`: `decrypt()`, `parseIvHex()`, `createSequenceIv()` を提供する。
- `[LocalHlsPlaylistGenerator.kt:LocalHlsPlaylistGenerator]`: `ByteRangeSegment`, `generateMediaPlaylist()`, `generateMasterPlaylist()` を提供する。

## Invariants
- `[HlsPlaylistParser.kt:parseMasterStreams]`: 映像ストリームは解像度に `"720"` を含むものを優先し、該当なしの場合は最大 `bandwidth` のストリームを選択する。
- `[HlsSegmentDecryptor.kt:decrypt]`, `[HlsSegmentDecryptor.kt:createSequenceIv]`: `"AES/CBC/PKCS7Padding"` で復号し、`IV` 未指定時は RFC 8216 準拠で上位 8 バイト `0`・下位 8 バイト Big-Endian シーケンス番号の 16 バイト IV を生成する。
- `[OfflineDownloader.kt:downloadAndDecryptStream]`: 初期化セグメント（`initSegmentUrl`）は平文のまま先頭へ書き込み、各メディアセグメントの復号後バイト長とオフセットを記録して `[LocalHlsPlaylistGenerator.kt:generateMediaPlaylist]` で `EXT-X-BYTERANGE` 形式 VOD プレイリストを作成する。
- `[OfflineDownloadHttp.kt:OfflineDownloadHttp]`: HLS 参照を解決した後、各リクエストの URL を公式ドメインの HTTPS に限定する。自動リダイレクトを無効化し、プレイリスト 2 MiB、画像 8 MiB、初期化・メディアセグメント各 64 MiB を上限とする。AES-128 鍵は実データが 16 バイトのときだけ受理する。
- `[OfflineDownloadService.kt:OfflineDownloadService]`: メインスレッドでキューと実行中の操作を管理し、保存・DB 書き込み・ファイル削除を IO スレッドで行う。実行直前に最新の予約状態と保存種別を DB から取得する。待機中の中止は予約を失敗状態にする。
- `[OfflineDownloadManager.kt:recoverInterruptedDownloads]` は `HycoHycoApp.onCreate` からのバックグラウンド起動時（新規予約 0 件含む）および予約直前に `stateMutex` 下で一度だけ実行される。途中ファイル削除や DB 更新で `IOException` / `RuntimeException` が起きても `CancellationException` 以外を項目単位で `safeLogW` 記録して後続項目の復旧を継続する。`COMPLETED` を維持、`DOWNLOADING` は途中ファイル削除＋`FAILED` 化、同一アカウントの `QUEUED`（`GUEST` 一致含む）のみ再投入して `syncMutex` 直列化下（かつ複数待機を競合キャンセルしない `[OfflineDownloadQueueSync.kt:OfflineDownloadQueueSyncNotifier]`）でキュー反映を確認し、異アカウントおよび `UNKNOWN` は `FAILED` へ移行する。
- `[OfflineDownloader.kt:downloadVideo]` は通信前に `resolveVerifiedDownloadCookie` で `ownerAccountKey` と現在セッションの一致を検証し、不一致・`UNKNOWN` 時は `DownloadAccountMismatchException` で通信前に中断する。開始時は既存一時ディレクトリを初期化し、残骸混入を防ぐ。
- `[OfflineDownloadService.kt:OfflineProgressThrottle]` は保存項目ごとに初期値 0% から始め、増加した進捗を、前回の反映から 500 ms 以上経過、5 ポイント以上の増加、初回の 100% 到達のいずれかで DB と通知に反映する。時刻は `SystemClock.elapsedRealtime()` を使う。
- `[OfflineDownloadOperations.kt:OfflineDownloadOperations]`: 削除の開始後は同じ動画の再予約を拒否し、開始済みの予約書き込みと実行中の保存・後始末が完了してからファイルと DB を削除する。
- `[OfflineDownloader.kt:getDownloadDir]`: 英数字・アンダースコア・ハイフン 1〜32 文字の ID を許可し、正規化後も基準ディレクトリ直下の同じ ID に解決されることを確認する。コメント・サムネイル取得のキャンセルは呼び出し側へ伝播する。
- `[OfflineDownloadQueueSync.kt:runOfflineDownloadTask]`: 項目の例外を `supervisorScope` 内で回収する。失敗時は不完全なファイルの削除、`DownloadStatus.FAILED` の記録、失敗通知を試みて次の予約へ進む。利用者による中止は失敗通知を出さず、サービス停止によるキャンセルは実行中の項目を後始末してから伝播する。
- **一括保存**: ショート、重複、保存済み・進行中を除く。各予約へ一意な `reservationId` を付与して DB 予約を終えてから `ACTION_SYNC_QUEUED` を一回送る。開始できない場合・同期未確認時は `updateStatusIfCurrent(..., expectedReservationId)` で同一予約かつ `QUEUED` の場合のみ `FAILED` に遷移させ、削除後の再予約や既に `DOWNLOADING` / `COMPLETED` へ進んだ項目を上書き・誤集計しない。

## Side Effects
- `[OfflineDownloader.kt:downloadVideo]`: Watch / Domand HLS / セグメント / 暗号鍵 / コメント / サムネイル各 URL へ HTTP 通信を行い、`getDownloadDir(videoId)`（`getExternalFilesDir("downloads")/{videoId}` または `filesDir/downloads/{videoId}`）配下に `video.mp4`, `audio.m4a`, `video.m3u8`, `audio.m3u8`, `master.m3u8`, `comments.json`, `thumbnail.jpg` を保存する。
- `[OfflineDownloadService.kt:OfflineDownloadService]`: `FOREGROUND_SERVICE_TYPE_DATA_SYNC` で Foreground Service を実行し、`NotificationManager` に進捗・完了・失敗通知を発行して DB 進捗を更新する。
- `[OfflineDownloadManager.kt:deleteDownload]`, `[OfflineDownloader.kt:deleteDownloadedFiles]`: 対象動画ディレクトリを再帰削除し、`DownloadRepository` 経由で DB レコードを削除する。

## Verification
- Run: `./gradlew assembleDebug`
