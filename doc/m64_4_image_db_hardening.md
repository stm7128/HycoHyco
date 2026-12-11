# Batch M64-4 画像取得と SQLite の堅牢化

## 責務と概要

監査の `Q-05` と `Q-07` に対応する。画像の共有取得を画面の寿命から分離し、SQLite の既存データを維持しながら移行と複合更新を安全に実行する。

## 実装順序と関連ファイル

1. `ui/common/HycoAsyncImage.kt` で共有取得とキャッシュを修正する。Compose の表示状態・メモリキャッシュ・インフライト共有で URL と要求デコード幅・高さの組を使う。
2. `data/local/db/HycoDatabaseHelper.kt` で WAL・外部キー検査を設定し、視聴カウンターの継承、プレイリスト項目の追加、検索履歴のピン保持・反転をトランザクション化する。
3. `data/local/db/HycoDatabaseMigrations.kt` で不足カラムだけを追加する。`data/local/db/DownloadDao.kt` では予約可否の照会と書き込みに同じ書き込み接続を使う。
4. `HycoDatabaseMigrationsAndroidTest.kt` と `DownloadDaoAndroidTest.kt` を追加し、既存の `HycoDatabaseHelperAndroidTest.kt` に複合更新の回帰テストを追加する。Gradle の指定4タスク、デザインシステム隔離、Kotlin 300 行検査を実行する。

## データフローと失敗時の挙動

- 画像は LRU を照会し、ミス時は独立した IO スコープ上の共有タスクをアトミックに登録する。成功した画像をキャッシュに格納し、タスク完了時に共有マップの該当エントリーだけを削除する。画面の破棄はその画面の待機に伝わる。
- SQLite は接続の設定後にスキーマを作成・移行する。移行は `PRAGMA table_info` の結果から未追加のカラムを判定する。予期しない SQL エラーは `SQLiteOpenHelper` に伝播させ、移行とバージョン更新をロールバックできるようにする。
- 複合更新は同一の書き込みデータベース上で読み取りから書き込みまでを完結させる。ダウンロード予約の変更通知はコミット後に発行する。

| 移行先 | 適用する処理 |
| --- | --- |
| 2 | `downloaded_videos` を `CREATE TABLE IF NOT EXISTS` で作成する。 |
| 3 | `playlist_items` に投稿者名と視聴・コメント・いいね・マイリストの各カウンターを追加する。 |
| 4 | `watch_history` に視聴・コメント・いいね・マイリストの各カウンターを追加する。 |
| 5 | `watch_history(last_watched_at DESC)` の索引を `CREATE INDEX IF NOT EXISTS` で作成する。 |

接続設定と移行トランザクションは [Android の SQLiteOpenHelper リファレンス](https://developer.android.com/reference/android/database/sqlite/SQLiteOpenHelper) に従う。

## 注意点

- 既存 DB はバージョン 5 のスキーマを引き続き使用する。外部キー検査は接続設定で、制約宣言の追加は別対応となる。
- 過去の移行で欠損したままバージョン 5 が記録された DB は、バージョンが一致するためこの移行の対象外となる。
- Android テストは実 SQLite 向けに記述し、このバッチの完了ゲートではコンパイルまでを確認する。

## 検証結果

Windows PowerShell 5.1 で指定の完了ゲートを確認した。

- `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:compileDebugAndroidTestKotlin --console=plain` は成功した。JVM テストは 176 件成功し、Lint の指摘は 0 件だった。
- `python .github/scripts/check_designsystem_quarantine.py` は Stage 4 で違反 0 件だった。
- `app/src` 以下の Kotlin ファイルに 300 行を超えるファイルはなかった。
- Android 回帰テストの実行は未確認。
