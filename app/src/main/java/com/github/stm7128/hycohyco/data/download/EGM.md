# download

## Overview
Domand HLS ストリームの解析・AES-128-CBC 復号・fMP4 結合とローカル `EXT-X-BYTERANGE` VOD プレイリスト生成、コメント JSON およびサムネイルの保存、ならびに Foreground Service によるキュー実行・進捗通知を統合管理するオフラインダウンロードパッケージ。

## Interface
- `[OfflineDownloadManager.kt:OfflineDownloadManager]`: `allDownloads: Flow<List<DownloadedVideoItem>>`, `enqueueDownload()`, `enqueueBatch()`, `cancelDownload()`, `deleteDownload()`, `isDownloaded()`, `getDownload()`, `getDownloadFlow()`, `getTotalSizeBytes()` を提供する。
- `[OfflineBatchEnqueueHelper.kt:filterEnqueueableVideos]` が対象を選別する。`[OfflineDownloadQueueSync.kt:readQueuedDownloadTasks]` は DB から待機項目を読み、`[OfflineDownloadQueueSync.kt:appendUnqueued]` が実行中と待機中の重複を除いて追加する。
- `[OfflineDownloadService.kt:OfflineDownloadService]`: `Service` 継承の Foreground Service。`startDownload()`, `cancelDownload()` と定数（`CHANNEL_ID`, `NOTIFICATION_ID`, `ACTION_START_DOWNLOAD`, `ACTION_CANCEL_DOWNLOAD`, `EXTRA_VIDEO_ID`, `EXTRA_TITLE`, `EXTRA_DOWNLOAD_TYPE`）を提供する。
- `[OfflineDownloader.kt:OfflineDownloader]`: `DownloadResult`, `downloadVideo()`, `getDownloadDir()`, `deleteDownloadedFiles()` を提供する。
- `[HlsPlaylistParser.kt:HlsPlaylistParser]`: `EncryptionKeyInfo`, `StreamInfo`, `SegmentItem`, `MediaSegments`, `parseMasterStreams()`, `parseMasterPlaylist()`, `parseMediaPlaylist()`, `resolveUrl()` を提供する。
- `[HlsSegmentDecryptor.kt:HlsSegmentDecryptor]`: `decrypt()`, `parseIvHex()`, `createSequenceIv()` を提供する。
- `[LocalHlsPlaylistGenerator.kt:LocalHlsPlaylistGenerator]`: `ByteRangeSegment`, `generateMediaPlaylist()`, `generateMasterPlaylist()` を提供する。

## Invariants
- `[HlsPlaylistParser.kt:parseMasterStreams]`: 映像ストリームは解像度に `"720"` を含むものを優先し、該当なしの場合は最大 `bandwidth` のストリームを選択する。
- `[HlsSegmentDecryptor.kt:decrypt]`, `[HlsSegmentDecryptor.kt:createSequenceIv]`: `"AES/CBC/PKCS7Padding"` で復号し、`IV` 未指定時は RFC 8216 準拠で上位 8 バイト `0`・下位 8 バイト Big-Endian シーケンス番号の 16 バイト IV を生成する。
- `[OfflineDownloader.kt:downloadAndDecryptStream]`: 初期化セグメント（`initSegmentUrl`）は平文のまま先頭へ書き込み、各メディアセグメントの復号後バイト長とオフセットを記録して `[LocalHlsPlaylistGenerator.kt:generateMediaPlaylist]` で `EXT-X-BYTERANGE` 形式 VOD プレイリストを作成する。
- `[OfflineDownloadService.kt:OfflineDownloadService]`: メインスレッドで予約と実行中の項目を管理し、保存・DB 書き込み・ファイル削除を IO スレッドで行う。待機中に中止された項目は保存を始めずに失敗状態を記録する。
- `[OfflineDownloadQueueSync.kt:runOfflineDownloadTask]`: 項目の例外を `supervisorScope` 内で回収する。失敗時は不完全なファイルの削除、`DownloadStatus.FAILED` の記録、失敗通知を試みて次の予約へ進む。利用者による中止は失敗通知を出さず、サービス停止によるキャンセルは実行中の項目を後始末してから伝播する。
- **一括保存**: ショート、重複、保存済み・進行中を除く。DB 予約を終えてから `ACTION_SYNC_QUEUED` を一回送る。開始できない場合は予約した待機項目に失敗を記録して再試行できるようにする。

## Side Effects
- `[OfflineDownloader.kt:downloadVideo]`: Watch / Domand HLS / セグメント / 暗号鍵 / コメント / サムネイル各 URL へ HTTP 通信を行い、`getDownloadDir(videoId)`（`getExternalFilesDir("downloads")/{videoId}` または `filesDir/downloads/{videoId}`）配下に `video.mp4`, `audio.m4a`, `video.m3u8`, `audio.m3u8`, `master.m3u8`, `comments.json`, `thumbnail.jpg` を保存する。
- `[OfflineDownloadService.kt:OfflineDownloadService]`: `FOREGROUND_SERVICE_TYPE_DATA_SYNC` で Foreground Service を実行し、`NotificationManager` に進捗・完了・失敗通知を発行して DB 進捗を更新する。
- `[OfflineDownloadManager.kt:deleteDownload]`, `[OfflineDownloader.kt:deleteDownloadedFiles]`: 対象動画ディレクトリを再帰削除し、`DownloadRepository` 経由で DB レコードを削除する。

## Verification
- Run: `./gradlew assembleDebug`
