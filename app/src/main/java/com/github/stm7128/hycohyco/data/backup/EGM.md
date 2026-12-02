# backup

## Overview
アプリ内の設定（テーマ・プレイヤー・弾幕・NG 設定）およびローカルライブラリデータ（プレイリスト・視聴履歴・検索履歴）を JSON 形式で SAF URI へ一括エクスポート／インポートするバックアップ機能パッケージ。

## Interface
- `[BackupManager.kt:BackupManager]`: `exportBackup(context: Context, uri: Uri): Result<Int>` と `importBackup(context: Context, uri: Uri): Result<BackupRestoreSummary>` を提供する。
- `[BackupModels.kt:BackupRootDto]`, `[BackupModels.kt:BackupThemeDto]`, `[BackupModels.kt:BackupPlayerDto]`, `[BackupModels.kt:BackupDanmakuDto]`, `[BackupModels.kt:BackupNgDto]`, `[BackupModels.kt:BackupPlaylistDto]`, `[BackupModels.kt:BackupPlaylistItemDto]`, `[BackupModels.kt:BackupWatchHistoryDto]`, `[BackupModels.kt:BackupSearchHistoryDto]`: `@Serializable` なバックアップ JSON スキーマ DTO 群。
- `[BackupModels.kt:BackupRestoreSummary]`: 復元件数サマリ（プレイリスト数・視聴履歴数・検索履歴数・NG 登録数）を保持するデータクラス。

## Invariants
- `[BackupManager.kt:exportBackup]`, `[BackupManager.kt:importBackup]`: `Dispatchers.IO` 上で実行し、例外を `Result` として返す。ログインセッション（`AuthPreferencesDataSource`）およびオフラインダウンロード実体はバックアップ対象に含めない。
- `[BackupManager.kt:importBackup]`: 弾幕設定復元時は `alpha` を `0.1f..1.0f`、`scale` と `speedScale` を `0.5f..2.0f` にクランプし、`ngRegexPatterns` は有効な正規表現のみ `Regex` へ変換して復元する。旧バックアップに `isBlurEnabled` が欠損している場合は既定値 `true` を適用する。

## Side Effects
- `[BackupManager.kt:exportBackup]`: `context.contentResolver.openOutputStream(uri)` 経由で指定 URI に UTF-8 JSON を書き込む。
- `[BackupManager.kt:importBackup]`: `context.contentResolver.openInputStream(uri)` から JSON を読み込み、DataStore 各種設定と SQLite テーブルを上書き更新した後、`libraryRepository?.notifyDataChanged()` を呼び出して更新通知を発行する。

## Verification
- Run: `./gradlew assembleDebug`
