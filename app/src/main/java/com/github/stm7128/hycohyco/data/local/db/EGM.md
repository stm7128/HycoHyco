# db

## Overview
ローカル SQLite データベース（`hycohyco_library.db`）のスキーマ定義、バージョンマイグレーション、CRUD 操作、バックアップ復元用一括インポート、およびオフラインダウンロード管理 DAO を提供するパッケージ。

## Interface
- `[DownloadDao.kt:DownloadDao]`: オフラインダウンロードテーブル (`downloaded_videos`) の DAO。`observeChanges()`, `reserve(): DownloadEnqueueResult`, `updateProgress()`, `updateProgressIfCurrent()`, `updateStatus()`, `updateStatusIfCurrent()`, `updateStatusIfLegacyEmptyReservation()`, `assignReservationIdIfEmpty()`, `markCompleted()`, `markCompletedIfCurrent()`, `getDownload()`, `getAllDownloads()`, `delete()`, `deleteIfCurrent()`, `getTotalSizeBytes()` および `Companion.createTable()` を提供する。
- `[DownloadDaoSchema.kt:createDownloadTable]`, `[DownloadDaoSchema.kt:buildReserveDownloadValues]`, `[DownloadDaoSchema.kt:toDownloadedVideoItem]`: `downloaded_videos` のスキーマ SQL・`ContentValues`・`Cursor` マッパーを提供する。
- `[HycoDatabaseHelper.kt:HycoDatabaseHelper]`: `SQLiteOpenHelper` 継承クラス（テスト隔離用任意 `databaseName` 指定可）。視聴履歴 CRUD（`insertOrUpdateWatchProgress`, `getLastPosition`, `getAllWatchHistory`, `deleteWatchHistory`, `clearWatchHistory`）、ローカルプレイリスト CRUD（`insertPlaylist`, `getAllPlaylists`, `deletePlaylist`, `insertPlaylistItem`, `deletePlaylistItem`, `getPlaylistVideos`）、検索履歴 CRUD（`insertOrUpdateSearch`, `togglePinSearch`, `setSearchPinned`, `getAllSearchHistory`, `deleteSearch`, `clearSearchHistory`）を提供する。
- `[HycoDatabaseCodecs.kt:addMissingColumns]`, `[HycoDatabaseCodecs.kt:WatchHistoryCursorColumns]`, `[HycoDatabaseCodecs.kt:PlaylistItemCursorColumns]`, `toContentValues()`: `watch_history` / `playlist_items` の `Cursor` 変換・`ContentValues` 構築および API 26 互換の不足カラム追加ヘルパーを集約する。
- `[HycoDatabaseMigrations.kt:HycoDatabaseMigrations]`: テーブル名定数および `onCreate()`, `onUpgrade()` によるスキーマ定義・マイグレーションを提供する。
- `[HycoDatabasePlaylistOps.kt:appendOrUpdatePlaylistItem]`: プレイリスト追加時の `MAX(order_index) + 1` 採番と挿入を単一 SQLite トランザクションで実行する（既存項目再追加時は既存順序を保持）。
- `[HycoDatabaseBatchImporter.kt:importLibraryBackup]` はプレイリスト・収録動画・視聴履歴・検索履歴・再生統計をまとめて復元する。
- `[PlaybackStatsDao.kt:PlaybackStatsDao]`: 時間帯別・動画別視聴統計テーブル (`playback_stats_daily`) の DAO。`addDeltas()`, `getTotalsByPeriod()`, `getDailyHourSummariesByPeriod()`, `getDateRange()`, `getFirstWatchedDates()`, `getAllForBackup()`, `deleteByVideoIds()`, `clearAll()` および `Companion.createTable()` を提供する（削除時は `playback_stats_video_meta` も連動削除）。
- `[PlaybackStatsVideoMetaDao.kt:PlaybackStatsVideoMetaDao]`: 動画メタデータテーブル (`playback_stats_video_meta`) の DAO。API 26 互換の非破壊 upsert（既存非空値を空/0 で上書きしない）、一括取得、バックアップ取得、削除を提供する。

## Invariants
- `[HycoDatabaseHelper.kt:HycoDatabaseHelper.DATABASE_VERSION]`: `DATABASE_VERSION` は `10` で管理され、`onCreate`/`onUpgrade` は `[HycoDatabaseMigrations.kt:HycoDatabaseMigrations]` に委譲する（v6 で `downloaded_videos.owner_account_key`、v7 で `downloaded_videos.reservation_id`、v8 で視聴履歴同期用 3 テーブルと `watch_history.content_type`、v9 で `playback_stats_daily`、v10 で `playback_stats_daily.watch_hour` 主キー拡張と `playback_stats_video_meta` を追加）。
- `[HycoDatabaseHelper.kt:onConfigure]` で WAL と外部キー検査を有効化する。`[HycoDatabaseMigrations.kt:onUpgrade]` は未追加のカラムだけを追加し、SQL エラーを `SQLiteOpenHelper` へ伝播させて移行をロールバックする。
- `[HycoDatabasePlaylistExtensions.kt:renamePlaylist]` と `[HycoDatabasePlaylistExtensions.kt:reorderPlaylistItems]` は改名・手動順と更新日時をトランザクションで保存する。順序確定中に追加された動画は末尾へ残す。
- `[HycoDatabaseHelper.kt:insertOrUpdateWatchProgress]`: 引数の `viewCounter`, `commentCounter`, `likeCounter`, `mylistCounter` がすべて `0` の場合、同じトランザクションで既存レコードのカウンター値を読み出し、引き継いで保存する。
- `[HycoDatabasePlaylistOps.kt:appendOrUpdatePlaylistItem]`: 同一トランザクション内で既存行の有無と最大 `order_index` を参照して連番を確定し、並行追加による順序衝突を防ぐ。
- `[HycoDatabaseHelper.kt:insertPlaylistItem]` は項目の保存とプレイリストの更新日時変更をまとめる。`[HycoDatabaseHelper.kt:insertOrUpdateSearch]` と `[HycoDatabaseHelper.kt:togglePinSearch]` は現在のピン状態を参照して同じトランザクション内で更新する。
- `[HycoDatabaseHelper.kt:getAllSearchHistory]` は画面向けに最大 30 件を返す。`[HycoDatabaseHelper.kt:getAllSearchHistoryForBackup]` は書き出し用に全件を返す。どちらも `is_pinned DESC, searched_at DESC` で並べる。
- `[HycoDatabaseHelper.kt:clearSearchHistory]`: `is_pinned = 0` のレコードのみを削除し、ピン留め済み検索履歴を保持する。
- `[HycoDatabaseBatchImporter.kt:importLibraryBackup]` は `videoId` や `keyword` が空白の項目を除外し、一つの SQLite トランザクションで書き込む。視聴履歴復元時は既存重複 `video_id` の非 `UNKNOWN` な `content_type` と既存カウンターを保護する。ID 省略の旧プレイリストには `"legacy-pl-"` 接頭辞付きのタイトル・`createdAt`・全動画 ID 列 SHA-256 決定 ID（重複時は `-2` 等サフィックス）を割り当て、マージ時はバックアップ側順序の末尾へ既存ローカル固有動画を相対順のまま結合して `order_index` を `0..N-1` に正規化し 2 回復元時のべき等性を保つ。再生統計は API 26 互換のため `ON CONFLICT DO UPDATE` を使わず、`INSERT OR IGNORE` と `MAX(watch_duration_ms, ?)` / `MAX(play_count, ?)` の `UPDATE` でべき等に統合する。途中で失敗するとこの呼び出しの SQLite 変更をすべて取り消す。
- `[DownloadDao.kt:getTotalSizeBytes]`: `status = DownloadStatus.COMPLETED.name` のレコードのみを対象に `media_size_bytes + comments_size_bytes` を合算する。
- `[DownloadDao.kt:reserve]`: 行が未作成、または `FAILED` の場合のみ、同じ書き込みデータベースのトランザクションで予約する。変更通知は予約の確定後に発行する。`[DownloadDao.kt:updateStatusIfCurrent]`, `updateProgressIfCurrent()`, `markCompletedIfCurrent()` は `video_id`・状態・非空 `reservation_id` 一致時のみ原子的に更新し、空 ID や別予約への上書きを防ぐ。`[DownloadDao.kt:updateStatusIfLegacyEmptyReservation]` は `reservation_id = ''` の旧移行行のみを厳密一致で更新する。`[DownloadDao.kt:assignReservationIdIfEmpty]` は空 `reservation_id` の待機行へ一度だけ新規 UUID を設定する。

## Side Effects
- `[HycoDatabaseHelper.kt:HycoDatabaseHelper]`, `[HycoDatabaseMigrations.kt:HycoDatabaseMigrations]`: ローカル SQLite DB ファイル `hycohyco_library.db` へのテーブル作成・スキーマ変更・レコードの読み書き・削除を行う。
- `[DownloadDao.kt:DownloadDao]`: 書き込み・更新・削除操作のたびに `changeNotifier` (`MutableSharedFlow<Unit>`) へ `tryEmit(Unit)` で変更通知を発行する。

## Verification
- `[PlaybackStatsDao.kt:PlaybackStatsDao]`: SQLite 3.24 以降の `ON CONFLICT DO UPDATE` を使わず、`INSERT OR IGNORE` と加算 `UPDATE` を同一トランザクションで実行する。`watch_history` とは独立しておりアカウント ID は保持しない。
- `[WatchHistorySyncStateDao.kt:WatchHistorySyncStateDao]`・`[WatchHistorySyncDao.kt:WatchHistorySyncDao]`: SQLite 3.24 以降の `ON CONFLICT DO UPDATE` を使わず、`INSERT OR IGNORE` と `account_id` 条件付き `UPDATE` を同一トランザクションで実行して既存列を保持する（API 26 以降の旧 SQLite 互換）。`[WatchHistorySyncRecordCodec.kt:upsertImportedWatchHistoryRow]` 等が取り込み行の挿入・欠損補完・差分判定を担う。
- Run: `./gradlew assembleDebug`
