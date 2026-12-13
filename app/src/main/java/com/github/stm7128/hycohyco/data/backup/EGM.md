# backup

## Overview
アプリ内の設定（テーマ・プレイヤー・弾幕・NG 設定）およびローカルライブラリデータ（プレイリスト・視聴履歴・検索履歴）を JSON 形式で SAF URI へ一括エクスポート／インポートするバックアップ機能パッケージ。

## Interface
- `[BackupManager.kt:BackupManager]`: `exportBackup(context, uri): Result<Int>`, `exportBackupWithReport(context, uri): Result<BackupExportSummary>`, `importBackup(context, uri): Result<BackupRestoreSummary>` を提供する。
- `[BackupPreferencesCoordinator.kt:BackupPreferencesCoordinator]`: テーマ・プレイヤー・弾幕・NG 設定の共有 `DataStore<Preferences>` に対して対象キーのみをスナップショット退避・単一 `edit` 適用・`rollback()` を行う。
- `[BackupImportValidation.kt:prepareValidatedBackup]`・`[BackupImportValidation.kt:encodeValidatedBackupForExport]`・`[BackupImportValidation.kt:decodePreparedBackupForImport]`: エクスポート・インポート共通の容量/件数/ID/URL/正規表現/弾幕設定検証と除外・補正サマリ算出を行う。
- `[BackupModels.kt:BackupRootDto]`, `[BackupModels.kt:BackupThemeDto]`, `[BackupModels.kt:BackupPlayerDto]`, `[BackupModels.kt:BackupDanmakuDto]`, `[BackupModels.kt:BackupNgDto]`, `[BackupModels.kt:BackupPlaylistDto]`, `[BackupModels.kt:BackupPlaylistItemDto]`, `[BackupModels.kt:BackupWatchHistoryDto]`, `[BackupModels.kt:BackupSearchHistoryDto]`: `@Serializable` なバックアップ JSON スキーマ DTO 群。
- `[BackupModels.kt:BackupExportSummary]`, `[BackupModels.kt:BackupRestoreSummary]`: 書き出し/復元件数・除外/補正件数・通知失敗フラグを保持するサマリモデル。

## Invariants
- `[BackupManager.kt:exportBackup]`, `[BackupManager.kt:importBackup]`: `Dispatchers.IO` 上で実行し、例外を `Result` として返す。ログインセッション（`AuthPreferencesDataSource`）およびオフラインダウンロード実体はバックアップ対象に含めない。
- `[BackupManager.kt:exportBackupWithReport]` / `[BackupManager.kt:importBackup]`: 書き出し前と復元前に同一検証（弾幕 `0.1f..1.0f` / `0.5f..2.0f` 補正、200 文字以下かつ安全構造の NG 正規表現、有効動画 ID、HTTPS かつ認証なしサムネイル URL）を適用し、除外・補正がある場合はサマリへ件数と理由を記録する。
- **失敗分類と原子性境界**:
  1. 事前検証・JSON デコード失敗時は DataStore・SQLite ともに未変更で失敗返却する。
  2. 単一 `DataStore.edit` 失敗時は DataStore 側が原子的のため未変更で失敗返却する。
  3. SQLite 復元失敗時は SQLite 自動ロールバックのうえ `BackupPreferencesSnapshot.rollback()` で対象キーのみ単一 `DataStore.edit` により巻き戻す（無関係キーは非変更）。
  4. 設定ロールバック自体が失敗した場合は未反映とロールバック失敗を明示エラーで報告する。
  5. 復元キャンセル時は `NonCancellable` 下でロールバックしてキャンセルを再送出する。
  6. DB 確定後の `notifyDataChanged()` 失敗は復元成功を維持し `notifyFailed = true` で画面通知する。
  7. 復元中の OS プロセス強制終了時は DataStore・SQLite 各ストア内のみ原子性を保証する（2 ストア間の横断原子性は OS 制約上対象外）。

## Side Effects
- `[BackupManager.kt:exportBackup]`: `context.contentResolver.openOutputStream(uri)` 経由で指定 URI に UTF-8 JSON を書き込む。
- `[BackupManager.kt:importBackup]`: SAF のファイル記述子から申告サイズを取得し、`decodeBackupForImport` で実際の UTF-8 入力も 16 MiB に制限する。形式バージョン 1、プレイリストと収録動画と履歴の合計 5 万件、NG 設定の合計 2 千件を反映前に検証し、通過後に DataStore と SQLite を更新する。復元完了後は `libraryRepository?.notifyDataChanged()` で通知する。

## Verification
- Run: `./gradlew assembleDebug`
