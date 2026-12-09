# db

## Overview
ローカル SQLite データベース（`hycohyco_library.db`）のスキーマ定義、バージョンマイグレーション、CRUD 操作、バックアップ復元用一括インポート、およびオフラインダウンロード管理 DAO を提供するパッケージ。

## Interface
- `[DownloadDao.kt:DownloadDao]`: オフラインダウンロードテーブル (`downloaded_videos`) の DAO。`observeChanges()`, `insertOrUpdate()`, `updateProgress()`, `updateStatus()`, `markCompleted()`, `getDownload()`, `getAllDownloads()`, `delete()`, `getTotalSizeBytes()` および `Companion.createTable()` を提供する。
- `[HycoDatabaseHelper.kt:HycoDatabaseHelper]`: `SQLiteOpenHelper` 継承クラス（テスト隔離用任意 `databaseName` 指定可）。視聴履歴 CRUD（`insertOrUpdateWatchProgress`, `getLastPosition`, `getAllWatchHistory`, `deleteWatchHistory`, `clearWatchHistory`）、ローカルプレイリスト CRUD（`insertPlaylist`, `getAllPlaylists`, `deletePlaylist`, `insertPlaylistItem`, `deletePlaylistItem`, `getPlaylistVideos`）、検索履歴 CRUD（`insertOrUpdateSearch`, `togglePinSearch`, `setSearchPinned`, `getAllSearchHistory`, `deleteSearch`, `clearSearchHistory`）を提供する。
- `[HycoDatabaseMigrations.kt:HycoDatabaseMigrations]`: テーブル名定数および `onCreate()`, `onUpgrade()` によるスキーマ定義・マイグレーションを提供する。
- `[HycoDatabaseBatchImporter.kt:importWatchHistoryBatch]`, `[HycoDatabaseBatchImporter.kt:importPlaylistsBatch]`, `[HycoDatabaseBatchImporter.kt:importSearchHistoryBatch]`: `HycoDatabaseHelper` に対するバックアップ復元用バッチインポート拡張関数。

## Invariants
- `[HycoDatabaseHelper.kt:HycoDatabaseHelper.DATABASE_VERSION]`: `DATABASE_VERSION` は `5` で管理され、`onCreate`/`onUpgrade` は `[HycoDatabaseMigrations.kt:HycoDatabaseMigrations]` に委譲する。
- `[HycoDatabasePlaylistExtensions.kt:renamePlaylist]` と `[HycoDatabasePlaylistExtensions.kt:reorderPlaylistItems]` は改名・手動順と更新日時をトランザクションで保存する。順序確定中に追加された動画は末尾へ残す。
- `[HycoDatabaseHelper.kt:insertOrUpdateWatchProgress]`: 引数の `viewCounter`, `commentCounter`, `likeCounter`, `mylistCounter` がすべて `0` の場合、既存レコードのカウンター値を読み出して引き継いでから `CONFLICT_REPLACE` で保存する。
- `[HycoDatabaseHelper.kt:getAllSearchHistory]`: `is_pinned DESC, searched_at DESC LIMIT 30` で最大 30 件を返却する。
- `[HycoDatabaseHelper.kt:clearSearchHistory]`: `is_pinned = 0` のレコードのみを削除し、ピン留め済み検索履歴を保持する。
- `[HycoDatabaseBatchImporter.kt:importWatchHistoryBatch]`, `[HycoDatabaseBatchImporter.kt:importPlaylistsBatch]`, `[HycoDatabaseBatchImporter.kt:importSearchHistoryBatch]`: `videoId` や `keyword` が空白の項目を除外し、単一トランザクション内で `CONFLICT_REPLACE` により一括挿入する。
- `[DownloadDao.kt:getTotalSizeBytes]`: `status = DownloadStatus.COMPLETED.name` のレコードのみを対象に `media_size_bytes + comments_size_bytes` を合算する。

## Side Effects
- `[HycoDatabaseHelper.kt:HycoDatabaseHelper]`, `[HycoDatabaseMigrations.kt:HycoDatabaseMigrations]`: ローカル SQLite DB ファイル `hycohyco_library.db` へのテーブル作成・スキーマ変更・レコードの読み書き・削除を行う。
- `[DownloadDao.kt:DownloadDao]`: 書き込み・更新・削除操作のたびに `changeNotifier` (`MutableSharedFlow<Unit>`) へ `tryEmit(Unit)` で変更通知を発行する。

## Verification
- Run: `./gradlew assembleDebug`
