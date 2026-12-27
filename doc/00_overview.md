# HycoHyco (ハイコハイコ) プロジェクト全体概要 & アーキテクチャ設計

## 1. プロジェクト概要

- **アプリ名**: `HycoHyco`（ハイコハイコ）
- **コンセプト**: **「HyperOS」と「Material You」のデザインシステムを切り替えられる、完全ネイティブ Android 向けサードパーティ製ニコニコ動画クライアント**
- **対象プラットフォーム**: Android 8.0+ (API 26+) / `compileSdk = 37.1` / `targetSdk = 37`
- **パッケージ名**: `com.github.stm7128.hycohyco`

---

## 依頼から調べ始める

[開発規約](../AGENTS.md) を確認し、該当する行の **責務と影響先** を開く。各ディレクトリの `EGM.md` は担当範囲、ファイル単位の役割・公開インターフェース、副作用を説明する。関連テストで期待する挙動を確認する。

複数の機能に関わる場合は [クラウド一覧の更新](flows/cloud_library.md)、[再生キューと外部停止](flows/playback.md)、[ダウンロード予約と復旧](flows/downloads.md)、[認証とアカウント切替](flows/session.md)、[視聴履歴の同期](flows/watch_history_sync.md)、[弾幕の時刻と配置](flows/danmaku.md)、[設定画面と設定内検索](flows/settings.md) から該当する処理をたどる。

| 依頼・症状 | 責務と影響先（各 EGM） | 関連仕様・API | 関連テストの例 |
| --- | --- | --- | --- |
| あとで見る・公式マイリストへの追加や削除が反映されない | [一覧](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/EGM.md)・[変更通知](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/CloudLibraryRepositoryImpl.kt)・[ショート](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/EGM.md) | [クラウド一覧](flows/cloud_library.md)・[マイリスト API](NICO_API_REFERENCE.md#5-公式クラウドライブラリ-api-あとで見るマイリスト) | [排他中の通知と件数](../app/src/test/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudReloadFollowUpTest.kt) |
| クラウド履歴の削除・再取得・ページ送り | [選択と再取得](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/EGM.md)・[世代](../app/src/main/java/com/github/stm7128/hycohyco/domain/session/EGM.md) | [クラウド一覧](flows/cloud_library.md)・[履歴 API](NICO_API_REFERENCE.md#10-アカウント各種クラウド履歴-api-視聴いいねニコられたニコった) | [抑止と再取得](../app/src/test/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudReloadEdgeTest.kt) |
| 端末履歴・ローカルプレイリストの編集・同期 | [操作](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/EGM.md)・[SQLite](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/EGM.md)・[同期](../app/src/main/java/com/github/stm7128/hycohyco/data/sync/EGM.md) | [視聴履歴の同期](flows/watch_history_sync.md) | [一括削除](../app/src/test/java/com/github/stm7128/hycohyco/ui/library/LibraryLocalBatchDeleteTest.kt) |
| 再生位置・通知からの停止・PiP | [再生状態](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/EGM.md)・[エンジン](../app/src/main/java/com/github/stm7128/hycohyco/player/EGM.md) | [再生キューと外部停止](flows/playback.md)・[再生 API](NICO_API_REFERENCE.md#2-watch-api--domand-hls-動画再生基盤) | [停止前の位置](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerFinalStabilizationTest.kt) |
| 再生キューの前後操作・ウィジェット | [MediaSession](../app/src/main/java/com/github/stm7128/hycohyco/player/service/EGM.md)・[Glance](../app/src/main/java/com/github/stm7128/hycohyco/ui/widget/EGM.md) | [再生キューと外部停止](flows/playback.md) | [実コントローラー（端末）](../app/src/androidTest/java/com/github/stm7128/hycohyco/player/service/HycoPlaybackServiceMediaControllerAndroidTest.kt) |
| 一括保存・再予約・起動時復旧 | [予約とサービス](../app/src/main/java/com/github/stm7128/hycohyco/data/download/EGM.md)・[オフライン再生](../app/src/main/java/com/github/stm7128/hycohyco/domain/usecase/EGM.md) | [ダウンロード予約と復旧](flows/downloads.md)・[配信 API](NICO_API_REFERENCE.md#2-watch-api--domand-hls-動画再生基盤) | [予約の照合](../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadReservationExecTest.kt) |
| ログイン・アカウント切替 | [ログイン](../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/EGM.md)・[セッション](../app/src/main/java/com/github/stm7128/hycohyco/domain/session/EGM.md)・[保存](../app/src/main/java/com/github/stm7128/hycohyco/data/local/EGM.md) | [認証とアカウント切替](flows/session.md)・[認証 API](NICO_API_REFERENCE.md#1-共通ルール認証必須ヘッダー) | [送信前の照合](../app/src/test/java/com/github/stm7128/hycohyco/domain/session/AccountSessionRepositoryGuardTest.kt) |
| 弾幕の位置・表示タイミング・フォント | [配置と描画](../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/EGM.md)・[設定の反映](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/EGM.md) | [弾幕の時刻と配置](flows/danmaku.md)・[コメント API](NICO_API_REFERENCE.md#3-nvcomment-api-コメント取得投稿自コメント削除ニコる) | [描画境界](../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutBoundariesTest.kt) |
| ボタン・ダイアログ・両テーマの差 | [テーマ](../app/src/main/java/com/github/stm7128/hycohyco/ui/designsystem/EGM.md)・[部品](../app/src/main/java/com/github/stm7128/hycohyco/ui/designsystem/components/EGM.md)・[アイコン](../app/src/main/java/com/github/stm7128/hycohyco/ui/designsystem/icons/EGM.md) | [テーマと隔離規約](development/design_system.md) | [テーマ色](../app/src/test/java/com/github/stm7128/hycohyco/ui/designsystem/HycoThemeColorsTest.kt) |
| 動画カードと共通メニュー | [カード](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/video/EGM.md)・[メニューの表示先](../app/src/main/java/com/github/stm7128/hycohyco/ui/main/EGM.md) | [タグ API](NICO_API_REFERENCE.md#12-動画タグ-tags-取得追加削除ロック-api) | [操作の選択](../app/src/test/java/com/github/stm7128/hycohyco/ui/common/video/VideoItemActionResolverTest.kt) |
| ホーム・タグウォッチ・検索・ランキング | [ホーム](../app/src/main/java/com/github/stm7128/hycohyco/ui/home/EGM.md)・[検索](../app/src/main/java/com/github/stm7128/hycohyco/ui/search/EGM.md) | [検索 API](NICO_API_REFERENCE.md#4-スナップショット検索-api-v2--ランキング) | [検索状態](../app/src/test/java/com/github/stm7128/hycohyco/ui/search/SearchViewModelTest.kt) |
| 投稿者・シリーズ・動画一覧 | [投稿者](../app/src/main/java/com/github/stm7128/hycohyco/ui/user/EGM.md)・[シリーズ](../app/src/main/java/com/github/stm7128/hycohyco/ui/series/EGM.md) | [ユーザー API](NICO_API_REFERENCE.md#8-ユーザーシリーズレコメンド検索-api) | [キューの組み立て](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlaybackQueueBuilderTest.kt) |
| バックアップ・復元 | [入出力](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/EGM.md)・[DB](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/EGM.md) | [全体の責務](../EGM.md) | [復元失敗時の扱い](../app/src/test/java/com/github/stm7128/hycohyco/data/backup/BackupRoundTripAndRollbackTest.kt) |
| 設定画面・設定内検索・クラッシュ診断 | [設定 UI](../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/EGM.md)・[検索](../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/EGM.md)・[診断](../app/src/main/java/com/github/stm7128/hycohyco/data/diagnostics/EGM.md) | [横断仕様](flows/settings.md) | [検索状態・移動先](../app/src/test/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsSearchStateTest.kt) |
| 視聴統計ダッシュボード・振り返り | [統計 UI](../app/src/main/java/com/github/stm7128/hycohyco/ui/stats/EGM.md)・[DB](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/EGM.md) | [再生キューと外部停止](flows/playback.md#視聴統計の記録と削除) | [集計ロジック](../app/src/test/java/com/github/stm7128/hycohyco/domain/model/PlaybackStatsTrackerTest.kt) |
| 初回セットアップ・操作ガイド | [初回画面](../app/src/main/java/com/github/stm7128/hycohyco/ui/setup/EGM.md)・[操作ガイド](../app/src/main/java/com/github/stm7128/hycohyco/ui/guide/EGM.md) | [テーマと隔離規約](development/design_system.md) | [初回状態](../app/src/test/java/com/github/stm7128/hycohyco/ui/setup/FirstLaunchStateTest.kt)・[ガイド再生制御](../app/src/test/java/com/github/stm7128/hycohyco/ui/guide/GuideDemoPlaybackControllerTest.kt) |
| アプリ内更新 | [APK検証](../app/src/main/java/com/github/stm7128/hycohyco/data/update/EGM.md)・[更新画面](../app/src/main/java/com/github/stm7128/hycohyco/ui/main/EGM.md) | [リリースノート運用](releases/README.md) | [更新ファイル](../app/src/test/java/com/github/stm7128/hycohyco/data/update/ApkUpdateVerificationTest.kt) |

たとえば「ショートで追加した動画が一覧に出ない」場合は、追加元の `ShortsPlaylistOperations`、成功時の `cloudMutations`、一覧側の `LibraryCloudReloadOperations` を順に確認する。アカウント切替と、別の削除操作中に通知が届く場合も確認する。

このページは現行機能の案内。計画書や監査結果は作成時点の記録として扱う。配布済みの版については [リリースノート](releases/) を参照。テスト例は検証先を示し、端末での実行結果は含まない。

## 2. コアアーキテクチャ

画面は ViewModel の状態を表示し、操作をイベントとして渡す。下図は主要な依存関係を示す。起動処理、通知、永続化の影響は [全体の責務分担](../EGM.md) を参照。

```mermaid
graph TD
    subgraph UI ["ui/ (Jetpack Compose & ViewModel)"]
        DesignSystem["designsystem/ (HyperOS / Material You 共通ラッパー)"]
        Screens["home / search / library / player / shorts / settings / user / series / widget"]
    end

    subgraph Player ["player/ (Media3 & 弾幕 & ジェスチャー)"]
        PlaybackMgr["NicoPlaybackManager (ExoPlayer / AudioFocus / Repeat)"]
        Timer["SleepTimerManager (プロセス寿命 / リピート終了連携)"]
        Service["HycoPlaybackService & HycoMediaNotificationProvider"]
        Danmaku["DanmakuCanvas / DanmakuLayoutEngine / Pipeline (CA・倍率統一)"]
        Gesture["PlayerGestureBox / PlayerGestureHud"]
    end

    subgraph Domain ["domain/ (純粋 Kotlin モデル & 契約)"]
        DomainModel["model/ (VideoDetail, CommentItem, ThemeSettings, NgConfig 等)"]
        RepoIf["repository/ (各 Repository インターフェース)"]
        UseCase["usecase/ (OfflinePlaybackResolver) & util/ (NicoUrlParser)"]
    end

    subgraph Data ["data/ (通信・永続化・DL・バックアップ)"]
        Api["api/ (Watch v3, nvcomment, Snapshot検索, Shorts, タグ, 大百科, クラウド履歴)"]
        Local["local/ (DataStore 設定・認証 & SQLite 履歴/プレイリスト/DL)"]
        Download["download/ (HLS AES-128 復号 & ローカル結合保存)"]
        Backup["backup/ (JSON 一括エクスポート / インポート)"]
    end

    UI --> Player
    UI --> Domain
    Player --> Domain
    Data --> Domain
    Service -. 通知タップ先 .-> UI
```

### 設計方針一覧

| 項目 | 設計方針 |
| :--- | :--- |
| **ネイティブ主義** | 一覧・プレイヤー・コメント・マイリスト等はすべて Jetpack Compose ネイティブ実装（公式アカウント認証時の 2FA / reCAPTCHA 通過のみ一時的 WebView を使用し、`user_session` 抽出後に即破棄） |
| **ハイブリッド利用** | ログインなしでも動画視聴・コメント閲覧・検索・ローカルプレイリスト・オフライン保存が利用可能。ログインするとフォロー新着・マイリスト・いいね・コメント投稿・ニコる・クラウド履歴を利用可能 |
| **デュアル・デザインシステム** | `ui/designsystem/` の `HycoTheme` と共通 UI コンポーネント（`HycoCard`, `HycoScaffold`, `HycoPullToRefreshBox` 等）により、HyperOS (`miuix`) と Material You (`Material 3`) を設定画面から即座に切替可能 |
| **弾幕描画エンジン** | 16:9（ショート時 9:16）仮想座標系と `DanmakuScaleMetrics`/`DanmakuRenderPipeline` による倍率統一レイアウト、および事前確保 `Paint`/`Typeface` によるゼロアロケーション Compose `Canvas` 描画 |
| **ファイル分割規約** | 1 Kotlin ソースファイル **300 行以内** を維持し、責務ごとの小ファイル分割を徹底 |

---

## 3. ディレクトリ構成

各ファイルの詳細な解説は各パッケージ直下の `EGM.md`（入口はルート [**EGM.md**](../EGM.md)）を参照してください。

```text
app/src/main/java/com/github/stm7128/hycohyco/
 ├── HycoHycoApp.kt             # Application エントリーポイント & Koin・診断・フォント初期化
 ├── di/                        # Koin DI モジュール (AppModule, PlaybackModule, ViewModelModule, WatchHistorySyncModule)
 ├── data/
 │    ├── api/                  # ニコニコ各種 Web API クライアント & 共通 OkHttp/Ktor エンジン
 │    ├── backup/               # JSON 一括エクスポート・復元マネージャー & DTO
 │    ├── diagnostics/          # 端末内クラッシュ診断の収集・隔離保存・コントローラ
 │    ├── update/               # 更新用 APK の取得・検証・インストール連携
 │    ├── download/             # HLS 解析・AES-128 復号・オフライン保存サービス
 │    ├── local/                # DataStore 設定永続化・互換フォント管理 & db/ (SQLite 履歴・プレイリスト・統計・DL DAO)
 │    ├── model/                # API レスポンス DTO 群
 │    ├── repository/           # Repository 実装・Watch キャッシュ・タグ/詳細マッパー
 │    └── sync/                 # WorkManager 視聴履歴定期・自動同期ワーカー & スケジューラ
 ├── domain/
 │    ├── model/                # ドメインモデル・NG判定・コマンド/並び替え定義
 │    ├── repository/           # Repository インターフェース群
 │    ├── session/              # セッション世代と送信時の照合
 │    ├── usecase/              # オフライン再生データ解決 UseCase
 │    └── util/                 # URL/共有インテント解析・日付フォーマット等
 ├── player/
 │    ├── NicoPlaybackManager.kt # Media3 (ExoPlayer) 統合再生マネージャー
 │    ├── SleepTimerManager.kt  # スリープタイマー制御
 │    ├── danmaku/              # 仮想座標定義・CA レーン計算・120fps Canvas 描画
 │    ├── gesture/              # 輝度/音量/ダブルタップシーク/長押し2倍速 HUD・ジェスチャー
 │    ├── model/                # PlaybackState シールドモデル
 │    └── service/              # MediaSessionService・通知/HyperOS スーパー島プロバイダー
 ├── ui/
 │    ├── MainActivity.kt       # Compose ホスト・PiP/Intent/エッジツーエッジ制御
 │    ├── MainViewModel.kt      # アプリ全体のテーマ設定管理
 │    ├── common/               # 共有シート・非同期画像ローダー・video/ (共通動画カード/ソート/タグ)
 │    ├── designsystem/         # HycoTheme・ダークスコープ・単一ウィンドウオーバーレイ・共通ラップ部品群
 │    ├── home/                 # おすすめ / ランキング / フォロー新着 / ショートグリッド / タグウォッチ
 │    ├── library/              # 端末履歴 / クラウド各種履歴 / プレイリスト / DL 管理
 │    ├── main/                 # メインシェル (トップバー / ボトムナビ / オーバーレイ配線)
 │    ├── player/               # 展開/全画面/ミニプレイヤー・サイドパネル・弾幕/再生設定シート
 │    ├── search/               # 動画/タグ/ユーザー検索・履歴・直接ジャンプ
 │    ├── series/               # 単体シリーズ詳細シート
 │    ├── settings/             # アカウント認証・テーマ・グローバル再生/弾幕/NG・バックアップ設定
 │    ├── guide/                 # 初回・設定共通のアニメーション付き操作ガイド
 │    ├── setup/                 # 初回起動テーマ選択画面・読込エラー再試行・ホームタブ編集/ガイド入口
 │    ├── shorts/               # VerticalPager 縦スワイプ連続視聴ショートプレイヤー
 │    ├── stats/                # 視聴統計ダッシュボード＆振り返りストーリーオーバーレイ
 │    ├── user/                 # ユーザー詳細シート（投稿動画/シリーズ/マイリスト/フォロー）
 │    └── widget/               # Jetpack Compose Glance ホーム画面再生ウィジェット
 └── util/
      ├── NetworkHelper.kt      # ネットワーク種別の判定
      ├── SafeLog.kt            # ログ出力の制御
      └── WebLoginCookies.kt    # ログイン用 Cookie の消去
```

---

## 4. 関連ドキュメント

- [**EGM.md**](../EGM.md) — システム全体の責務分担・副作用と各ディレクトリ `EGM.md` への入口
- [**doc/NICO_API_REFERENCE.md**](NICO_API_REFERENCE.md) — ニコニコ動画 内部 API 仕様・ヘッダー・実装知見リファレンス
- [**doc/AGENT_HANDOFF_TEMPLATE.md**](AGENT_HANDOFF_TEMPLATE.md) — 計画・実装・読み取り専用レビュー・引き継ぎの依頼例
