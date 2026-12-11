# backup

## Overview
アプリ内の設定（テーマ・プレイヤー・弾幕・NG 設定）およびローカルライブラリデータ（プレイリスト・視聴履歴・検索履歴）を JSON 形式で SAF URI へ一括エクスポート／インポートするバックアップ機能パッケージ。

## Interface
- `[BackupManager.kt:BackupManager]`: `exportBackup(context: Context, uri: Uri): Result<Int>` と `importBackup(context: Context, uri: Uri): Result<BackupRestoreSummary>` を提供する。
- `[BackupImportValidation.kt:withValidatedVideos]` と `[BackupImportValidation.kt:compileImportedNgRegex]`: 復元前にライブラリ項目の ID とサムネイルを検査し、安全な形式の NG 正規表現を組み立てる。
- `[BackupModels.kt:BackupRootDto]`, `[BackupModels.kt:BackupThemeDto]`, `[BackupModels.kt:BackupPlayerDto]`, `[BackupModels.kt:BackupDanmakuDto]`, `[BackupModels.kt:BackupNgDto]`, `[BackupModels.kt:BackupPlaylistDto]`, `[BackupModels.kt:BackupPlaylistItemDto]`, `[BackupModels.kt:BackupWatchHistoryDto]`, `[BackupModels.kt:BackupSearchHistoryDto]`: `@Serializable` なバックアップ JSON スキーマ DTO 群。
- `[BackupModels.kt:BackupRestoreSummary]`: 復元件数サマリ（プレイリスト数・視聴履歴数・検索履歴数・NG 登録数）を保持するデータクラス。

## Invariants
- `[BackupManager.kt:exportBackup]`, `[BackupManager.kt:importBackup]`: `Dispatchers.IO` 上で実行し、例外を `Result` として返す。ログインセッション（`AuthPreferencesDataSource`）およびオフラインダウンロード実体はバックアップ対象に含めない。
- `[BackupManager.kt:importBackup]`: 弾幕設定の `alpha` を `0.1f..1.0f`、`scale` と `speedScale` を `0.5f..2.0f` に調整する。NG 正規表現は 200 文字以下で、構文・反復構造の検査を通過したものを復元する。動画 ID の形式が不正な項目は除外し、HTTPS 以外または認証情報付きのサムネイル URL は空にする。旧バックアップに `isBlurEnabled` が欠損している場合は既定値 `true` を適用する。

## Side Effects
- `[BackupManager.kt:exportBackup]`: `context.contentResolver.openOutputStream(uri)` 経由で指定 URI に UTF-8 JSON を書き込む。
- `[BackupManager.kt:importBackup]`: SAF のファイル記述子から申告サイズを取得し、`decodeBackupForImport` で実際の UTF-8 入力も 16 MiB に制限する。形式バージョン 1、プレイリストと収録動画と履歴の合計 5 万件、NG 設定の合計 2 千件を反映前に検証し、通過後に DataStore と SQLite を更新する。復元完了後は `libraryRepository?.notifyDataChanged()` で通知する。

## Verification
- Run: `./gradlew assembleDebug`
