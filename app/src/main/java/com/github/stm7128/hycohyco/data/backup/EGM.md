# backup

## Overview
アプリ内の設定（テーマ・プレイヤー・弾幕・NG 設定）およびローカルライブラリデータ（プレイリスト・視聴履歴・検索履歴・再生統計）を JSON 形式で SAF URI へ一括エクスポート／インポートするバックアップ機能パッケージ。

## Interface
- `[BackupManager.kt:BackupManager]`: `exportBackup(context, uri): Result<Int>`, `exportBackupBytesWithReport(): Result<Pair<ByteArray, BackupExportSummary>>`, `exportBackupWithReport(context, uri): Result<BackupExportSummary>`, `previewImportBackup(context, uri): Result<BackupImportPreview>`, `applyPreparedImport(preview, selectedSections): Result<BackupRestoreSummary>`, `importBackup(context, uri): Result<BackupRestoreSummary>` を提供する。
- `[AutoBackupExecutor.kt:AutoBackupExecutor]`, `[AutoBackupExecutor.kt:writeAutoBackupDocument]`, `[AutoBackupWorker.kt:AutoBackupWorker]`, `[WorkManagerAutoBackupScheduler.kt:WorkManagerAutoBackupScheduler]`: 標準 `DocumentsContract` API で永続 SAF 権限を確認した上で秒精度ファイル名（`hycohyco_auto_backup_yyyyMMdd_HHmmss.json`、旧 `yyyyMMdd_HHmm` 互換判定）を書き出し、書込失敗・キャンセル時は `NonCancellable` 下で未完成ファイルを削除し、成功後にのみ `MIME_TYPE_DIR` を除外した上で `selectFilesToPrune` 対象を削除する定期自動バックアップ実行・スケジュール層（`Mutex` 直列化・失効時 `PERMISSION_LOST`＋`cancelPeriodic()`・WorkManager `hyco_auto_backup_periodic` 電池/容量制約付き）。
- `[BackupPreferencesCoordinator.kt:BackupPreferencesCoordinator]`: テーマ・プレイヤー・弾幕・NG 設定・`watchedTags`（全 9 セクション中の Preferences 系 5 セクション）の共有 `DataStore<Preferences>` に対して選択済みかつファイル含有セクションのキー（`data/local/` 各 `PreferencesDataSource.PreferencesKeys` を直接参照）のみをスナップショット退避・単一 `edit` 適用・`rollback()` を行う（未含有・未選択キーは非変更、全省略・全未選択時は空スナップショットで書き込みスキップ）。`themeSettings` の復元では `homeTabOrder` と `hiddenHomeTabs` の双方が揃っている場合のみ配置を正規化適用し、旧形式や片方欠損時は端末配置を維持して `defaultHomeMode` のみ端末配置で補正する。
- `[BackupImportValidation.kt:prepareValidatedBackup]`・`[BackupImportValidation.kt:encodeValidatedBackupForExport]`・`[BackupImportValidation.kt:decodePreparedBackupForImport]`: バックアップ構造判定、トップレベル `JsonNull` セクション除外、容量/件数（`playbackStats` 合算 5 万件）/ID/文字列長/画像URL/安全構造正規表現/弾幕範囲（`DanmakuSettings.kt` の正規化ヘルパー）・シーク秒数（`MIN_DOUBLE_TAP_SEEK_SECONDS`..`MAX_DOUBLE_TAP_SEEK_SECONDS`）/ホームタブ配列上限検証と除外・補正サマリ算出を行う。
- `[BackupPlaybackStatsModels.kt:BackupPlaybackStatsDto]`, `[BackupPlaybackStatsModels.kt:BackupPlaybackStatsVideoMetaDto]`: 再生統計（`watchHour` 既定 `-1`）および動画メタデータ（`playbackStatsVideoMeta` 既定空リスト）の `@Serializable` DTO（`version = 1` 後方互換）。
- `[BackupPlaybackStatsValidation.kt:sanitizePlaybackStats]`: 再生統計行（`-1..23` の `watchHour` 検証、`watchHour >= 0` 上限 1 時間 / `-1` 上限 24 時間）および動画メタデータ行のサニタイズ・除外レポート生成を行う。
- `[BackupValidationLimits.kt:hasBackupSection]`: JSON ルート内の非 `null` セクション存在判定ヘルパー。
- `[domain/util/SafeNgRegex.kt:compileSafeNgRegex]`: 通常のNG設定保存・読込とバックアップ復元が共有する正規表現検証。
- `[BackupModels.kt:BackupRootDto]`, `[BackupModels.kt:BackupThemeDto]`, `[BackupModels.kt:BackupPlayerDto]`, `[BackupModels.kt:BackupDanmakuDto]`, `[BackupModels.kt:BackupNgDto]`, `[BackupModels.kt:BackupPlaylistDto]`, `[BackupModels.kt:BackupPlaylistItemDto]`, `[BackupModels.kt:BackupWatchHistoryDto]`, `[BackupModels.kt:BackupSearchHistoryDto]`: `@Serializable` なバックアップ JSON スキーマ DTO 群（`version = 1` を維持し、旧版 JSON で `playbackStats`・`playbackStatsVideoMeta`・`watchedTags`・`maxVisibleComments` / `showFixedComments`・視聴履歴 `contentType` が未含有の場合は既定値・既存値を維持）。
- `[BackupModels.kt:BackupImportSections]`, `[BackupModels.kt:BackupValidationReport]`, `[BackupModels.kt:BackupSectionReports]`, `[BackupModels.kt:BackupExportSummary]`, `[BackupModels.kt:BackupRestoreSummary]`, `[BackupModels.kt:BackupImportPreview]`: `watchedTags` を含む全 9 セクションの実在／選択管理、セクション別検証サマリ、および書き出し/復元サマリモデル（有効 NG 正規表現数合算含む）。
- `[BackupImportConfirmation.kt:BackupImportSectionKind]`, `[BackupImportConfirmation.kt:BackupImportConfirmRow]`, `[BackupImportConfirmation.kt:buildBackupImportConfirmRows]`, `[BackupImportConfirmation.kt:buildBackupImportValidationNotice]`, `[BackupImportConfirmation.kt:buildBackupImportConfirmMessage]`, `[BackupImportConfirmation.kt:countValidNgEntries]`, `[BackupImportConfirmation.kt:buildBackupImportPreview]`: 確認ダイアログ UI・確認テキスト生成・プレビュー生成および有効 NG 件数計算で共有する純粋モデル群。

## Invariants
- `[BackupManager.kt:exportBackup]`, `[BackupManager.kt:previewImportBackup]`, `[BackupManager.kt:applyPreparedImport]`, `[BackupManager.kt:importBackup]`: `Dispatchers.IO` 上で実行し、例外を `Result` として返す。確認前の `previewImportBackup` ではストレージへ一切書き込まず、ログインセッションおよびオフラインダウンロード実体はバックアップ対象に含めない。
- `[BackupImportValidation.kt:decodePreparedBackupForImport]`: ルートが `JsonObject` であり、1 つ以上の非 `null` バックアップ構成セクションキー（`watchedTags` を含む全 9 セクション）が存在しない場合（`{}` 等）は設定上書き前に失敗返却する。`version` キーは省略時に既定値 `1` として扱い、明示値が `SUPPORTED_BACKUP_VERSION`（`1`）以外の場合は拒否する。書き出し前と復元前に同じ検証（弾幕設定範囲、NG正規表現の長さ・安全構造、有効動画ID、文字列長、nicovideo.jp/nimg.jp 配下HTTPSサムネイル、シーク秒数5〜60）を適用し、除外・補正がある場合はサマリへ件数と理由を記録する。
- **失敗分類と原子性境界**:
  1. 事前検証・JSON デコード失敗時は DataStore・SQLite ともに未変更で失敗返却する。
  2. 単一 `DataStore.edit` 失敗時は DataStore 側が原子的のため未変更で失敗返却する。
  3. SQLite 復元失敗時は SQLite 自動ロールバックのうえ `BackupPreferencesSnapshot.rollback()` で対象キーのみ単一 `DataStore.edit` により巻き戻す（無関係キーは非変更）。
  4. 設定ロールバック自体が失敗した場合は未反映とロールバック失敗を明示エラーで報告する。
  5. 復元キャンセル時は `NonCancellable` 下でロールバックしてキャンセルを再送出する。
  6. DB 確定後の `notifyDataChanged()` 失敗は復元成功を維持し `notifyFailed = true` で画面通知する。
  7. 復元中の OS プロセス強制終了時は DataStore・SQLite 各ストア内のみ原子性を保証する（2 ストア間の横断原子性は OS 制約上対象外）。

## Side Effects
- `[BackupManager.kt:exportBackup]`: `context.contentResolver.openOutputStream(uri, "wt")` を優先（非対応プロバイダでは `"w"` へフォールバック）して指定 URI に切り詰め付きで UTF-8 JSON を書き込む。
- `[BackupManager.kt:importBackup]`: SAF のファイル記述子から申告サイズを取得し、`decodeBackupForImport` で実際の UTF-8 入力も 16 MiB に制限する。形式バージョン 1、プレイリストと収録動画と履歴と再生統計の合計 5 万件、NG 設定の合計 2 千件を反映前に検証し、通過後に DataStore と SQLite を更新する。再生統計は選択時のみ API 26 互換の `MAX` 統合で復元し、視聴履歴のみの復元では増減させない。復元完了後は `libraryRepository?.notifyDataChanged()` で通知する。

## Verification
- Run: `./gradlew assembleDebug`

- プレイリストIDが256文字を超える入力は、切り詰めによるID衝突を防ぐため反映前に拒否する。
