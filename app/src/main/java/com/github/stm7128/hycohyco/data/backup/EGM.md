# backup

## Overview
アプリ内の設定（テーマ・プレイヤー・弾幕・NG 設定）およびローカルライブラリデータ（プレイリスト・視聴履歴・検索履歴）を JSON 形式で SAF URI へ一括エクスポート／インポートするバックアップ機能パッケージ。

## Interface
- `[BackupManager.kt:BackupManager]`: `exportBackup(context, uri): Result<Int>`, `exportBackupWithReport(context, uri): Result<BackupExportSummary>`, `previewImportBackup(context, uri): Result<BackupImportPreview>`, `applyPreparedImport(preview, selectedSections): Result<BackupRestoreSummary>`, `importBackup(context, uri): Result<BackupRestoreSummary>` を提供する。
- `[BackupPreferencesCoordinator.kt:BackupPreferencesCoordinator]`: テーマ・プレイヤー・弾幕・NG 設定の共有 `DataStore<Preferences>` に対して選択済みかつファイル含有セクションのキーのみをスナップショット退避・単一 `edit` 適用・`rollback()` を行う（未含有・未選択キーは非変更、全省略・全未選択時は空スナップショットで書き込みスキップ）。
- `[BackupImportValidation.kt:prepareValidatedBackup]`・`[BackupImportValidation.kt:encodeValidatedBackupForExport]`・`[BackupImportValidation.kt:decodePreparedBackupForImport]`・`[BackupNgRegexValidator.kt:compileImportedNgRegex]`: バックアップ構造判定（構成セクションキー必須・空 `{}` 拒否・`BackupImportSections` 抽出）、エクスポート/インポート共通の容量/件数/ID/URL/安全構造正規表現/弾幕設定検証と除外・補正サマリ算出を行う。
- `[BackupModels.kt:BackupRootDto]`, `[BackupModels.kt:BackupThemeDto]`, `[BackupModels.kt:BackupPlayerDto]`, `[BackupModels.kt:BackupDanmakuDto]`, `[BackupModels.kt:BackupNgDto]`, `[BackupModels.kt:BackupPlaylistDto]`, `[BackupModels.kt:BackupPlaylistItemDto]`, `[BackupModels.kt:BackupWatchHistoryDto]`, `[BackupModels.kt:BackupSearchHistoryDto]`: `@Serializable` なバックアップ JSON スキーマ DTO 群。
- `[BackupModels.kt:BackupImportSections]`, `[BackupModels.kt:BackupValidationReport]`, `[BackupModels.kt:BackupSectionReports]`, `[BackupModels.kt:BackupExportSummary]`, `[BackupModels.kt:BackupRestoreSummary]`, `[BackupModels.kt:BackupImportPreview]`: 実在／選択セクション管理、セクション別検証サマリ、および書き出し/復元サマリモデル（有効 NG 正規表現数合算含む）。
- `[BackupImportConfirmation.kt:BackupImportSectionKind]`, `[BackupImportConfirmation.kt:BackupImportConfirmRow]`, `[BackupImportConfirmation.kt:buildBackupImportConfirmRows]`, `[BackupImportConfirmation.kt:buildBackupImportValidationNotice]`, `[BackupImportConfirmation.kt:buildBackupImportConfirmMessage]`, `[BackupImportConfirmation.kt:countValidNgEntries]`, `[BackupImportConfirmation.kt:buildBackupImportPreview]`: 確認ダイアログ UI・確認テキスト生成・プレビュー生成および有効 NG 件数計算で共有する純粋モデル群。

## Invariants
- `[BackupManager.kt:exportBackup]`, `[BackupManager.kt:previewImportBackup]`, `[BackupManager.kt:applyPreparedImport]`, `[BackupManager.kt:importBackup]`: `Dispatchers.IO` 上で実行し、例外を `Result` として返す。確認前の `previewImportBackup` ではストレージへ一切書き込まず、ログインセッションおよびオフラインダウンロード実体はバックアップ対象に含めない。
- `[BackupImportValidation.kt:decodePreparedBackupForImport]`: ルートが `JsonObject` であり、かつ `version` キーと 1 つ以上のバックアップ構成セクションキーが存在しない場合（`{}` 等）は設定上書き前に失敗返却する。書き出し前と復元前に同一検証（弾幕 `0.1f..1.0f` / `0.5f..2.0f` 補正、NG ユーザー ID / ワード / コンパイル済み正規表現の重複除去、200 文字以下かつ安全構造の NG 正規表現、有効動画 ID、HTTPS かつ認証なしサムネイル URL）を適用し、除外・補正がある場合はサマリへ件数と理由を記録する。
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
