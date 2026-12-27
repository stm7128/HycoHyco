# HycoHyco 全ソースファイル解説リファレンス

本ドキュメントは、`app/src/main/java/com/github/stm7128/hycohyco/` 配下の全 Kotlin ソースファイル（417 ファイル）および主要なプロジェクト設定ファイルの役割をレイヤー・パッケージ別に整理したコードガイドです。

---

[依頼別の案内](00_overview.md) から関連テストを選べます。表の Kotlin パスは単一フォルダの節では見出しのフォルダから、複数フォルダを扱う節と第2節ではパッケージルートからの相対パスです。

## 目次

1. [ルート・ビルド・設定ファイル](#1-ルートビルド設定ファイル)
2. [エントリーポイント・DI (`HycoHycoApp.kt`, `di/`, `util/`)](#2-エントリーポイントdi-di-util)
3. [データ層 (`data/`)](#3-データ層-data)
4. [ドメイン層 (`domain/`)](#4-ドメイン層-domain)
5. [プレイヤー・弾幕・ジェスチャーエンジン (`player/`)](#5-プレイヤー弾幕ジェスチャーエンジン-player)
6. [UI レイヤー (`ui/`)](#6-ui-レイヤー-ui)

---

## 1. ルート・ビルド・設定ファイル

| ファイル | 役割・概要 |
| :--- | :--- |
| `build.gradle.kts` | ルート Gradle ビルドスクリプト（プラグイン共通定義） |
| `settings.gradle.kts` | プロジェクト名および `:app` モジュール・リポジトリ設定 |
| `gradle.properties` | Gradle JVM ヒープ・並列実行・Build Cache・Configuration Cache・Kotlin インクリメンタルビルド設定 |
| `gradle/libs.versions.toml` | Kotlin・Compose BOM・Miuix・Media3・Ktor・Koin・Glance 等のバージョンカタログ |
| `app/build.gradle.kts` | アプリモジュール設定（`compileSdk=37.1` / `minSdk=26` / `targetSdk=37`、`AarMetadata` 検査有効、Debug ビルド用 `applicationIdSuffix = ".debug"` & `versionNameSuffix = "-debug"`、R8 縮小、Release 署名、IR 並列コンパイル `-Xbackend-threads=4`） |
| `app/proguard-rules.pro` | R8 縮小・難読化向け keep ルール（Kotlin Serialization / Ktor / Media3 / Room・WorkManager・Glance / Shizuku・Shevery UserService、OkHttp・Okio の `-dontwarn`。Koin・OkHttp の広域 keep は M75 第3段階で削除・実機採否保留） |
| `app/src/androidTest/` | 実 `AndroidKeyStore`・Android SQLite・Compose UI（`PlaybackQueueSheetTest` / `AppUpdateSheetTest`）統合テスト群 |
| `keystore.properties.example` | ローカル Release 署名用 `keystore.properties` テンプレート |
| `app/src/main/AndroidManifest.xml` | 権限（通信・FGS・通知・`REQUEST_INSTALL_PACKAGES`）、Deep Link（`nicovideo.jp` / `nico.ms` / `nicovideo.gay`）、`FileProvider`・`ShizukuProvider`・`SheveryProvider`、`<queries>`、`HycoPlaybackService`、`OfflineDownloadService`、ウィジェットレシーバー定義 |
| `app/src/main/res/xml/file_paths.xml` | アプリ内アップデート APK 受け渡し用 `FileProvider`（`cacheDir/updates/`）パス定義 |
| `app/src/main/aidl/com/github/stm7128/hycohyco/data/update/IApkInstallUserService.aidl` | Shizuku / Shevery 権限付き UserService 向け APK `ParcelFileDescriptor` 受け渡し AIDL |
| `.github/workflows/android-ci.yml` | アプリ・ビルド関連の変更時に Kotlin 300 行制限と Temurin JDK 27 での `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:compileDebugAndroidTestKotlin` を検証 |
| `.github/workflows/docs-ci.yml` | Gradle を使わずに文書の相対リンク、本体 Kotlin 索引、デザインシステム隔離、検査スクリプトと外部依存の固定を検証 |
| `.github/scripts/check_documentation.py` | Git 管理ファイルと文書の対応を確認する。[実行手順](development/verification.md) を参照 |
| `.github/scripts/test_check_documentation.py` | リンクと索引検査の回帰テスト |
| `.github/workflows/release.yml` | GitHub Actions Release（タグ Push・手動指定の両方で、ワークフローのコミットから検証・保管スクリプトを取得し、指定タグの隔離チェック・単体テスト・Lint・署名付き Release APK 自動ビルド・専用 Private リポジトリ `hycohyco-mappings` への R8 `mapping.txt.gz` とマニフェストの非上書き保管、`doc/releases/<tag>.md`＋自動生成ノート＋Issue 導線フッター結合での GitHub Releases 公開） |
| `.github/scripts/r8_mapping_archive.py` | R8 `mapping.txt` の決定的 gzip 圧縮、`mapping-manifest-*.json` 生成、展開・SHA-256・`pg_map_id`・`r8Version` 照合後の復元ファイル置換 |
| `.github/scripts/upload_r8_mapping.py` | 専用 Private リポジトリ `hycohyco-mappings` への送信前検証・同一タグ Release 非上書き保管・送信後再取得照合 |
| `.github/scripts/test_r8_mapping_archive.py` | R8 mapping 圧縮・マニフェスト検証・合成スタックトレース `retrace` の単体テスト |
| `.github/scripts/test_upload_r8_mapping.py` | R8 mapping 非公開保管の誤送信防止・再実行非上書き・未完了アセットの復旧案内・リダイレクト時認証剥離・事後照合失敗のモックテスト |
| `.github/ISSUE_TEMPLATE/` | GitHub Issue Forms（`config.yml`, `bug_report.yml`, `feature_request.yml`）による不具合報告・機能要望テンプレート群 |

---

## 2. エントリーポイント・DI (`di/`, `util/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `HycoHycoApp.kt` | `Application` クラス。アプリ起動時の Koin DI コンテナ初期化（`appModule`, `playbackModule`, `viewModelModule`）、ウィジェット監視開始、起動時オフライン DL 復旧を行う |
| `di/AppModule.kt` | DataStore（設定・認証・NG）、HTTP クライアント、各 API クライアント、SQLite DB、視聴統計の保存・記録担当、Repository、`NicoPlaybackManager`、`OfflineDownloadManager`、`BackupManager` 等の Koin シングルトン定義 |
| `di/PlaybackModule.kt` | 再生キュー・MediaSession 連携用 Koin DI モジュール（`PlaybackQueueBridge`） |
| `di/ViewModelModule.kt` | `MainViewModel`、`HomeViewModel`、`SearchViewModel`、`PlayerViewModel`、`ShortsViewModel`、`LibraryViewModel` の Koin `viewModel` 定義 |
| `di/WatchHistorySyncModule.kt` | 視聴履歴同期（DAO・Repository・UseCase・WorkManager スケジューラ）の DI モジュール |
| `util/NetworkHelper.kt` | `ConnectivityManager` を用いた Wi-Fi / 有線 LAN 接続判定ヘルパー（画質自動切替用） |
| `util/SafeLog.kt` | Release ではデバッグログ抑止＋例外種別/要約のみ、Debug でも未加工 `Throwable` を渡さず原因例外・`suppressed` をマスクした文字列のみ出力する共通ログ出力ヘルパー |
| `util/WebLoginCookies.kt` | WebView 認証の `CookieManager` 全 Cookie 消去を直列化・残留確認・結果通知（`CLEARED`/`START_FAILED`/`COOKIES_REMAIN`）するヘルパー |

---

## 3. データ層 (`data/`)

### 3.1 API クライアント (`data/api/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `HycoHttpClientProvider.kt` | アプリ共通の単一 `OkHttpClient` および Ktor `HttpClient` インスタンスを一元提供（コネクションプール共有・JSON 設定） |
| `NicoApiCommon.kt` | ニコニコ各 API 共通定数（`NicoApiConstants`）・標準ヘッダー適用ヘルパー・共通 `Json` パーサー |
| `BoundedResponseBody.kt` | HTTP 応答の申告長と実ストリーム読み取り量を上限バイト数以内に制限する読み取りヘルパー |
| `ApiResponseSizeLimit.kt` | Ktor 経由の API 応答を展開後 32 MiB までに制限する OkHttp インターセプター |
| `NicoTrustedUrls.kt` | 公式ドメイン（`nicovideo.jp`・`dmc.nico`・`nimg.jp`）の HTTPS 検証およびコメント API URL ビルダー |
| `NicoAuthApiClient.kt` | ログイン中のアカウントプロフィール（`/v1/users/me`）取得・セッション検証クライアント |
| `NicoCloudApiClient.kt` | 公式クラウドライブラリ API（マイリスト一覧・追加/削除・フォロー新着タイムライン）クライアント |
| `CloudRateLimitTracker.kt` | セッション世代と API 系統ごとの 429 待機期限をプロセス内で共有・判定するトラッカー |
| `NicoCollectionPageApi.kt` | あとで見る・マイリスト・所有マイリスト一覧・シリーズの単発 GET 読取と欠損保持デコードを行うクライアント |
| `NicoCloudHistoryApiClient.kt` | クラウド各種履歴（視聴履歴・いいね履歴・ニコられた/ニコった履歴）取得・削除クライアント |
| `NicoCommentApiClient.kt` | `nvcomment` API（`/v1/threads`）から最新コメントおよび日時指定の過去ログコメントを取得 |
| `NicoCommonsApiClient.kt` | コンテンツツリー API（`public-api.commons.nicovideo.jp/v1/tree/`）から親作品・子作品を取得 |
| `NicoDicApiClient.kt` | ニコニコ大百科 API（`api.dic.nicovideo.jp`）照会クライアント（タグ「百」記事有無・要約補完） |
| `NicoInteractionApiClient.kt` | 双方向操作クライアント（いいね送信/解除、コメント投稿/削除キー取得＆検証済み URL＋非転送クライアントでの投稿・削除、ニコる送信/解除、投稿者フォロー/解除） |
| `NicoRecommendApiClient.kt` | レコメンド API（`/v1/recommend`）から動画の関連動画・ホーム「おすすめ」フィードを取得 |
| `NicoSearchApiClient.kt` | スナップショット検索 API v2 による動画・タグ検索、投稿日時・動画時間・再生数の境界条件送信、`contentId` 指定の一括補完 |
| `NicoMylistMutationApiClient.kt` | 公式マイリストの作成・更新・削除、既定順の引き継ぎ、フォームへのフォールバック |
| `NicoShortsApiClient.kt` | ニコニコショート専用フィード・連続視聴プレイリスト・ショート検索 API クライアント |
| `NicoTagApiClient.kt` | 動画タグ追加・削除・ロック・解除 API クライアントおよび編集キー期限切れ例外 `TagKeyExpiredException` |
| `NicoUserApiClient.kt` | ユーザープロフィール・投稿動画・公開マイリスト・シリーズ・フォロー/フォロワー・ユーザーキーワード検索クライアント |
| `NicoVideoSortMapping.kt` | `VideoSortOrder` から投稿動画 API 並び替えクエリ文字列への型付き変換ヘルパー |
| `NicoVideoApiClient.kt` | 動画基本情報 API（`/v1/videos?watchIds=`）クライアント（検索未反映の最新動画補完用） |
| `NicoWatchApiClient.kt` | Watch API（`v3` / `v3_guest`）および Domand HLS ストリームアクセス権（`access-rights/hls`）取得クライアント |
| `NicoStoryboardApiClient.kt` | Domand ストーリーボードアクセス権（`access-rights/storyboard`）・マニフェスト（1 MB 上限）・シート画像（4 MB 上限）取得クライアント |
| `GitHubReleaseApiClient.kt` | GitHub Releases API (`releases/latest`) から最新安定版情報を取得するクライアント |

### 3.2 データモデル DTO (`data/model/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `CloudHistoryDto.kt` | クラウド視聴履歴・いいね履歴・ニコる履歴 API レスポンス DTO 群 |
| `DomandAccessRightDto.kt` | Domand `access-rights/hls` リクエスト／レスポンス DTO |
| `InteractionDtos.kt` | いいね・コメント投稿 `postKey`・フォロー・ニコる操作レスポンス DTO |
| `NicoAccountDtos.kt` | ユーザーセッション確認用 `/v1/users/me` レスポンス DTO |
| `NicoCloudDtos.kt` | 公式「あとで見る」「マイリスト」「フォロー新着」レスポンス DTO 群 |
| `NicoCollectionDtos.kt` | あとで見る・マイリスト・シリーズ・所有マイリスト一覧の複数ページ読取専用 DTO（欠損値保持用） |
| `NicoCommonsDtos.kt` | コンテンツツリー（親作品・子作品）API レスポンス DTO 群 |
| `NicoShortsDtos.kt` | ショート連続視聴プレイリスト・ショート検索 API レスポンス DTO |
| `NicoVideoDtos.kt` | `/v1/videos` 基本情報 API レスポンス DTO |
| `NvCommentDto.kt` | `nvcomment` `/v1/threads` リクエスト／レスポンス DTO |
| `RecommendDto.kt` | `/v1/recommend` レコメンド動画・推薦レシピ情報 DTO |
| `SnapshotSearchDto.kt` | スナップショット検索 API v2 ルート・メタ・検索結果アイテム DTO |
| `TagDtos.kt` | Watch API・タグ編集 API 共通のタグ DTO |
| `UserSearchDto.kt` | ユーザーキーワード検索（`api.cas.nicovideo.jp`）レスポンス DTO と `UserSearchPage`（`hasMore` / `nextOffset`）変換 |
| `WatchResponseDto.kt` | Watch v3 / v3_guest API ルート DTO（動画詳細・ストリーム情報・投稿者・タグ・シリーズ等） |
| `GitHubReleaseDto.kt` | GitHub Releases API (`releases/latest`) レスポンスおよびアセット DTO |

### 3.3 ローカル保存・DB・バックアップ・オフライン DL (`data/local/`, `data/backup/`, `data/download/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `data/local/AuthPreferencesDataSource.kt` | `user_session` Cookie やユーザー ID 等のログインセッション情報を暗号化専用 DataStore（`hycohyco_auth`）で永続化 |
| `data/local/AuthSessionCipher.kt` | `SessionCipher` インターフェース・`SessionJsonCodec`・Android Keystore（AES-256-GCM）暗号化実装 |
| `data/local/AuthStoreMigration.kt` | 旧 `hycohyco_preferences` から認証 5 キーのみを暗号化専用ストアへ片道移行する `DataMigration` |
| `data/local/NgPreferencesDataSource.kt` | コメント NG 設定（NG スコア閾値・NG ワード・正規表現・NG ユーザー ID・184 非表示）を DataStore で永続化 |
| `data/local/PlayerPreferencesDataSource.kt` | ジェスチャーモード・自動再生・レジューム再生・ダブルタップ秒数・画質・音声共存・自動 PiP・ショートタブ・スリープタイマーカスタム分数・弾幕設定を DataStore で永続化 |
| `data/local/WatchedTagPreferencesDataSource.kt` | タグウォッチ登録タグ一覧（JSON 配列・最大 50 件）および並び替え設定を DataStore で永続化 |
| `data/local/DanmakuFontPreferencesDataSource.kt` | 弾幕互換フォントモード・カスタム 3 スロットの表示用ファイル名を DataStore で永続化 |
| `data/local/DanmakuFontStorage.kt` | `filesDir/danmaku_fonts/` 配下の Noto/カスタムフォント保存・形式検証・容量集計・SAF 取込・削除 |
| `data/local/DanmakuFontDownloader.kt` | Ktor で公式 `notofonts/noto-cjk` の 3 ファイルを上限 25 MB・進捗通知・一括検証置換・キャンセル掃除付きで取得 |
| `data/local/AppUpdatePreferencesDataSource.kt` | 起動時アップデート確認 ON/OFF・最終確認時刻・スキップ対象タグ・適用方式 (`AppInstallMethod`) を DataStore で永続化 |
| `data/local/ThemePreferencesDataSource.kt` | アプリテーマ（HyperOS / Material You）・ダークモード・Dynamic Color・AMOLED・初期ホームタブを DataStore で永続化 |
| `data/local/db/HycoDatabaseHelper.kt` | 視聴履歴・ローカルプレイリスト・検索履歴を管理する SQLite ヘルパー。検索履歴はピン留め優先の日時降順で、画面には最大 30 件、バックアップには全件を返す |
| `data/local/db/HycoDatabaseCodecs.kt` | `WatchHistoryItem`・`PlaylistVideoItem` の `ContentValues`／`Cursor` 変換および API 26 互換 `addMissingColumns` 共通ヘルパー |
| `data/local/db/HycoDatabasePlaylistExtensions.kt` | ローカルプレイリストの改名・手動順を SQLite トランザクションで保存 |
| `data/local/db/HycoDatabasePlaylistOps.kt` | ローカルプレイリスト動画追加時の最大 `order_index` 採番・挿入を単一トランザクションで直列化 |
| `data/local/StorageCacheManager.kt` | 一時ファイルの計測と安全なクリア、オフライン保存容量の参照 |
| `data/local/db/HycoDatabaseMigrations.kt` | SQLite テーブル定義およびスキーママイグレーション処理 |
| `data/local/db/HycoDatabaseBatchDeleteOps.kt` | 端末履歴・ローカルプレイリスト・詳細動画のチャンク分割単一トランザクション一括削除および順序正規化 |
| `data/local/db/HycoDatabaseBatchImporter.kt` | JSON バックアップのプレイリスト（決定的 `legacy-pl-` ID・マージ時 `order_index` 正規化）・視聴履歴・検索履歴を一つの SQLite トランザクションで復元する |
| `data/local/db/DownloadDao.kt` | オフラインダウンロード管理テーブル（`downloaded_videos`）用 SQLite DAO（`reservationId` 条件付き進捗・完了・状態遷移・UUID 補完対応） |
| `data/local/db/DownloadDaoSchema.kt` | `downloaded_videos` テーブル定義 SQL・`ContentValues`・`Cursor` マッパー |
| `data/local/db/WatchHistorySyncSchema.kt` | 取り込み視聴履歴・同期状態・削除記録テーブル定義および DB v7→v8 移行処理 |
| `data/local/db/WatchHistorySyncDao.kt` | 端末共通履歴とアカウント別取り込み履歴の統合読取、削除記録、トランザクション一括削除 DAO |
| `data/local/db/WatchHistorySyncRecordCodec.kt` | 取り込み視聴履歴レコードの挿入・欠損補完マージ・差分比較ヘルパー |
| `data/local/db/WatchHistorySyncStateDao.kt` | アカウント別視聴履歴同期状態・設定および差分バッチコミット DAO |
| `data/local/db/PlaybackStatsDao.kt` | 時間帯別・動画別視聴統計テーブル（`playback_stats_daily`）のトランザクション加算・期間集計・時間帯集計・初回視聴日・バックアップ取得・メタ連動削除 DAO（DB v9→v10） |
| `data/local/db/PlaybackStatsVideoMetaDao.kt` | 視聴統計用動画メタデータテーブル（`playback_stats_video_meta`）の非破壊 upsert・一括取得・バックアップ書き出し・削除 DAO（DB v10） |
| `data/sync/WorkManagerWatchHistorySyncScheduler.kt` | WorkManager を用いた視聴履歴定期同期のユニークジョブ予約・解除スケジューラ |
| `data/sync/WatchHistorySyncWorker.kt` | バックグラウンド定期同期を実行する WorkManager `CoroutineWorker`（認証・Wi-Fi 再照合付き） |
| `data/sync/WatchHistoryAutoSyncCoordinator.kt` | 起動時同期・アカウント切替時の予約整合・設定変更反映を統括するコーディネーター |
| `data/backup/BackupModels.kt` | 一括 JSON バックアップ用ルート DTO（`BackupRootDto`）・対象セクション判定（`BackupImportSections`）・セクション別検証レポートおよび書き出し/復元結果サマリ |
| `data/backup/BackupImportConfirmation.kt` | バックアップ確認画面 UI と確認メッセージ生成で共通使用する行モデル・選択項目限定除外/補正注記ヘルパー |
| `data/backup/BackupImportValidation.kt` | エクスポート/インポート共通の構造・容量・件数・ID/URL・弾幕設定検証と除外/補正レポート生成（空 `{}` 等拒否付き） |
| `data/backup/BackupPlaybackStatsModels.kt` | 再生統計・動画メタデータバックアップ DTO（`BackupPlaybackStatsDto`, `BackupPlaybackStatsVideoMetaDto`）と上限・サニタイズ用型定義 |
| `data/backup/BackupPlaybackStatsValidation.kt` | 再生統計行（`watchHour` 対応）および動画メタデータ行の検証・正規化・上限クランプ・除外レポート生成ヘルパー |
| `data/backup/BackupValidationLimits.kt` | バックアップ検証の上限値・サムネイル URL（許可ドメイン・443 番ポート限定）・タイムスタンプ・セクション存在判定と書き出し用ラッパー |
| `data/backup/BackupPreferencesCoordinator.kt` | テーマ・プレイヤー・弾幕・NG の共有 `DataStore` 単一 `edit` 適用と対象キー限定スナップショット・ロールバック |
| `data/backup/BackupManager.kt` | 各種設定・ローカルライブラリの JSON 入出力。確認用事前検証 `previewImportBackup`、単一 `DataStore.edit` 適用、SQLite 一括復元と失敗時ロールバック、変更通知分離を行う |
| `data/diagnostics/CrashDiagnosticRecord.kt` | クラッシュ診断の許可項目モデル・`PendingDeletion` 隔離結果・R8 難読化記号対応サニタイズ・`retrace` 互換整形・Debug 用合成サンプル生成 |
| `data/diagnostics/CrashDiagnosticCodec.kt` | 反射非依存の有界 JSON 出力（32 フレーム・16 KiB）と厳格スキーマ検証デコーダー |
| `data/diagnostics/CrashDiagnosticsState.kt` | 削除契機・保留失敗種別・永続マーカー解析・スナップショット／共有状態データ定義 |
| `data/diagnostics/CrashDiagnosticsFiles.kt` | `noBackupFilesDir/crash_diagnostics/` 配下の原子的ファイル操作・境界付き読込・マーカー入出力ヘルパー |
| `data/diagnostics/CrashDiagnosticsMarkerOps.kt` | ファイルロック下での無効化・削除時の先行マーカー書込とフェイルクローズ遷移ヘルパー |
| `data/diagnostics/CrashDiagnosticsStore.kt` | `noBackupFilesDir` 配下の有効フラグ・直近 1 件 JSON・削除保留マーカー隔離保存ストア |
| `data/diagnostics/UnavailableCrashDiagnosticsStore.kt` | 診断保存先初期化失敗時にアプリ起動を維持するための利用不可フォールバックストア |
| `data/diagnostics/CrashDiagnosticsSessionObserver.kt` | 初回セッション読込を維持し実切替時のみ通知する単一セッション監視ヘルパー |
| `data/diagnostics/CrashDiagnosticsController.kt` | 読込・書込分離、世代競合防止、セッション破棄と削除失敗保持を一元管理するプロセス共有コントローラ |
| `data/diagnostics/CrashDiagnosticsUncaughtHandler.kt` | 既存ハンドラ保持・冪等ラップ・再入/並行抑止・必ず委譲する未捕捉例外ハンドラ |
| `data/diagnostics/CrashDiagnosticsRuntime.kt` | Koin 起動前の診断初期化、利用不可フォールバック固定、安全な監視開始ヘルパー |
| `data/download/HlsPlaylistParser.kt` | HLS（`.m3u8`）プレイリストおよび AES-128 暗号化キー情報解析ユーティリティ（OkHttp `HttpUrl.resolve` 準拠の相対 URL 解決・同一オリジン親クエリ引き継ぎ対応） |
| `data/download/HlsSegmentDecryptor.kt` | AES-128-CBC 暗号化 HLS セグメントの復号ユーティリティ |
| `data/download/LocalHlsPlaylistGenerator.kt` | 結合済みローカル fMP4 に対する BYTERANGE VOD 形式 `.m3u8` 生成ユーティリティ |
| `data/download/OfflineDownloader.kt` | 保存先境界の検証、HLS ストリーム（映像・音声結合・復号）、コメント JSON・サムネイルの保存 |
| `data/download/OfflineSegmentFetcher.kt` | 一時的な通信例外に限り HLS セグメントを一度だけ再取得するヘルパー（4xx と取消は再試行しない） |
| `data/download/OfflineDownloadHttp.kt` | リダイレクト無効・公式 HTTPS 限定・応答サイズ上限および AES-128 鍵長（16 バイト）検証付きオフライン DL HTTP ヘルパー |
| `data/download/OfflineDownloadManager.kt` | `Mutex` 下での起動時 DL 復旧（空 ID UUID 採番含む）、IO 上でのアカウント識別・予約 ID 付与付き単体・一括予約、サービス起動および同期 3 分類確認を行う |
| `data/download/OfflineDownloadRecovery.kt` | 起動時 DL 復旧計画、予約一致付き失敗遷移・空 `reservationId` UUID 補完および DL 実行直前のセッション照合ロジック |
| `data/download/OfflineBatchEnqueueHelper.kt` | 一括保存対象の選別と `BatchEnqueueAccumulator` による予約成功/スキップ/失敗/削除更新済みの集計 |
| `data/download/OfflineDownloadQueueSync.kt` | 非空 `reservationId` 待機項目の読み込み、`DownloadReservationKey` 単位のキュー反映通知・重複除外、実行タスクの例外処理 |
| `data/download/OfflineDownloadSyncCoordinator.kt` | 同期 9 状態の `confirmed` / `failed` / `obsolete` 3 分類および 2 フェーズ再読込・waiter 全解放コントローラ |
| `data/download/OfflineDownloadBatchDelete.kt` | 予約識別子一致確認を伴う単体／一括ダウンロード削除調停と結果集計 |
| `data/download/OfflineDownloadOperations.kt` | `reservationLock` 一元管理下での中止・復旧・実行・後始末・7 段階予約一致削除の動画 ID 単位調停 |
| `data/download/OfflineDownloadService.kt` | `reservationId` 完全一致に基づくバックグラウンド保存実行・進捗/完了/失敗遷移を行う Foreground Service |
| `data/download/OfflineDownloadServiceNotifications.kt` | ダウンロード通知チャネル・ビルダーおよび `OfflineProgressThrottle` 進捗スロットリング |
| `data/update/ApkDigestUtils.kt` | `data/update/` 共通の小文字 16 進変換・SHA-256 バイト列／ファイルダイジェスト算出ヘルパー |
| `data/update/ApkUpdateDownloader.kt` | GitHub Releases APK の検証済み HTTPS ストリーミング取得・進捗通知・キャッシュ掃除 |
| `data/update/ApkPackageVerifier.kt` | `PackageManager` / `SigningInfo` による APK パッケージ名・複数署名全一致/単独署名順方向更新・非ダウングレード検証 |
| `data/update/ApkInstaller.kt` | 4 方式（標準 / Shizuku / Shevery / InstallerX Revived）の利用可否判定・適用統括ファサード |
| `data/update/IntentApkInstaller.kt` | `FileProvider` URI を用いた標準インストーラー／InstallerX Revived 起動および権限画面遷移 |
| `data/update/PrivilegedApkInstaller.kt` | `Shizuku` / `SheveryPrivilege` の権限取得・UserService バインド・非対話更新実行 |
| `data/update/HycoSheveryProvider.kt` | 起動時 `onCreate()` での再帰接続を抑制する `SheveryProvider` サブクラス |
| `data/update/ShizukuInstallUserService.kt` | 呼び出し元 UID が現在のビルドのパッケージだけに対応することを確認し、権限付きプロセスで APK を転送・確定し、未確定の `pm` セッションを破棄する AIDL UserService |

### 3.4 Repository 実装 & マッパー (`data/repository/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `AuthRepositoryImpl.kt` | ログインセッション抽出・Cookie 検証・保存・プロフィール検証・ログアウト実装 |
| `AppUpdateRepositoryImpl.kt` | `GitHubReleaseApiClient` 結果の許可ドメイン検証・`.apk` 解決・[AppReleaseInfo] 変換実装 |
| `SessionCookieInput.kt` | 手動入力 `user_session` Cookie 文字列の制御文字・区切り・無効値サニタイズ純粋関数 |
| `CloudLibraryRepositoryImpl.kt` | 公式クラウドライブラリ（あとで見る・マイリスト・フォロー新着・投稿動画等）の取得・編集実装（送信前セッション検証、あとで見る・マイリストへの追加成功時の変更通知） |
| `CloudCollectionReader.kt` | あとで見る・マイリスト（所有/公開/所有者不明）・シリーズの認証境界・経路固定・公開補完を統合する全件取得リーダー |
| `OwnedMylistListVerifier.kt` | 所有マイリスト一覧 (`/v1/users/me/mylists`) の完全性（総数整合性・不正 ID・重複・早期終了・上限超過）を検証する補助処理 |
| `CollectionPageLoader.kt` | コレクション（あとで見る・マイリスト・シリーズ）の直列全件取得・重複排除・削除済み行仕分け・終端整合性検証・安全上限判定を行う共通ローダー |
| `DomandStreamSelection.kt` | Watch v3 DTO から Domand HLS 映像・音声トラックおよび固定／ABR 出力組を解決する純粋ヘルパー |
| `SessionVerificationHelper.kt` | HTTP 送信直前に `SessionRequestGuard` と現在認証セッション／世代の一致を検証する共通ヘルパー |
| `DownloadRepositoryImpl.kt` | `DownloadDao` を通じた保存済みダウンロード管理およびストレージ削除実装 |
| `InteractionRepositoryImpl.kt` | いいね・コメント投稿/削除・ニコる・フォローおよびクラウド各種履歴操作の実装 |
| `LibraryRepositoryImpl.kt` | 端末視聴履歴・アカウント別統合履歴・レジューム位置・ローカルプレイリスト・検索履歴のリポジトリ実装（端末履歴削除に視聴統計削除を連動） |
| `LibraryLocalDataSource.kt` | `LibraryRepositoryImpl` が利用するローカル SQLite データソース契約と実装（履歴・統計の同一トランザクション削除を含む） |
| `LibraryWatchHistoryDeleteOperations.kt` | 端末履歴削除と統計削除を記録担当の保存・削除 Mutex 内で一体実行する内部ヘルパー |
| `PlaybackStatsStoreImpl.kt` | `PlaybackStatsDao` を IO 上で Mutex 直列実行する視聴統計ストア実装 |
| `PlaybackStatsRecorder.kt` | 再生イベント集計・30 秒定期／境界保存・失敗復元・キャンセル再送出・統計削除直列化・再生中のみの定期ジョブ制御を担う記録担当 |
| `WatchHistorySyncConditions.kt` | 同期のセッション・設定版・Wi-Fi 条件を検査する |
| `WatchHistorySyncPageExecutor.kt` | `WatchHistorySyncRepositoryImpl` のページ巡回取得・再送前検証・失敗理由判定ヘルパー |
| `WatchHistorySyncRepositoryImpl.kt` | クラウド視聴履歴の一方向取り込み・差分同期リポジトリ実装（単一フライト・セッションガード・429/リトライ制御） |
| `WatchHistorySyncStorage.kt` | `WatchHistorySyncRepositoryImpl` が利用する同期ストレージ契約・DAO アダプタ・レコード変換 |
| `ThemeRepositoryImpl.kt` | `ThemePreferencesDataSource` をラップするテーマ設定リポジトリ実装 |
| `VideoDetailMapper.kt` | Watch API DTO から `VideoDetail` への変換と `video.viewer.isOwner` による投稿者本人判定 |
| `VideoRepositoryImpl.kt` | 動画詳細・HLS ストリーム・コメント・検索・ランキング・おすすめ・ショート・ストーリーボード取得実装 |
| `VideoStoryboardHelper.kt` | 既存 `WatchDataCache` を再利用して `isStoryboardAvailable` 確認後にストーリーボードを取得する内部補助 |
| `VideoTagMutationHelper.kt` | タグの単発・順次編集、ロック済み削除のスキップ、編集キー更新、部分成功の通知、Watch キャッシュ無効化 |
| `WatchDataCache.kt` | 動画再生開始時の Watch 通信を共有し、取得元のキャンセル時に待機中の呼び出しが再取得できる短時間インメモリキャッシュ |

---

## 4. ドメイン層 (`domain/`)

### 4.1 ドメインモデル (`domain/model/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `CloudHistoryModels.kt` | クラウド視聴履歴・いいね履歴・ニコる履歴・ページネーションコンテナモデル |
| `CommentCommandParser.kt` | ニコニココメントコマンド（位置・サイズ・色・フォント・184 等）のパーサー |
| `CommentItem.kt` | コメント位置・サイズ・フォント・色および個別コメントモデル `CommentItem` |
| `CommentListFilter.kt` | コメント一覧の並び順 (`CommentSortOrder`)・絞り込み条件 (`CommentListFilterOption`) と自動追従可否判定 |
| `CommentNgRule.kt` | NG 判定設定 `CommentNgConfig` と高速フィルターエンジン `CommentNgFilter` |
| `ContentTree.kt` | コンテンツツリー（親作品・子作品）アイテム `ContentTreeItem` および `ContentTreeRelatives` モデル |
| `DanmakuSettings.kt` | 弾幕表示領域モード（`DanmakuAreaMode`）、カスタマイズ設定、範囲定数および正規化ヘルパー（`normalizeDanmakuAlpha` 等） |
| `DanmakuFontSettings.kt` | コメント互換フォントモード・スロット・設定・パック状態・検証/容量整形ルール・案内文言定数（純粋 Kotlin） |
| `DownloadDeleteModels.kt` | 予約単位削除の対象モデル (`DownloadDeleteTarget`)・判定結果 (`DownloadDeleteOutcome`)・集計結果 (`BatchDownloadDeleteResult`) |
| `DownloadEnqueueResult.kt` | オフライン保存予約結果（5 状態シールド型）と共通通知メッセージ整形 |
| `DownloadStatus.kt` | オフライン保存ステータス Enum（待機・DL 中・完了・失敗等） |
| `DownloadType.kt` | 保存種別 Enum（動画＋弾幕 / 音声＋弾幕） |
| `DownloadedVideoItem.kt` | 保存済みダウンロード項目のメタデータ・容量モデル |
| `HomeMode.kt` | ホーム画面タブ種別（おすすめ / ランキング / フォロー新着 / ショート）と厳密識別子解決 |
| `HomeTabLayout.kt` | ホーム上部 5 タブの表示順・非表示集合・有効起動先の正規化、共通移動規則、ストレージ形式変換 |
| `WatchedTagSettings.kt` | タグウォッチの正規化・重複排除・上限 50 件／64 文字・追加/削除/トグル/並び替え純粋モデルと `TagWatchSortOption` |
| `HomeRecommendFeed.kt` | ホーム「おすすめ」タブの推薦動画（理由タグ付き）およびフィードモデル |
| `InteractionModels.kt` | いいね操作結果モデル `LikeResult` |
| `LibraryModels.kt` | 端末視聴履歴・動画種別・由来・ローカルプレイリスト・検索履歴ドメインモデル |
| `PlaybackStatsModels.kt` | 視聴統計の計測時刻・時間帯別差分（`watch_hour` / `-1` 不明）・期間別合計・日付範囲・動画メタドメインモデル（アカウント ID 非保持） |
| `PlaybackStatsTracker.kt` | 単調時計・1 時間境界分割・5 秒／短尺完了ルールを扱う純粋 Kotlin 視聴統計集計器 |
| `PlaybackStatsAnalyticsModels.kt` | 視聴統計ダッシュボード・期間・サマリー・リズム・ジャンル・タグ・ランキング・小ネタ・入口サマリーモデル群 |
| `PlaybackStatsPeriodResolver.kt` | 週/月/年/全期間の開始終了日・前後移動可否・前期範囲解決ヘルパー |
| `PlaybackStatsAnalyticsRhythm.kt` | 視聴統計の時間帯別・曜日×3 時間行列・曜日合計・朝型/昼型/夜型/深夜型判定ロジック |
| `PlaybackStatsAnalyticsBreakdowns.kt` | 視聴統計の通常/ショート比率・ジャンル集約・タグ正規化/ジャンル除外・動画/投稿者ランキング・小ネタ生成 |
| `PlaybackStatsAnalyticsBuilder.kt` | ダッシュボード完全集計・入口サマリー・日本語時間整形の純粋集計ファサード |
| `WatchHistorySyncModels.kt` | アカウント別取り込み履歴レコード・同期間隔・状態・進捗・結果サマリモデル |
| `WatchHistoryMerger.kt` | 端末共通履歴とアカウント別取り込み履歴の純粋統合規則（一覧・再開位置共通） |
| `WatchHistoryQuery.kt` | 端末視聴履歴の検索・5軸絞り込み・10種並び替え条件モデル |
| `WatchHistoryQueryEngine.kt` | NFKC 正規化 AND 検索・5軸絞り込み・安定ソートを実行する純粋エンジン |
| `NicoAccountModels.kt` | ログインセッション情報 `UserSession`・投稿者プロフィール `OwnerProfile`・ユーザー検索ページ `UserSearchPage` 等 |
| `PlayerGestureMode.kt` | スライド音量/輝度ジェスチャー有効範囲 Enum（常時 / 全画面のみ / 無効） |
| `QualityPreference.kt` | デフォルト画質プリファレンス Enum（AUTO〜1080p） |
| `SearchFilter.kt` | 検索ターゲット種別（キーワード / タグ / ユーザー / ショート）および公式並び替え14項目 |
| `SearchFilterCriteria.kt` | 投稿日時・動画時間・最低再生数の絞り込み条件と境界値、東京時刻の日時下限、適用件数 |
| `ThemeSettings.kt` | アプリデザイン種別（`HYPER_OS` / `MATERIAL_YOU`）・ダーク設定・Dynamic Color・AMOLED |
| `AppUpdateInfo.kt` | `SemanticVersion` 比較・クールダウン／スキップ判定・`<!-- hyco-update:{...} -->` 抽出＆フォールバック整形 |
| `AppInstallMethod.kt` | アプリ内 APK 更新適用方式 Enum（`NATIVE` / `SHIZUKU` / `SHEVERY` / `INSTALLER_X_REVIVED`）と利用可否モデル |
| `VideoDetail.kt` | 動画詳細・投稿者本人フラグ・タグ・シリーズ・統計に加え、`TagMutationOperation` と `TagBatchMutationResult` を定義 |
| `VideoStoryboard.kt` | 公式ストーリーボードメタデータ、`resolveFrame(positionMs)`（`nvpc_next` 準拠の切り出し座標算出）、および相対シート URL 解決 |
| `VideoCollection.kt` | サーバーから全件取得するコレクションの対象種別（`VideoCollectionTarget`）・メタ情報（`CollectionMetadata`）・行モデル（`CollectionVideoEntry`）・結果モデル（`LoadedVideoCollection`） |
| `VideoSortOrder.kt` | ユーザー投稿動画・マイリスト・プレイリスト向け共通ソート順序定義＆ソート拡張 |
| `VideoSummary.kt` | 一覧・検索・ランキングカード共通の動画サマリモデル（表示フォーマッタ付き） |

### 4.2 Repository 契約・UseCase・ユーティリティ (`domain/repository/`, `domain/usecase/`, `domain/util/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `domain/repository/AuthRepository.kt` | アカウント認証・セッション監視契約インターフェース |
| `domain/repository/AppUpdateRepository.kt` | GitHub Releases からの最新リリース取得契約インターフェース |
| `domain/repository/CloudLibraryRepository.kt` | クラウド一覧の取得・編集・変更通知（`cloudMutations`）と投稿者動画・フォロー関係の取得契約 |
| `domain/repository/DownloadRepository.kt` | オフライン保存一覧・容量・削除契約 |
| `domain/repository/InteractionRepository.kt` | いいね・コメント・ニコる・フォロー・クラウド履歴契約 |
| `domain/repository/LibraryRepository.kt` | 端末視聴履歴・ローカルプレイリスト・検索履歴契約 |
| `domain/repository/PlaybackStatsStore.kt` | 日別・動画別視聴統計の差分加算・期間集計・削除保存契約 |
| `domain/repository/WatchHistorySyncRepository.kt` | クラウド視聴履歴の取り込み・差分同期・設定管理契約 |
| `domain/repository/WatchHistorySyncScheduler.kt` | 視聴履歴の定期同期予約・解除契約および自動同期ポリシー |
| `domain/repository/ThemeRepository.kt` | テーマ・初期ホームタブ設定契約 |
| `domain/repository/VideoRepository.kt` | 動画詳細・ストリーム・コメント・過去ログ・検索・おすすめ・タグ操作契約 |
| `domain/session/AccountSessionTracker.kt` | アカウント交代・ログアウト・再ログインの世代追跡と送信前セッションガード (`SessionRequestGuard`, `SessionMismatchException`) |
| `domain/usecase/OfflinePlaybackResolver.kt` | ローカル保存済み映像・音声・ローカル HLS・コメント JSON を解決して再生データ化する UseCase |
| `domain/usecase/SyncWatchHistoryUseCase.kt` | 手動・起動時・定期で共通利用する視聴履歴同期ユースケース |
| `domain/util/DateTimeFormatters.kt` | スレッドセーフかつ高効率な日時・再生時間フォーマットユーティリティ（`formatEpochMillisToDateTime` / `formatDurationSeconds` / `formatDurationMs`） |
| `domain/util/NicoUrlParser.kt` | ニコニコ URL・ID・共有テキスト（動画 / ショート / ユーザー / マイリスト / シリーズ / `?from=` 秒数）と検索欄単独一致パーサー |
| `domain/util/NicoUrlStartTime.kt` | 外部 `ACTION_VIEW` / `ACTION_SEND` 解析経路の分離 (`resolveExternalNicoIntent`) および安全な開始時刻パース (`parseNicoStartMs`) |
| `domain/util/NicoVideoId.kt` | 動画 ID 正規表現の単一ソース（`nicoVideoIdPattern` / `nicoVideoIdWordPattern`）およびローカル保存・バックアップ用形式検証 (`isStoredNicoVideoId`) |
| `domain/util/SafeNgRegex.kt` | 設定保存・読込とバックアップ復元で共通の NG 正規表現検証（文字数上限・ReDoS 耐性の静的構造検査とコンパイル） |
| `domain/util/SuspendCatching.kt` | コルーチン `CancellationException` を握りつぶさず再スローする安全な `suspendRunCatching` |

---

## 5. プレイヤー・弾幕・ジェスチャーエンジン (`player/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `PlaybackEngine.kt` | ViewModel・UI ヘルパー向けの最小再生エンジンインターフェース（テストダブル注入可能、再試行時の統計セッション維持用 `stopPreservingPlaybackStatsSession` を含む） |
| `NicoPlaybackSourceBuilder.kt` | Domand HLS 再生用 `HlsMediaSource` ビルダー |
| `NicoHlsHttp.kt` | HLS の全リソース要求を許可済み HTTPS 配信先に限定し、`domand_bid` Cookie を Domand 配信先だけへ送る OkHttp クライアント |
| `NicoPlaybackTransitionGuard.kt` | 動画切替 `Transitioning` 状態機械と `transitionToken` 世代ガード、再生イベント通知 |
| `NicoPlaybackManager.kt` | `PlaybackEngine` 実装の Media3 `ExoPlayer` ラッパー。HLS/ローカル再生準備・サービス起動統制・再生速度・リピート・AudioFocus 共存・進捗監視・`PlaybackSnapshotStore` 同期・視聴統計記録へのイベント橋渡しを統合制御 |
| `NicoPlaybackSessionControlDelegate.kt` | `NicoPlaybackManager` の切替ガードと停止処理を MediaSession 経路へ公開する委譲実装 |
| `PlaybackStatsPlaybackBridge.kt` | 確定済み再生元 ID と同一動画の再試行／再準備時のセッション維持を判定し、再生イベントを視聴統計記録担当へ橋渡しするヘルパー |
| `PlaybackSnapshotStore.kt` | 200ms ポーリングを除外した再生状態スナップショット（`PlaybackSnapshot`）の保持・重複排除公開ストア |
| `PlaybackCommandDispatcher.kt` | Main スレッド統一と `MediaController` 優先でウィジェット等からの再生操作・サービス起動を集約するディスパッチャ |
| `PlaybackCommandPolicies.kt` | ウィジェット後処理結果判定・トグル/シーク目標位置計算・`Transitioning` 中操作判定を集約するポリシーヘルパー |
| `LocalMediaSourceFactory.kt` | ローカル保存 HLS / 動画・音声ファイルから `mediaId` 付き `MediaSource` を構築するヘルパー |
| `SleepTimerManager.kt` | スリープタイマー（15/30/60 分・動画終了時停止）制御マネージャー |
| `model/PlaybackState.kt` | 再生状態を表す `PlaybackState` シールドインターフェース（`Idle`, `Buffering`, `Ready`, `Ended`, `Error`） |
| `model/PlaybackSnapshot.kt` | 外部 UI（ウィジェット等）向けの不変再生状態・メタデータスナップショットモデル |
| `danmaku/DanmakuAreaMode.kt` | 弾幕表示領域モードのプレイヤー層エイリアス |
| `danmaku/DanmakuConfig.kt` | 16:9 (`683×384`) / 9:16 仮想キャンバス座標系・公式基準行高/臨界改行・スクロール/猶予時間定数 |
| `danmaku/DanmakuScaleMetrics.kt` | 文字倍率・速度倍率の正規化、臨界改行縮小・`ender`/`full` 幅上限、`@秒数` 表示時間計算ヘルパー |
| `danmaku/DanmakuTextMeasurer.kt` | Android `Paint.measureText` によるスレッド安全な実フォント幅計測ファクトリ |
| `danmaku/DanmakuFontRegistry.kt` | 弾幕描画・計測で共有する `Typeface` スナップショットと `revision: StateFlow<Long>` レジストリ |
| `danmaku/DanmakuCollisionPlacer.kt` | `NAKA` 連続 Y 空き探索（追い越し回避）および固定 `UE`/`SHITA`（`200ms` 終了猶予）衝突判定ヘルパー |
| `danmaku/DanmakuRenderItem.kt` | 事前計算済み弾幕アイテムおよび適用済み倍率を考慮した時刻・倍速別仮想 X 座標計算ロジック |
| `danmaku/DanmakuLayoutEngine.kt` | `isInvisible` 除外・安定整列・寸法計算・`DanmakuCollisionPlacer` 呼び出し・描画レイヤー順整列エンジン |
| `danmaku/DanmakuRenderPipeline.kt` | 全 7 生成経路の共通 NG フィルタ＋レイアウト構築および非同期再計算の世代・設定照合ヘルパー |
| `danmaku/DanmakuCanvas.kt` | 動的二分探索窓と位置取得ラムダで事前計算済み寸法をゼロアロケーション描画する Canvas |
| `gesture/PlayerGestureState.kt` | ジェスチャー操作中のオーバーレイ HUD 状態定義 |
| `gesture/PlayerGestureBox.kt` | タップ・ダブルタップシーク・長押し 2.0x 倍速・左右上下ドラッグ輝度/音量調整・下スワイプ最小化・中央縦スワイプ全画面切替コンテナ（`hudOverlay` スロット注入） |
| `gesture/PlayerGestureZoneUtils.kt` | 中央縦スワイプ領域判定・ドラッグ許可モード判定の純粋ヘルパー関数群 |
| `PlaybackQueueBridge.kt` | 再生キューの前後スキップ操作と有効状態を MediaSession 側へ仲介するブリッジ |
| `service/PlaybackSessionControlDelegate.kt` | MediaSession 経由操作・公開状態を動画切替中に調停するための委譲インターフェース |
| `service/QueueCommandMerger.kt` | OS/MediaSession コマンド合成（純粋 Kotlin）およびリスナー差分通知レジストリ |
| `service/ForwardingPlayerListener.kt` | Media3 `Player.Listener` の全 Java default メソッドを欠落なく委譲する基底プロキシ |
| `service/QueueAwareSessionPlayer.kt` | 共有 `ExoPlayer` の非所有 `ForwardingPlayer` ラッパー（全面 Listener 委譲・仮想状態差分通知・前後コマンド公開・位置/尺保護） |
| `service/SessionStateDiffEmitter.kt` | `QueueAwareSessionPlayer` 向けの仮想再生状態差分比較・リスナー別重複抑止レジストリ・通知ブリッジ |
| `service/HycoPlaybackService.kt` | Media3 `MediaSessionService`。バックグラウンド再生・メディア通知を提供する Foreground Service（`ui.widget` への逆依存なし） |
| `service/HycoMediaNotificationProvider.kt` | カスタムメディア通知および Xiaomi HyperOS 3 スーパー島（`miui.focus.param.media`）連携プロバイダー |

---

## 6. UI レイヤー (`ui/`)

### 6.1 アクティビティ・メインシェル・共通 (`ui/`, `ui/main/`, `ui/common/`, `ui/setup/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `ui/MainActivity.kt` | アプリの `ComponentActivity`。Deep Link / `ACTION_SEND` 処理、PiP 状態通知、Edge-to-Edge 制御を行う |
| `ui/ThemeStartupState.kt` | 起動時のテーマ読込状態（`Loading` / `LoadError` / `Success` + 監視中断・再試行状態）・初回専用草稿状態・固定エラー文言・再試行定数定義 |
| `ui/MainThemeObserver.kt` | `themeSettingsStrict` の世代管理監視・正常取得後 IOException の有限待機自動再購読・手動再試行・初回保存競合保護を担うコーディネーター |
| `ui/MainViewModel.kt` | `MainThemeObserver`・`ThemeRepository`・`PlayerPreferencesDataSource` と連携したアプリ全体のテーマ管理・初回確定・ジェスチャー・ショートタブ設定管理 |
| `ui/common/ExternalWebLink.kt` | 外部リンクの `http`/`https`・ホスト検証および安全な外部ブラウザ起動ヘルパー |
| `ui/common/WatchedTagActions.kt` | タグウォッチ追加/解除を動画詳細・検索結果から共有利用する `LocalWatchedTagActions` と `ProvideWatchedTagActions` |
| `ui/common/AppVersionHelper.kt` | インストール済みアプリの `versionName` 取得共通ヘルパー |
| `ui/common/AppUpdateController.kt` | 起動時 24h クールダウン自動チェック・手動確認・APK 直接 DL ＆ 4 方式インストール制御を司るアプリ共有コントローラー |
| `ui/common/AppUpdateUiModels.kt` | アップデート適用フェーズ状態 (`AppUpdatePhase`, `toAppUpdatePhase`)・`AppUpdateUiState`・未適用バージョン抽出・進捗表示フォーマット |
| `ui/common/BoundedSummaryCache.kt` | 最大保持件数 500 件の LRU 動画補完メモリキャッシュ（スレッドセーフ・無効化 API 付き） |
| `ui/common/DanmakuSettingsOptions.kt` | 弾幕設定画面・プレイヤー設定パネルで共有する文字サイズ・速度・同時表示上限の選択肢定数 |
| `ui/common/EndlessScrollEffect.kt` | 6 画面共通の `LazyColumn` 末尾スクロール自動追加読込判定（`shouldAutoLoadMore`）および `EndlessScrollEffect` |
| `ui/common/HycoAsyncImage.kt` | サムネイル画像のロード・重複リクエスト排除・LRU メモリ容量の取得と削除 |
| `ui/common/HycoImageDownloadGuard.kt` | 画像読込の HTTPS 検証・8 MiB サイズ制限（申告長＋実読込長）・同時取得セマフォ上限（6並列）ガード |
| `ui/common/HycoFollowButton.kt` | 視聴画面投稿者カードとユーザー詳細画面で共有するフォロー／フォロー中トグルボタン |
| `ui/common/HycoUrlShareSheet.kt` | 動画・ショート・ユーザー・マイリスト・シリーズのネイティブ共有シート＆クリップボードコピー機能（`?from=` / `nicovideo.gay` 置換対応） |
| `ui/common/LoginNavigation.kt` | 画面階層を問わずルートの `LoginSheet` を開くための `LocalLoginLauncher` CompositionLocal |
| `ui/common/NotificationPermissionCoordinator.kt` | 再生・保存導線ごとの `POST_NOTIFICATIONS` 権限説明ダイアログ・セッション内重複抑止コーディネーター |
| `ui/common/video/VideoItemActionContract.kt` | 動画カード共通アクションシートの契約（`VideoCardContextAction`, `VideoItemActionRequest`, `LocalVideoItemActionDispatcher`）および標準アクション解決純粋関数 |
| `ui/common/video/VideoItemActionSheet.kt` | 動画プレビューヘッダー・再生キュー・あとで見る・マイリスト／プレイリスト・DL・投稿者・共有・固有操作を表示する共通アクションボトムシート |
| `ui/common/video/VideoItemThumbnail.kt` | `VideoItemCard` 用のサムネイル・再生時間・進捗バー・選択チェック表示 |
| `ui/common/video/VideoItemCard.kt` | 動画一覧・検索結果・ランキング・ライブラリ共通の動画カード（右上ケバブ `⋮`・長押しメニュー・進捗バー・4大指標対応） |
| `ui/common/video/CollectionDetailState.kt` | マイリスト・シリーズ・投稿者詳細ドリルダウン共通の取得/並び替え/エラー状態管理および再試行 UI |
| `ui/common/video/VideoSortSelector.kt` | 動画一覧向けソートバー（`enabled` 制御対応）およびソート選択ボトムシート |
| `ui/common/video/VideoTagChipGroup.kt` | 通常・全画面・ショート共通のタグ欄と、長押しメニュー・単発追加・編集シートの起動 |
| `ui/common/video/VideoTagChips.kt` | 折り返し一覧のタグチップと追加チップ。ロック鍵と大百科「百」バッジを表示 |
| `ui/common/video/VideoTagDialogs.kt` | タグ長押しの検索・大百科・投稿者向けロック/解除・削除確認と単発追加ダイアログ |
| `ui/common/video/VideoTagActions.kt` | タグ操作コールバックと送信・進捗・結果の状態モデル |
| `ui/common/video/VideoTagEditSheet.kt` | 改行区切りの連続追加、行単位操作、複数選択の一括操作と結果を表示する編集シート |
| `ui/common/video/VideoTagEditOperations.kt` | 通常・ショート共通の権限チェックと順次編集の進捗・部分成功の表示文言 |
| `ui/setup/FirstLaunchHost.kt` | 起動時の読込エラー／初回／メイン切替ゲート（`ThemeStartupGate`）と初回専用ライブプレビュー境界（`FirstLaunchHost`） |
| `ui/setup/FirstLaunchScreen.kt` | `HycoOverlayHost` を備え、テーマ選択・任意のホームタブ編集・操作ガイド入口を統合する初回画面 |
| `ui/setup/ThemeObservationRetryBanner.kt` | 正常取得後のテーマ監視中断時に現在の画面を置き換えずに再試行導線を提供する非破壊バナー |
| `ui/setup/ThemeSetupLoadErrorScreen.kt` | 起動時の設定読込失敗時に暫定値を保存せず再試行を案内する画面 |
| `ui/setup/ThemeSetupScreen.kt` | 初回起動時の HyperOS / Material You テーマ選択画面 |
| `ui/guide/OperationGuideModel.kt` | 操作ガイド全6項目の安定 ID・入口区分・ジェスチャー設定別の説明文定義 |
| `ui/guide/OperationGuideTags.kt` | 操作ガイド画面・シート・デモ制御用の安定 testTag 定数 |
| `ui/guide/GuideDemoStaticPreview.kt` | 操作ガイドの静止図プレビュー（内部疑似要素はフォーカス対象外） |
| `ui/guide/GuideDemoVisibility.kt` | デモ描画領域と `LazyColumn` ビューポートの交差可視率・最小自動スクロール量算出・セッション別座標レジストリ |
| `ui/guide/GuideDemoAutoScroll.kt` | 初回展開・手動再実演で共用する可視率スナップショット取得と手動ドラッグ優先の最小自動スクロール補助 |
| `ui/guide/GuideDemoPlaybackState.kt` | 操作デモ再生フェーズ・不変スナップショット（保留再実演要求を含む）・動きの軽減判定関数 |
| `ui/guide/GuideDemoPlaybackController.kt` | 単一再生・世代管理・セッション管理・可視率ヒステリシス・手動再実演の保留/取消・画面外/背景/他シート停止を担う純粋状態機械 |
| `ui/guide/GuideDemoTimeline.kt` | デモ 1〜3（ホーム編集・長押し 2×・全画面切替）の再生時間と純粋タイムライン計算 |
| `ui/guide/GuideDemoTimelineSecondary.kt` | デモ 4〜6（再生キュー・オフライン保存・設定検索）の純粋タイムライン計算 |
| `ui/guide/GuideDemoAnimationScale.kt` | システムアニメーション倍率のライブ監視（倍率 0 以下の静止図切替専用） |
| `ui/guide/GuideDemoPrimitives.kt` | テーマ連動の架空動画背景・指マーカー・波紋・状態チップ共通描画部品 |
| `ui/guide/GuideHomeTabDemo.kt` | ホーム上部タブのドラッグ並べ替え・保存操作デモ |
| `ui/guide/GuidePlayerDemo.kt` | 再生中の長押し 2 倍速（1.25× 復帰）および全画面スワイプ＋モード別補足図デモ |
| `ui/guide/GuideQueueOfflineDemo.kt` | 再生キュー「次に再生へ移動」およびオフライン保存（操作例）デモ |
| `ui/guide/GuideSettingsSearchDemo.kt` | 設定検索（IME なし・表示文字列のみ）の操作デモ |
| `ui/guide/GuideDemoHost.kt` | `Animatable` による 1 回再生・再コンポジション局所化・停止/再実演制御ホスト（`demoFrame` 実測タグ付き） |
| `ui/guide/OperationGuideContent.kt` | 初期全閉じ・同時展開1件までの共通操作ガイド一覧 |
| `ui/guide/OperationGuideSheet.kt` | 初回・設定共通の操作ガイドボトムシート（閉鎖時初期化・初回/再実演共通の最小自動スクロール） |
| `ui/main/MainTab.kt` | ボトムナビゲーションタブ定義（ホーム / 検索 / ショート / ライブラリ / 設定） |
| `ui/main/MainShellTopBar.kt` | 各タブに対応したヘッダーバー（ホームはアイコン＋ロゴ表示） |
| `ui/main/MainShellScreen.kt` | メイン画面骨格。画面切替・全画面制御・Deep Link 遷移・タブ内サブナビゲーションおよび動画アクションホスト連携を統括 |
| `ui/main/MainShellPlaybackActions.kt` | 通常・ショート・プレイリスト・コレクションキュー付き再生・タグ検索アクションの統括ホルダー |
| `ui/main/MainShellVideoActionHost.kt` | `HycoOverlayHost` 内側で `LocalVideoItemActionDispatcher` を供給し、`VideoItemActionSheet`・`AddToPlaylistSheet`・`HycoUrlShareSheet` を統括する単一ルートホスト |
| `ui/main/MainShellOverlayHelpers.kt` | `MainShellScreen` のタグ検索ジャンプ・ショート連携・`MainTab` サニタイズ補助関数群 |
| `ui/main/MainShellPlayerOverlays.kt` | 展開プレイヤーシートとドラッグ移動可能ミニプレイヤーのオーバーレイホスト |
| `ui/main/MainShellAuxiliaryOverlays.kt` | ショート全画面オーバーレイ、ユーザー/マイリスト/シリーズ詳細シート、およびアップデート案内シートのホスト |
| `ui/main/AppUpdateSheet.kt` | Morphe 風タイムライン＆ヘッダー＋更新適用コントロールを備えた更新案内ボトムシート |
| `ui/main/AppUpdateInstallControls.kt` | 4 方式切替チップ・進捗バー・中止・権限画面/標準方式フォールバック操作領域 |
| `ui/main/AppUpdateCategoryCard.kt` | タイムライン本文およびカテゴリ別変更点カード（新機能 / 修正 / 最適化・改善、5 件超折りたたみ対応） |

### 6.2 デュアル・デザインシステム (`ui/designsystem/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `HycoColorScheme.kt` | HyperOS / Material You 共通のセマンティックカラースキーム定義 `HycoColorScheme`（`onPrimary`・動画上 HUD トークン `overVideo*` 含む）・`HycoTheme` アクセサ |
| `HycoDarkThemeScope.kt` | 組成ツリーを破棄せず `isFullscreen` 等に応じて局所的にダーク配色と `LocalIsDarkTheme` を適用するスコープラッパー |
| `HycoTheme.kt` | `MiuixTheme` と `MaterialTheme` をシームレスに統合・切替し `LocalIsDarkTheme` を提供するルートテーマラッパー（プライマリ青 `0xFF007AFF`） |
| `HycoThemeSchemes.kt` | HyperOS・Material You・AMOLED 5 階層・Glance ウィジェット用の全カラースキーム生成ヘルパー群 |
| `HycoTypography.kt` | HyperOS (`MiuixTheme.textStyles`) / Material You (`MaterialTheme.typography`) 統合タイポグラフィトークン・マッピング |
| `components/HycoBlur.kt` | API 33+ ライブブラー公開 API・`resolveChromeBlurMode` 状態解決・API 26〜32 半透明フォールバック／遮蔽時不透明制御 |
| `components/HycoBlurApi33.kt` | `@RequiresApi(33)` で隔離された `miuix-blur`（`LayerBackdrop` / `textureBlur` / `BlurColors`）呼び出し実体 |
| `components/HycoBounceModifier.kt` | タップ押下時の物理スプリングバウンスおよび長押し（Haptic 付き）対応 `Modifier.hycoBounceClick` |
| `components/HycoButtons.kt` | デュアルテーマ共通ボタン・アウトラインボタン・テキストボタン（`HycoButton`, `HycoTextButton`） |
| `components/HycoCard.kt` | HyperOS（スクワークル）と Material You（M3 カード）を自動切替するカード（`onLongClick`・`contentPadding` 指定対応） |
| `components/HycoControls.kt` | 共通スイッチ `HycoSwitch` および `internal` M3 設定行ヘルパー `HycoPreferenceRow` |
| `components/HycoDatePickerDialog.kt` | 過去ログ日付選択用 M3 `DatePicker` / `DatePickerDialog` 隔離ラッパー |
| `components/HycoDialog.kt` | 常駐 `visible` 契約の共通ダイアログ群（`HycoAlertDialog`, `HycoCustomDialog`、`LocalInOverlaySheet` 提供） |
| `components/HycoDivider.kt` | デュアルテーマ共通区切り線（`HycoHorizontalDivider`, `HycoVerticalDivider`） |
| `components/HycoDropdownPreference.kt` | `OverlayDropdownPreference` / M3 `DropdownMenu` 切替ドロップダウン設定行＋純粋選択インデックス解決関数 |
| `components/HycoIcon.kt` | デュアルテーマ共通アイコン描画（`HycoIcon`） |
| `components/HycoIconButton.kt` | デュアルテーマ共通アイコンボタン（`HycoIconButton`） |
| `components/HycoInputs.kt` | 共通テキスト入力フィールド・フィルターチップ（`HycoTextField`・`isObscured` 対応, `HycoFilterChip`） |
| `components/HycoSecureWindowEffect.kt` | 認証画面表示中に限定して対象 `Window` の `FLAG_SECURE` を参照カウント管理・復元する効果 |
| `components/HycoMaterialTwoStageSheet.kt` | Material You 用の二段階・自由高さ調整ボトムシート本体（`Dialog` + `MutableTransitionState` 閉鎖アニメ同期） |
| `components/HycoNavigation.kt` | 共通 TopAppBar・BottomBar・アイコンペア定義 `HycoNavIcon` |
| `components/HycoOverlayHost.kt` | 単一ルート `MiuixScaffold` による最前面オーバーレイ統合ホスト・`HycoAnimatedOverlaySlot`・表示数追跡 |
| `components/HycoPreferences.kt` | `miuix-preference` 準拠の設定セクション見出し・カードグループ・スイッチ/アロー/情報設定行・区切り線ラッパー群 |
| `components/HycoProgress.kt` | 共通円形・線形進捗インジケータ（`HycoProgressIndicator`, `HycoLinearProgressIndicator`） |
| `components/HycoPullToRefresh.kt` | `MiuixPullToRefresh` と M3 `PullToRefreshBox` を統合した Pull-to-Refresh コンテナ |
| `components/HycoScaffold.kt` | 共通 Scaffold ラッパー（`popupHost = {}` でルート `HycoOverlayHost` へ委譲） |
| `components/HycoSheet.kt` | 常駐 `visible` 契約・IME/ナビゲーションバー対応の共通モーダルボトムシート `HycoModalBottomSheet`（`allowPartialExpand` 対応） |
| `components/HycoSheetHeader.kt` | 可変高さシート向けの共通ドラッグハンドル＆タイトルバー行部品（`TwoStageSheetHeader`, `SheetTitleBarRow`） |
| `components/HycoSheetHeightMath.kt` | 自由高さシートの高さ境界・フリー停止／フリックスナップ・回転比率再計算・Dim 算出純粋関数群 |
| `components/HycoSurface.kt` | デュアルテーマ共通サーフェス（`HycoSurface` クリック／非クリック版、前景色・`LocalContentColor` 同期） |
| `components/HycoTwoStageSheet.kt` | HyperOS 向け「動画が見える初期中間高さ（縦 60% / 横 64%）・調整幅 38%〜94%」自由高さ調整ボトムシート UI |
| `components/HycoTwoStageSheetState.kt` | 自由高さシートの同期ドラッグ・単一アニメーション・ネストスクロール連携を管理する `TwoStageSheetController` |
| `components/HycoSlider.kt` | デュアルテーマ共通スライダー `HycoSlider` および `SliderPreference` 対応 `HycoSliderPreference` |
| `components/HycoTabs.kt` | 等幅／可変長横スクロールピル対応の共通タブバー `HycoTabRow` |
| `components/HycoText.kt` | デュアルテーマ共通テキスト描画（`HycoText` `String` / `AnnotatedString` 版） |
| `components/PastCommentDatePickerUtils.kt` | 過去ログ日付ピッカー用の JST 境界・年範囲計算純粋ロジック（JVM テスト対象） |
| `icons/HycoIcons.kt` | 全画面共通のセマンティックアイコンレジストリ `HycoIcons` |
| `icons/HycoMaterialIconMap.kt` | Material You 向け `Icons.Rounded.*` マッピング定義 |
| `icons/HycoMiuixIconMap.kt` | HyperOS 向け `MiuixIcons.*` マッピング定義 |

### 6.3 ホーム画面 (`ui/home/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `HomeViewModel.kt` | おすすめ・ランキング（期間切替）・フォロー新着（カーソル追加読込）・ショートフィードの状態管理 |
| `HomeTabsUiState.kt` | ホーム上部タブの表示一覧・選択状態モデル、配置継続監視、初回/変更時の遷移解決 |
| `HomeSessionOperations.kt` | `AccountSessionTracker` によるホーム画面セッション監視・個人化フィード初期化・フォロー補完拡張 |
| `HomeTabBar.kt` | 表示設定に基づく上部タブ列（1件時は省略）と配置読込失敗時の再試行バナー |
| `HomeRankingContent.kt` | ホーム「ランキング」タブの動画 ID 直接入力・ジャンル/期間選択・ランキング一覧 UI |
| `HomeScreen.kt` | ホーム画面タブ状態解決・フィードコンテナ |
| `HomeRecommendFeedView.kt` | パーソナライズ「おすすめ」フィード（おすすめタグ抽出・理由タグ付きカード） |
| `HomeFollowFeedView.kt` | フォロー中投稿者の新着動画フィード＆共通ヘッダー更新ボタン `HomeRefreshButton` |
| `HomeTagWatchOperations.kt` | タグウォッチ状態管理・既存タグ検索 API 再利用・ページネーション・追加/削除/並び替え拡張 |
| `HomeTagWatchView.kt` | ホーム「タグ」タブ画面（タグチップ行・並び替えチップ・無限スクロール・空状態） |
| `HomeTagWatchManageSheet.kt` | タグウォッチの追加・上下並び替え・削除を行う管理ボトムシート |
| `HomeShortsFeedView.kt` | 9:16 縦型 2 列グリッドのショート動画フィード |

### 6.4 検索画面 (`ui/search/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `SearchViewModel.kt` | 動画・タグ・ユーザー・ショート検索、詳細絞り込みの適用、ページネーション、検索履歴・ピン留め管理 |
| `SearchFilterSupport.kt` | 確定した検索条件、詳細絞り込みに対応する対象の判定、一覧の更新状態 |
| `SearchFilterSheet.kt` | キーワード・タグ検索の絞り込みボタンと詳細条件を下書き編集・適用するシート |
| `SearchScreen.kt` | 検索バー・検索対象切替・タグウォッチ追加/解除チップ・ソート連携を備えた検索画面本体 |
| `SearchHistorySection.kt` | 検索履歴・お気に入りタグピン留め・人気タグショートカット表示 |
| `SearchResultsContent.kt` | 検索結果リスト（動画無限スクロール・ユーザー結果・Pull-to-Refresh） |
| `SearchSortSelector.kt` | スナップショット検索 API 準拠 全14項目の並び替えボタン＆ボトムシート |
| `DirectVideoJumpCard.kt` | 検索バーに入力された動画/ユーザー/マイリスト/シリーズ ID・URL への直接遷移カード |
| `UserSearchViews.kt` | ユーザーキーワード検索の結果リスト＆アイテムカード |

### 6.5 ライブラリ・クラウド履歴・オフライン (`ui/library/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `LibraryUiState.kt` | ライブラリタブ種別・履歴サブタブ・マイリストサブタブ・共通選択状態 (`selectionState`)・エラー状態定義 |
| `LibrarySelectionState.kt` | ライブラリ共通の選択対象スコープ (`LibrarySelectionScope`) と `selectedKeys ⊆ visibleKeys` 不変条件管理 |
| `LibrarySelectionBar.kt` | ライブラリ共通の選択モード操作バーと確認ダイアログコンポーネント |
| `LibraryBatchDeleteOperations.kt` | クラウド以外を含む選択状態遷移・単体/一括 DL 安全削除 (`deleteSingleDownload`, `deleteSelectedDownloads`)・完了メッセージ整形拡張 |
| `LibraryBatchConfirmController.kt` | 全 8 画面共通の確定時再照合 (`resolveBatchConfirmAction`, `LibraryVerifiedBatchConfirmDialog`) と 6 段階 Back 優先順位判定 |
| `LibraryViewModel.kt` | 端末履歴・ローカルプレイリスト・ダウンロードを管理し、監視中の保存一覧から完了項目の合計容量を集計する |
| `LibraryBatchDownloadOperations.kt` | クラウド・ローカル一括保存のスナップショット対象/世代照合と予約実行拡張 |
| `LibrarySessionOperations.kt` | 大分類タブ切替・セッション切替時の進行中クラウド Job キャンセル・クラウド状態初期化拡張（ローカル資産維持） |
| `LibraryCloudHistoryOperations.kt` | `LibraryViewModel` のクラウド視聴/いいね履歴・要求世代照合・同期キャンセル解除・追加読込手動再試行拡張 |
| `LibraryCloudNicoruHistoryOperations.kt` | `LibraryViewModel` のクラウド「ニコられた」「ニコった」履歴および投稿者フィルタ切替拡張 |
| `LibraryCloudMylistOperations.kt` | `LibraryViewModel` の公式「あとで見る」「マイリスト」取得・詳細切替/キャンセル・一覧/詳細エラー状態管理拡張 |
| `LibraryCloudMylistRetryOperations.kt` | `LibraryViewModel` の「通常更新」「失敗要求の再試行」「並び順変更」を分離して扱う拡張 |
| `LibraryScreen.kt` | ライブラリ画面本体（サブタブ切替・プレイリスト作成ダイアログ） |
| `LibraryTabContainers.kt` | 履歴統合コンテナおよびマイリスト統合コンテナ |
| `WatchHistoryViews.kt` | 端末視聴履歴一覧（進捗率・経過時間表示・個別/全削除） |
| `PlaylistViews.kt` | ローカルプレイリスト一覧・新規作成・削除確認・共用の改名ダイアログ。確認画面に対象の名前を表示し、確定時だけ削除する |
| `PlaylistDetailView.kt` | ローカルプレイリスト詳細（連続再生・シャッフル・ソート・動画削除・手動順編集） |
| `LocalPlaylistReorderHelper.kt` | 範囲を検査した動画の位置移動と並び順の連番付与 |
| `MylistEditorDialog.kt` | 公式マイリストの作成と編集で共用する名前・説明・公開設定の入力シート |
| `BatchDownloadSheet.kt` | 各リストで共用する一括保存の件数確認・保存種別選択シート |
| `DownloadViews.kt` | オフラインダウンロード一覧の使用容量表示、検索、絞り込み、個別削除 |
| `DownloadListFilter.kt` | タイトル・投稿者・動画 ID と保存種別・進行状態による純粋な絞り込み |
| `DownloadItemCard.kt` | 個別ダウンロード項目の進捗バー・ステータス・再生・削除操作を表示するカード。削除ボタンで対象名を確認し、確定時だけ削除する |
| `CloudHistoryPagingComponents.kt` | クラウド履歴共通スキャフォールド、`pagingFooterItem`（手動再試行付き）、`CloudEmptyErrorState`/`CloudInlineErrorBanner` |
| `CloudHistoryViews.kt` | クラウド視聴履歴（再生位置レジューム付き・選択一括削除対応）ビュー |
| `CloudLikeHistoryView.kt` | いいね履歴（お礼メッセージ確認・解除・選択一括解除対応）ビュー |
| `LibraryCloudBatchDeleteOperations.kt` | クラウド一括削除・解除の全 12 ケース分類・`Retry-After`・429 自動取得抑止・`CloudBatchCoordinator`（Cookie 非露出・操作 ID 所有権） |
| `LibraryCloudBatchActions.kt` | `LibraryViewModel` 向けの 5 画面クラウド一括削除・解除アクション拡張（`UNDISPATCHED`・キャンセル部分反映・再取得一元連携） |
| `LibraryCloudSingleActions.kt` | `LibraryViewModel` 向けのセッション世代必須付きクラウド単体削除 6 操作・マイリスト CRUD 統一排他アクション拡張 |
| `LibraryCloudReloadOperations.kt` | 別画面の追加通知と一覧の更新要求を管理。排他中は要求を保持し、再取得時は429の待機期限と401・403・通信障害の抑止を判定する |
| `CloudNicoruHistoryViews.kt` | ニコられた履歴・ニコった履歴の統合一覧ビュー |
| `CloudNicoruHistoryCard.kt` | ニコられた/ニコった 1件分のコメントカード（時間ジャンプ・注目バッジ・ニコる解除） |
| `CloudLibraryViews.kt` | 公式マイリスト一覧ビュー（作成ダイアログ含む） |
| `WatchLaterListView.kt` | 公式「あとで見る」一覧ビュー（ソート・キュー付き再生・一括保存・削除対応） |
| `CloudMylistDetailView.kt` | 公式マイリスト詳細ビュー（ソート・キュー付き連続再生・削除済み行管理・アイテム削除） |
| `DeletedCollectionItemCard.kt` | 自分用クラウド一覧における削除済み行の管理専用カード（単体・一括削除のみ許可し再生・保存対象から除外） |
| `MylistDetailSheet.kt` | Deep Link や概要欄リンクから単体マイリストを直接表示するボトムシート（キュー付き再生対応） |
| `LibraryWatchHistorySyncOperations.kt` | `LibraryViewModel` 向けのクラウド視聴履歴手動取り込み・中止・進捗購読操作 |
| `LibraryWatchHistoryQueryOperations.kt` | `LibraryViewModel` 向けの端末視聴履歴検索・絞り込み・並び替え非同期再計算操作 |
| `WatchHistoryImportSheet.kt` | クラウド視聴履歴取り込み確認ダイアログ・進捗/結果バナー |
| `WatchHistorySearchBar.kt` | 端末視聴履歴の検索欄・並び替え・絞り込みチップバーおよび並び替えシート |
| `WatchHistoryFilterSheet.kt` | 端末視聴履歴の 5 軸絞り込み（種類・進捗・保存状況・期間・由来）シート |
| `WatchHistoryItemMapper.kt` | `WatchHistoryItem` から動画種別を保持した `VideoSummary` への変換マッパー |

### 6.6 通常・全画面・ミニプレイヤー (`ui/player/`)

#### 状態管理・ViewModel・操作拡張
| ファイル | 役割・概要 |
| :--- | :--- |
| `PlayerUiState.kt` | 展開/ミニ状態・動画詳細・弾幕・NG・画質/速度・キュー・いいね/フォロー・タイマー・レジューム設定・ストーリーボード等のプレイヤー全体 UI 状態 |
| `PlayerViewModel.kt` | 動画読み込み・`PlaybackEngine` 再生・コメント取得・レジューム保存を司る中核 ViewModel |
| `PlaybackRequestCoordinator.kt` | 再生開始・失敗時再試行・画質変更の世代と最新要求を調停する純粋 Kotlin コーディネーター |
| `PlayerQualityAndRetryOperations.kt` | オンライン再生初期化・初回失敗後リトライ・画質切替調停（最新位置/`playWhenReady`/非破壊通知）拡張 |
| `PlayerSessionOperations.kt` | セッション切替時のマイリスト／リアクション／タグ／コメント入力世代リセットおよび設定 Flow 購読拡張 |
| `PlayerPlaybackControls.kt` | ジェスチャー・ダブルタップ秒数・弾幕/NG・音声共存・自動 PiP・レジューム ON/OFF・オフライン保存拡張関数群 |
| `PlayerQueueControls.kt` | 再生キュー操作（シート開閉・プラン付き置換起動・前後/任意スキップ・上下並び替え・削除・クリア・`queueVideo`・世代保護付きメタデータ補完）拡張関数群 |
| `PlaybackQueueOperations.kt` | `PlayerUiState.playbackQueue` 向けの挿入・追加・並び替え・削除・前後ナビゲーション算出・サマリ合成純粋関数および `PlayerQueueActions` |
| `PlaybackQueueBuilder.kt` | 表示済み一覧からショート・空ID・重複を除外して初期サマリー付きキュープランを生成する純粋ビルダー |
| `PlayerPlaybackTransitions.kt` | キュー所有権別の開始時保持/解除・動画終了時優先順位・READY 到達後進捗保存・メタデータ世代ガード拡張 |
| `PlayerExternalStopOperations.kt` | OS STOP (`ExternalStopSnapshot`) の停止前位置同期保存および `closePlayer()` 共通のプレイヤー閉鎖状態初期化拡張 |
| `PlayerInteractionOperations.kt` | いいね送信/解除・お礼メッセージ・フォロー状態同期操作拡張（世代＋動画 ID ガード付き） |
| `PlayerCommentOperations.kt` | コメント投稿（0ms 仮反映）・削除失敗時の非破壊的復元操作拡張（世代＋動画 ID ガード付き） |
| `PlayerNicoruOperations.kt` | コメントへのニコる送信/解除操作拡張 |
| `PlayerPastLogOperations.kt` | 指定日時の過去ログコメント取得・最新コメント復帰操作拡張 |
| `PlayerPlaylistOperations.kt` | ローカルプレイリスト・公式マイリスト・あとで見るへの追加操作拡張 |
| `PlayerSeriesOperations.kt` | シリーズ次枠自動再生・5秒カウントダウン制御拡張 |
| `PlayerTagOperations.kt` | 通常・横2ペイン・全画面のタグ操作、オフライン制限、シート内進捗と通常通知、大百科補完 |
| `PlayerOfflinePlaybackHelper.kt` | オフライン動画再生時の擬似 `VideoDetail`・弾幕構築・レジューム復元ヘルパー |
| `PlayerPlaylistHelper.kt` | プレイリスト追加ロジックヘルパー |
| `PlayerQualityResolver.kt` | Wi-Fi / モバイル通信環境に応じた初期画質プリファレンス解決ヘルパー |
| `PlayerRecommendOperations.kt` | 関連動画（レコメンド）非同期取得ヘルパー |
| `PlayerResumeHelper.kt` | 視聴位置保存（`saveCurrentProgress`）および自動レジューム/明示位置シーク判定ヘルパー（`restoreResumePosition`） |

#### プレイヤー画面・サーフェス・全画面・ミニプレイヤー UI
| ファイル | 役割・概要 |
| :--- | :--- |
| `PlayerSheetContent.kt` | 展開・全画面・PiP 時のプレイヤー全体ホスト |
| `PlayerSheetAuxComponents.kt` | `PlayerSheetContent` から分離された横画面ヘッダーバー・最小化／動画切替用プレースホルダー部品 |
| `PlayerSinglePaneLayout.kt` | 縦画面スマートフォン向けの 1 ペイン縦スクロールレイアウト |
| `PlayerTwoPaneLayout.kt` | 画面幅/向きに応じた 2 ペイン / 1 ペイン分岐（`PlayerResponsiveLayout`）および横画面 2 ペインレイアウト |
| `FullscreenPlayerContainer.kt` | 全画面再生時の映像縮小×右サイドパネル展開コンテナおよび `BackHandler` 制御 |
| `FullscreenSidePanel.kt` | 全画面右側のダークサイドパネル本体（「概要 / コメント / 関連動画」切替・いいね/コメ投稿クイック操作） |
| `FullscreenSidePanelHeader.kt` | 全画面サイドパネル上部のタブ・クイック操作・閉じるヘッダー |
| `FullscreenRecommendList.kt` | 全画面サイドパネル内「関連動画」タブの大型 16:9 サムネイル動画リスト |
| `FloatingMiniPlayer.kt` | 画面内をドラッグ移動できる YouTube スタイル 16:9 リアルタイム映像＋弾幕フローティング小窓 |
| `VideoPlayerSurface.kt` | Media3 `PlayerView`・120fps `DanmakuCanvas`・`PlayerGestureBox`・`PlayerGestureHud`・`keepScreenOn` を統合した再生サーフェス |
| `PlayerGestureHud.kt` | 輝度/音量/シークの中央 HUD および長押し 2.0x の画面上部コンパクトピル HUD |
| `VideoPlayerStatusOverlay.kt` | プレイヤーサーフェス上のバッファリング／エラー再試行ステータスオーバーレイ |
| `VideoPlayerControlsOverlay.kt` | シークバー・下部操作・全画面切替・サイドパネル開閉オーバーレイ |
| `VideoPlayerOverlayControls.kt` | 映像オーバーレイの上部操作列および中央再生・前後スキップ操作列 |
| `HycoVideoSeekBar.kt` | 弾幕ヒートマップ波形重ね描画と `hycoSeekBarSemantics`、`SeekBarPreviewPopup` 連携に対応したスマート動画シークバー |
| `StoryboardSheetCache.kt` | 動画単位のオンデマンド取得・前後 1 シート先読み・LRU 最大 6 シートのスプライトシート画像キャッシュと `SeekBarPreviewController` / `launchStoryboardLoad` |
| `SeekBarPreviewPopup.kt` | シークバードラッグ中に指追従・左右端クランプ表示するサムネイルプレビューカード＆時刻ピル（盛り上がり近傍表示付き） |
| `SeekBarAccessibility.kt` | 3 種のシークバーで共有する TalkBack 用 `progressBarRangeInfo`（1% 量子化）・`setProgress`・長さ未確定ガード |
| `InteractiveMiniBottomSeekBar.kt` | コントロール非表示時も直接タップ/ドラッグ可能な画面下端 2.dp シークバー |
| `NextVideoCountdownOverlay.kt` | シリーズ次枠自動再生カウントダウンオーバーレイ |
| `PlayerFeedbackOverlay.kt` | 共有シートおよび操作フィードバック通知バナーオーバーレイ |
| `PlayerPredictiveBack.kt` | Android 14+ 予測型「戻る」スワイプ縮小アニメーション状態管理 |
| `PipHelper.kt` | 動画アスペクト比と明示 `RemoteAction` 付きで Picture-in-Picture モードへ遷移するヘルパー（API `< 31` 自動 PiP / 手動 PiP・`buildValidRational` 共通化） |
| `PipRemoteActions.kt` | HyperOS 4 / Android 17 対応の白単色ベクター `Icon`・状態別 `requestCode` を用いた PiP 3ボタン `RemoteAction` 生成・`RECEIVER_NOT_EXPORTED` 受信ヘルパー |
| `PipAutoEnterPolicy.kt` | API 31+ シームレス自動 PiP の状態算出（`PipAutoEnterSpec`）・`PipRect` 検証・差分 IPC 抑止純粋ロジック |
| `PipAutoEnterCoordinator.kt` | `LocalPipSourceRectReporter`・`reportPipSourceRect`・PiP 操作レシーバーおよび `setPictureInPictureParams`（PiP 中アクション動的更新含む）単一同期コーディネーター |

#### 動画詳細・コメント・設定・共有ボトムシート群
| ファイル | 役割・概要 |
| :--- | :--- |
| `VideoInfoSection.kt` | 動画タイトル・再生/コメ/いいね統計・アクションボタン・投稿者カード・タグ群 |
| `VideoDescriptionCard.kt` | 概要欄カード（動画ID/投稿日時・HTMLリンク直タップ・展開時親作品/子作品表示） |
| `PlayerContentTreeOperations.kt` | レコメンド/コンテンツツリー非同期取得・自動PiP外部URL起動ヘルパー |
| `VideoOwnerCard.kt` | 投稿者アイコン・名前・ID・フォローボタンカード |
| `DescriptionLinkParser.kt` | 概要欄 HTML 装飾解析とインラインタップ（動画ID・タイムスタンプ・ユーザー・マイリスト・シリーズ・外部 URL）生成 |
| `VideoChapterBar.kt` | 概要欄タイムスタンプからチャプターチップ一覧を抽出・表示するバー |
| `ContentTreeSection.kt` | 概要欄展開時に親作品・子作品プレビューを表示するセクション |
| `ContentTreeSheet.kt` | 親作品・子作品全一覧（タブ切替＋無限スクロール）を表示するボトムシート |
| `SeriesSection.kt` | 動画所属シリーズ名および前後動画ナビゲーションカード |
| `PlayerBottomTabs.kt` | 視聴画面下部の「コメント」／「関連動画」タブ切替バー |
| `RecommendVideoSection.kt` | 関連動画一覧セクション |
| `CommentListSection.kt` | NG 適用後の絞り込み、再生位置ハイライトと自動追従、弾幕設定を統合する共通コメント欄 |
| `CommentListHeader.kt` | コメント件数・検索開閉・過去ログ日付選択・設定開閉・追従操作 |
| `CommentListFilterBar.kt` | 再生順・ニコる順・新着順、自コメント抽出、本文検索と空結果の操作 |
| `CommentListHighlightRow.kt` | コメント一覧上部の横スクロール盛り上がり時刻チップ行とピーク算出ヘルパー |
| `CommentListDialogs.kt` | 過去ログバナーと日付選択、NG 登録、コメント削除確認のホスト |
| `CommentRowItem.kt` | ニコるヒートマップ背景・ニコるボタン・長押し NG 登録対応のコメント行アイテム |
| `DanmakuHeatmapHelper.kt` | コメント密度を 60 バケットに集計・平滑化し、盛り上がりピーク抽出・次ピーク選択・波形/マーカー描画を行うヘルパー |
| `DanmakuSettingsPanel.kt` | プレイヤー内で展開する弾幕カスタマイズ＆簡易 NG 設定パネル |
| `CommentInputBar.kt` | コメント一覧下部に配置するコンパクトなコメント入力起動バー |
| `CommentDraftStore.kt` | `(accountKey, videoId)` 単位のコメント下書きストア（送信成功時のみ消去・失敗時保持） |
| `CommentInputSheet.kt` | 未ログイン時の事前ログイン導線とアカウント×動画別下書きを備えたコメント投稿ボトムシート |
| `CommentNgSheet.kt` | コメント長押し時の NG ユーザー/NG ワード登録シート |
| `CommentDeleteDialog.kt` | 自コメント削除確認ダイアログ |
| `PastCommentDatePickerDialog.kt` | 過去ログ日時選択ダイアログおよび過去ログ表示中バナー |
| `PlayerDialogsAndSheets.kt` | プレイヤー上に重なる全シート（設定/プレイリスト追加/投稿者詳細/お礼/コメ投稿）の統合ホスト |
| `PlayerSettingsSheet.kt` | 再生設定ボトムシート本体（再生速度・タイマー・各種オプション・オフライン保存・画質選択） |
| `PlayerSettingsTimerSection.kt` | スリープタイマー（カスタム・+10分延長・解除対応）・音声共存・ホーム時自動 PiP トグルセクション |
| `SleepTimerCustomDialog.kt` | スリープタイマーのカスタム分数入力ダイアログ（1〜180 分・前回値初期表示） |
| `PlayerSettingsPlaybackOptionsSection.kt` | リピート・自動再生・レジューム再生・ジェスチャー・ダブルタップ秒数・`nicovideo.gay` セクション |
| `PlayerSettingsDownloadSection.kt` | 動画＋弾幕 / 音声のみオフライン保存トリガーセクション |
| `PlayerSettingsQualitySection.kt` | 画質一覧選択セクション |
| `AddToPlaylistSheet.kt` | ローカルプレイリスト・公式マイリスト・あとで見るへの保存統合シート |
| `PlaybackQueueSheet.kt` | 再生キューの一覧表示・前後/任意スキップ・1曲リピート・一括クリアを行う `allowPartialExpand = true` モーダルシート |
| `PlaybackQueueItemRow.kt` | `PlaybackQueueSheet` 内の 1 動画行（再生中ハイライト・16:9 サムネ・上下移動・次に再生移動・削除アクション） |
| `LikeThanksDialog.kt` | 投稿者「いいね！」お礼メッセージ表示ダイアログ |
| `PlayerShareSheet.kt` | 動画/URL/再生位置付き共有シート（`nicovideo.gay` 置換対応） |

### 6.7 ニコニコショート (`ui/shorts/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `ShortsUiState.kt` | ショートプリフェッチキャッシュおよび `VerticalPager` 連続再生画面の状態モデル |
| `ShortsViewModel.kt` | ショート動画の連続再生制御・速度/リピート管理・`PlaybackEngine` 協調制御 ViewModel |
| `ShortsSessionOperations.kt` | セッション切替時の先読みキャッシュ／マイリスト／リアクション初期化および設定監視拡張 |
| `ShortsQueueOperations.kt` | ショート詳細/コメント取得・前後プリフェッチ・無限キュー延長・履歴同期拡張 |
| `ShortsPageLoadOperations.kt` | 確定ページの再生読込・ページ切替世代管理・進行中リアクションリセット拡張 |
| `ShortsInteractionOperations.kt` | ショートにおけるいいね・フォロー・コメント・ニコる・オフライン保存操作拡張（世代＋動画 ID ガード付き） |
| `ShortsPlaylistOperations.kt` | ショートのあとで見る・公式マイリスト・ローカルプレイリスト保存操作拡張 |
| `ShortsTagOperations.kt` | ショートのタグ単発・一括操作、確定済み一覧のページキャッシュ反映と大百科補完 |
| `ShortsPagerScreen.kt` | 全画面縦スワイプ `VerticalPager` ショート視聴画面本体 |
| `ShortPageContent.kt` | ページ単位の独立 `TextureView` `PlayerView`・縦型弾幕・`keepScreenOn` 表示コンポーザブル |
| `ShortsOverlayControls.kt` | ショート画面上のタイトル・再生情報・本編動画誘導・極細シークバーオーバーレイ |
| `ShortsControlComponents.kt` | ショート上部バー（閉じる/弾幕切替）および右側アクションボタン群 |
| `ShortsDetailSheet.kt` | ショート動画タイトル全文・統計・概要欄・タグ・保存カードを表示する詳細シート |
| `ShortDetailDownloadCard.kt` | ショート詳細シート内のオフライン保存操作カード |
| `ShortsCommentSheet.kt` | ショート用コメント一覧・投稿トリガーボトムシート |
| `ShortsDialogsAndSheets.kt` | ショート画面内の詳細/コメント/NG/共有/プレイリスト追加シート統合ホスト |

### 6.8 ユーザー・シリーズ・設定・ウィジェット (`ui/user/`, `ui/series/`, `ui/settings/`, `ui/widget/`)

| ファイル | 役割・概要 |
| :--- | :--- |
| `ui/user/UserDetailState.kt` | 投稿者/ユーザー詳細シートの状態・総数・フォロー状態・タブ別ページネーションホルダー |
| `ui/user/UserDetailOperations.kt` | ユーザー詳細シートのフォロー操作・エラー通知消去・タブ共通ページング補助関数 |
| `ui/user/UserDetailSheet.kt` | ユーザー詳細ボトムシート（投稿動画/シリーズ/マイリスト/フォロー中/フォロワー） |
| `ui/user/UserDetailDrillDown.kt` | ユーザー詳細内のシリーズ／公開マイリスト詳細ドリルダウン配線（並び替え・再試行・共有制御） |
| `ui/user/UserHeaderSection.kt` | ユーザーアイコン・ニックネーム・説明・フォロー・URL 共有ヘッダー |
| `ui/user/UserTabViews.kt` | ユーザー公開マイリスト・シリーズ一覧タブ |
| `ui/user/UserVideoPagingState.kt` | ユーザー投稿動画・ショートタブ共通のサーバー並び替え・独立ページング状態管理 |
| `ui/user/UserVideoTabContent.kt` | ユーザー投稿動画・ショートタブ共通の並び替えバー・失敗別表示・末尾自動追加読み込み UI |
| `ui/user/UserRelationshipTab.kt` | フォロー中・フォロワー一覧タブ（無限スクロール対応） |
| `ui/user/UserItemDetailView.kt` | ユーザー詳細内の個別シリーズ／マイリスト動画ドリルダウンビュー |
| `ui/series/SeriesDetailSheet.kt` | Deep Link・検索・概要欄から単体シリーズを直接展開するボトムシート（キュー付き再生対応） |
| `ui/settings/SettingsScreen.kt` | メイン設定画面本体（設定購読・検索状態ホルダー・アンカー接続・オーバーレイ配線） |
| `ui/settings/SettingsSectionsColumn.kt` | 14カテゴリの設定セクションを縦一列に並べる非スクロール基準コンテナ |
| `ui/settings/SettingsAccountSection.kt` | ニコニコアカウント設定セクションとログイン／マイプロフィール表示オーバーレイ配線 |
| `ui/settings/SettingsQualitySection.kt` | 回線別デフォルト画質設定セクションと画質選択シートオーバーレイ配線 |
| `ui/settings/NicoAccountCard.kt` | ログイン状態表示・ログイン/ログアウト/マイプロフィール遷移カード |
| `ui/settings/LoginSheet.kt` | WebView 自動認証および `user_session` 手動入力を切り替えるログインシート |
| `ui/settings/LoginSheetAttemptController.kt` | `LoginSheet` の認証試行キャンセル・世代管理により離脱・再認証時の遅延上書きを防ぐコントローラ |
| `ui/settings/NicoWebLoginView.kt` | 公式ログイン画面用 WebView（消去失敗・残留時は読込停止＆再試行、Cookie 抽出後即破棄） |
| `ui/settings/NicoWebLoginNavigation.kt` | ログイン WebView の許可 HTTPS 遷移先・サブリソーススキーム・公式 Cookie 抽出オリジン定義 |
| `ui/settings/SettingsThemeSection.kt` | デザインシステム・ダークモード・Dynamic Color・AMOLED 設定セクション |
| `ui/settings/SettingsGeneralSection.kt` | ホーム画面設定（タブ編集入口・表示順連動起動先・下部ショート）・プレイヤー操作/再生設定・共有設定の個別セクション群 |
| `ui/settings/HomeTabEditorViewModel.kt` | ホーム上部タブ編集シートの下書き状態管理・競合検証保存・強制破棄制御 |
| `ui/settings/HomeTabDragMath.kt` | コンテナ座標系変換・挿入位置判定・経過時間ベース端自動スクロール量の純粋計算 |
| `ui/settings/HomeTabDragState.kt` | ホーム上部タブ編集の絶対座標系ドラッグ状態・セッショントークン・プレビュー変位管理 |
| `ui/settings/HomeTabDragGesture.kt` | 親コンテナ所有のドラッグジェスチャー検出・ハンドル座標レジストリ・自動スクロール効果 |
| `ui/settings/HomeTabDragOverlay.kt` | ドラッグ中に親コンテナ上へ独立描画するオーバーレイカード |
| `ui/settings/HomeTabEditorRow.kt` | ドラッグハンドル・上下ボタン・表示スイッチ・起動先表示・狭幅折り返しを備えるタブ行 UI |
| `ui/settings/HomeTabEditorControls.kt` | タブ行の縦ドラッグハンドル・上下/スイッチ操作部・読込/エラーフッター部品 |
| `ui/settings/HomeTabEditorSheet.kt` | 編集下書きの保存/破棄・起動先変更予告・自動スクロールを備えた編集ボトムシート |
| `ui/settings/SettingsDanmakuSection.kt` | 弾幕表示 ON/OFF・不透明度・文字サイズ・速度・表示領域・上限/固定・フォント互換性・プレビュー導線セクション |
| `ui/settings/SettingsDanmakuFontViewModel.kt` | コメント互換フォント設定シートのモード切替・Noto パック取得/削除・SAF カスタム取込/クリア ViewModel |
| `ui/settings/SettingsDanmakuFontSheet.kt` | モード選択・案内・削除確認・ライセンス表記を備えたコメントフォント設定ボトムシート |
| `ui/settings/SettingsDanmakuFontCards.kt` | Noto パック状態/進捗カードとカスタムフォント 3 スロット選択/クリアカード |
| `ui/settings/DanmakuPreviewModels.kt` | コメントアート・弾幕プレビュー用の純粋 Kotlin モデル・変換ビルダー・標準 4 プリセット定義 |
| `ui/settings/SettingsDanmakuPreviewSheet.kt` | 通常再生と同一描画経路・16:9/9:16 切替・背景色・設定比較・ループ再生を備えたプレビューボトムシート |
| `ui/settings/SettingsDanmakuPreviewEditor.kt` | プレビュー用の複数行本文・コマンド・開始時刻入力フォームおよびエントリ一覧エディタ |
| `ui/settings/SettingsNgFilterSection.kt` | NG 共有レベル（閾値）・184 非表示・NG ワード/ユーザー ID/正規表現管理セクション |
| `ui/settings/SettingsNgTagEditorBlock.kt` | NG ワード・NG ユーザー ID のタグ追加／削除エディタブロック |
| `ui/settings/SettingsBackupSection.kt` | 全データの JSON バックアップ書き出し／読み込み復元セクション |
| `ui/settings/SettingsWatchHistorySyncSection.kt` | 設定画面の「視聴履歴の同期」セクション（共通部品・ViewModel 状態購読） |
| `ui/settings/SettingsWatchHistorySyncUiState.kt` | 設定画面の視聴履歴同期 UI 状態と操作結果メッセージ整形 |
| `ui/settings/SettingsWatchHistorySyncViewModel.kt` | 設定画面の視聴履歴同期・自動設定・取り込み履歴削除 ViewModel |
| `ui/settings/SettingsBackupConfirmDialog.kt` | バックアップ復元前の `HycoCheckbox` 項目選択・除外/補正サマリー確認ダイアログ |
| `ui/settings/SettingsStorageSection.kt` | ストレージ容量表示と確認付きのキャッシュクリア・再計測 |
| `ui/settings/SettingsAppInfoSection.kt` | アプリ情報（クラッシュ診断入口含む）・更新状態監視（ON_RESUME）・アップデート欄およびサポート導線の統括セクション |
| `ui/settings/SettingsCrashDiagnosticsUiState.kt` | クラッシュ診断シートの UI 状態・記録状態・保留失敗別文言/再試行ラベル・設定行要約定義 |
| `ui/settings/SettingsCrashDiagnosticsViewModel.kt` | 共有 `CrashDiagnosticsController` の状態購読とシート開閉・確認ダイアログ・一時通知管理 ViewModel |
| `ui/settings/SettingsCrashDiagnosticsRecordCard.kt` | クラッシュ診断シート内の保存済み記録・隔離・破損・読込失敗表示カード |
| `ui/settings/SettingsCrashDiagnosticsSheet.kt` | 説明・切替・保留失敗/一時エラー別カード・削除確認を備えた両テーマ対応ボトムシート |
| `ui/settings/SettingsChangelogSheet.kt` | 直近安定版のリリース履歴を一覧・要点・GitHub 導線・再試行付きで表示する両テーマ対応ボトムシート |
| `ui/settings/SettingsUpdateSection.kt` | アップデート確認（自動確認 ON/OFF・間隔・適用方式・手動確認・更新履歴入口・Debug 表示）セクション |
| `ui/settings/search/SettingsSearchTarget.kt` | 設定検索の安定カテゴリ ID・項目 ID・条件区分・移動先ターゲット型定義 |
| `ui/settings/SettingsPlaybackStatsEntry.kt` | 設定画面先頭（アカウント直下）の視聴統計入口カードとステートレス `SettingsPlaybackStatsEntryContent` |
| `ui/settings/search/SettingsCatalog.kt` | 14カテゴリ・基本58項目の静的検索カタログと表示名参照 API |
| `ui/settings/search/SettingsCatalogCoreEntries.kt` | 設定カタログ前半（アカウント〜共有設定）の静的項目定義 |
| `ui/settings/search/SettingsCatalogSystemEntries.kt` | 設定カタログ後半（視聴履歴同期〜サポート）の静的項目定義 |
| `ui/settings/search/SettingsSearchAvailability.kt` | テーマ・OS・ログイン・同期状態に応じた検索結果の移動先・案内解決 |
| `ui/settings/search/SettingsSearchMatcher.kt` | NFKC・かな統一・英数字ハイフン除去による AND 検索・関連度順・重複排除ロジック |
| `ui/settings/search/SettingsSearchUiState.kt` | 設定検索の UI 状態・移動予約・強調状態データ定義 |
| `ui/settings/search/SettingsSearchState.kt` | 設定検索の純 Kotlin 状態ホルダー（閉鎖完了厳密照合・直列再表示・アカウント世代破棄） |
| `ui/settings/search/SettingsSearchAnchors.kt` | 非スクロール基準コンテナと安定 ID アンカー登録・相対座標解決・一時強調修飾子 |
| `ui/settings/search/SettingsSearchScrollEffect.kt` | 自動スクロール・1回限り位置補正・手動スクロール競合抑止・強調時間・読み上げ案内 |
| `ui/settings/search/SettingsSearchResults.kt` | 検索入口ボタン・未入力カテゴリ一覧・結果一覧・0件案内 UI 部品 |
| `ui/settings/search/SettingsSearchSheet.kt` | 常駐 `HycoModalBottomSheet` による設定検索シート UI（不変IDトークンによる閉鎖通知束縛） |
| `ui/settings/search/SettingsSearchSheetLayout.kt` | `LocalWindowInfo`・IME・文字拡大率に基づく検索リスト最大高算出の純粋関数 |
| `ui/settings/IssueFeedbackHelper.kt` | 非個人診断情報の収集・整形テキスト生成・GitHub Issue プリフィル URL 生成ヘルパー |
| `ui/settings/QualitySelectorSheet.kt` | Wi-Fi / モバイル通信別デフォルト画質選択ボトムシート |
| `ui/stats/PlaybackStatsUiState.kt` | 視聴統計ダッシュボード・入口カード UI 状態と非破壊メタデータマージ関数 |
| `ui/stats/PlaybackStatsViewModel.kt` | 統計 DB 読込・期間切替・ランキング並び替え・上位 300 本オンデマンド API 補完＆DB 保存 ViewModel |
| `ui/stats/PlaybackStatsSheet.kt` | 全高視聴統計ダッシュボードシート本体（常駐 `visible` 契約・10 セクション構成） |
| `ui/stats/PlaybackStatsSheetChrome.kt` | 期間切替チップ・期間前後ナビゲーター・スケルトン・エラー・空状態 UI |
| `ui/stats/PlaybackStatsHeroCard.kt` | ①サマリーカード（カウントアップ・前期比・4 指標・ベストデー）と②振り返り誘導バナー |
| `ui/stats/PlaybackStatsActivityCard.kt` | ③アクティビティカード（棒グラフ / カレンダーヒートマップ切替・タップ詳細） |
| `ui/stats/StatsBarChart.kt` | アクティビティ棒グラフおよび入口カード用静止ミニ棒グラフ（Canvas） |
| `ui/stats/StatsCalendarHeatmap.kt` | 月間/年間カレンダーヒートマップ（Canvas・タップ詳細） |
| `ui/stats/PlaybackStatsRhythmCard.kt` | ④視聴リズムカード（時間帯 / 曜日×3時間ヒートマップ切替・傾向バッジ） |
| `ui/stats/StatsHourlyAndMatrixChart.kt` | 時間帯 0〜23 時棒グラフ・曜日×3 時間ヒートマップ行列（Canvas） |
| `ui/stats/PlaybackStatsContentMixCard.kt` | ⑤通常動画 vs ショート視聴比率カード |
| `ui/stats/PlaybackStatsGenreCard.kt` | ⑥ジャンル内訳カード（ドーナツ連動・未分類注記・API 補完状態/再試行） |
| `ui/stats/StatsDonutChart.kt` | ジャンル別ドーナツチャート（一周アニメ・タップ強調・`onDraw` ゼロアロケーション） |
| `ui/stats/PlaybackStatsTagCard.kt` | ⑦よく見るタグカード（上位 10・タップでタグ検索） |
| `ui/stats/PlaybackStatsRankingCard.kt` | ⑧個人動画ランキングカード（時間順/回数順・表彰台・Top 50 展開） |
| `ui/stats/StatsPodium.kt` | 上位 3 本の表彰台（スプリングアニメ・金銀銅メダル配色） |
| `ui/stats/PlaybackStatsOwnerCard.kt` | ⑨よく見る投稿者カード（Top 10・`ownerId > 0` はユーザーページ遷移） |
| `ui/stats/PlaybackStatsFunFacts.kt` | ⑩ひとこと小ネタカード |
| `ui/stats/StatsAnimations.kt` | 期間キー別 1 回限りアニメ制御（M73 `rememberSystemAnimatorDurationScale` 連携） |
| `ui/stats/StatsFormatters.kt` | ジャンル/強度配色・日付/時間/曜日/傾向整形・共通ヘッダー/詳細バナー |
| `ui/stats/PlaybackStatsStoryOverlay.kt` | 振り返りストーリー全画面ダークオーバーレイ（`HorizontalPager`・5 秒自動送り・長押し一時停止・動きの軽減） |
| `ui/stats/PlaybackStatsStorySlides.kt` | 振り返りストーリー 5 枚スライド（導入・時間＆リズム・好み・No.1 動画・2×3 まとめ） |
| `ui/widget/HycoPlayerWidgetKeys.kt` | ホーム画面ウィジェット用 DataStore キー定義 |
| `ui/widget/HycoPlayerWidget.kt` | Jetpack Compose Glance 製ホーム画面再生コントローラーウィジェット（`ActionCallback`・Vector アイコン使用） |
| `ui/widget/HycoPlayerWidgetReceiver.kt` | ランチャーから配置・更新・パッケージ置換を受け取り強制同期を実行する公開 Glance レシーバー |
| `ui/widget/HycoPlayerWidgetActions.kt` | 再生/一時停止・前後10秒シークを `PlaybackCommandDispatcher` へ中継する公開 `ActionCallback` |
| `ui/widget/HycoWidgetUpdater.kt` | `PlaybackSnapshotStore` を単一コルーチンで直列購読し重複排除・配置時強制同期を行うウィジェット更新エンジン |
