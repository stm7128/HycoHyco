# data

## Overview
ニコニコ動画の外部 Web API 通信、シリアライズ用 DTO、ローカル設定/SQLite 永続化、SAF バックアップ、HLS オフラインダウンロード、および Domain 層 `Repository` インターフェースの実装群を集約するデータ層パッケージ。

## Subdirectories & Boundaries
- `api`: [./api/EGM.md](./api/EGM.md) - Ktor / OkHttp 共通クライアントとニコニコ各種 Web API（Watch v3 / Domand HLS、nvcomment、検索、レコメンド、ショート、アカウント、クラウドライブラリ/履歴、ユーザー、タグ、大百科、インタラクション）通信クライアント群。
- `backup`: [./backup/EGM.md](./backup/EGM.md) - アプリ設定とローカルライブラリデータの SAF JSON 一括エクスポート/インポート機能。
- `diagnostics`: [./diagnostics/EGM.md](./diagnostics/EGM.md) - 初期オフ・端末内限定・外部送信なしの最小クラッシュ診断ストア、厳格コーデック、未捕捉例外ハンドラ、セッション監視。
- `download`: [./download/EGM.md](./download/EGM.md) - Domand HLS の AES-128-CBC 復号・fMP4 結合・ローカル VOD プレイリスト生成と Foreground Service によるオフラインダウンロード管理。
- `local`: [./local/EGM.md](./local/EGM.md) - Preferences DataStore による認証・NG・プレイヤー/弾幕・テーマ設定永続化データソース（配下に SQLite 層 [./local/db/EGM.md](./local/db/EGM.md) を含む）。
- `model`: [./model/EGM.md](./model/EGM.md) - 各外部 API 向けの `@Serializable` DTO 群とドメインモデル変換・エラー整形ヘルパー。
- `repository`: [./repository/EGM.md](./repository/EGM.md) - `domain/repository` 実装群、Watch v3 キャッシュ（`WatchDataCache`）、タグ編集リトライヘルパー、および `VideoDetailMapper`。
- `sync`: [./sync/EGM.md](./sync/EGM.md) - クラウド視聴履歴の起動時同期、WorkManager 定期同期、およびアカウント切替・設定変更時の予約整合コーディネーター。
- `update`: [./update/EGM.md](./update/EGM.md) - アプリ内 APK 直接ダウンロード・署名検証・4 方式（標準 / Shizuku / Shevery / InstallerX Revived）インストーラー群。

- `[repository/VideoRepositoryImpl.kt:VideoRepositoryImpl.searchVideos]` は詳細絞り込み条件を変換し、`[api/NicoSearchApiClient.kt:NicoSearchApiClient.searchVideos]` に渡す。指定された境界値だけをスナップショット検索 v2 に送信する。
- `[api/NicoMylistMutationApiClient.kt:NicoMylistMutationApiClient]` は公式マイリストの作成・更新・削除を行う。更新は現在の既定順を引き継ぎ、作成・更新で HTTP 400／415 の場合はフォーム形式で一度再送する。
