# マイルストーン 66（`v1.6.0` 横断レビュー是正）実装仕様・検証記録

- 関連計画書: [M66 是正ロードマップ (v4.1)](89_m66_v1_6_0_review_remediation_roadmap.md)（ローカル計画書）
- 監査根拠: [v1.6.0 横断レビュー報告書](88_v1_6_0_review_report.md)（ローカル報告書）

---

## Batch M66-1a: 非同期テスト基盤 & 横断アカウント分離（`R-001`）

### 1. 責務と概要

ログアウト・別アカウント切替・同一ユーザー再ログイン時に、旧アカウントの公式マイリスト・詳細・クラウド履歴・個人化おすすめ・リアクション状態・コメント入力状態が新アカウントや未ログイン状態の画面へ残留・混入すること、およびアカウント切替境界をまたいだ未送信 HTTP リクエストが別アカウント認証で送信されることを構造的に防止する。あわせて JVM 単体テスト向けに `kotlinx-coroutines-test`・`PlaybackEngine`・全 ViewModel/操作拡張の `requestScope` 統一を確立した。

### 2. データフロー・状態遷移

```mermaid
flowchart TD
    Auth["AuthRepositoryImpl (importSessionCookie / logout)"] --> Tracker["AccountSessionTracker (generation + UserSession)"]
    Tracker -->|"同一 identity 維持の profile 更新"| Keep["generation 維持 (UI クリアなし)"]
    Tracker -->|"ログアウト / 別アカウント / 再ログイン"| Bump["generation++"]
    Bump --> Clear["Library / Home / Player / Shorts / CommentInputSheet 即時リセット & Job 全キャンセル"]
    Bump --> GuardCheck["Repository 送信直前 SessionRequestGuard 照合"]
    GuardCheck -->|"不一致"| Abort["HTTP 送信中止 (SessionMismatchException)"]
```

### 3. 変更・新設ファイル一覧

- **セッション基盤 & DI**:
  - [AccountSessionTracker.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/session/AccountSessionTracker.kt): `SessionRequestGuard` / `SessionMismatchException` / `AccountSessionState` / `AccountSessionTracker`
  - [AppModule.kt](../app/src/main/java/com/github/stm7128/hycohyco/di/AppModule.kt), [ViewModelModule.kt](../app/src/main/java/com/github/stm7128/hycohyco/di/ViewModelModule.kt)
- **Repository 層（送信前認証一致保証）**:
  - [SessionVerificationHelper.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/SessionVerificationHelper.kt), [DomandStreamSelection.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/DomandStreamSelection.kt)
  - [AuthRepositoryImpl.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/AuthRepositoryImpl.kt), [CloudLibraryRepositoryImpl.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/CloudLibraryRepositoryImpl.kt), [InteractionRepositoryImpl.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/InteractionRepositoryImpl.kt), [VideoRepositoryImpl.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/VideoRepositoryImpl.kt), [VideoTagMutationHelper.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/VideoTagMutationHelper.kt)
  - ドメイン契約: [CloudLibraryRepository.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/repository/CloudLibraryRepository.kt), [InteractionRepository.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/repository/InteractionRepository.kt), [VideoRepository.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/repository/VideoRepository.kt)
- **プレイヤーエンジン抽象化・共通ログ**:
  - [PlaybackEngine.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/PlaybackEngine.kt), [NicoPlaybackManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/NicoPlaybackManager.kt)
  - [SafeLog.kt](../app/src/main/java/com/github/stm7128/hycohyco/util/SafeLog.kt)
- **UI ViewModel・操作拡張（全 4 画面＋入力シート）**:
  - Library: `LibrarySessionOperations.kt`, `LibraryViewModel.kt`, `LibraryCloudHistoryOperations.kt`, `LibraryCloudMylistOperations.kt`
  - Home: `HomeSessionOperations.kt`, `HomeViewModel.kt`
  - Player: `PlayerSessionOperations.kt`, `PlayerUiState.kt`, `PlayerViewModel.kt`, `PlayerPlaylistOperations.kt`, `PlayerTagOperations.kt`, `PlayerInteractionOperations.kt`, `PlayerNicoruOperations.kt`, `PlayerPastLogOperations.kt`, `PlayerSeriesOperations.kt`, `PlayerQueueControls.kt`, `PlayerPlaybackControls.kt`, `PlayerOfflinePlaybackHelper.kt`, `PlayerResumeHelper.kt`, `CommentInputSheet.kt`, `PlayerDialogsAndSheets.kt`
  - Shorts: `ShortsSessionOperations.kt`, `ShortsUiState.kt`, `ShortsViewModel.kt`, `ShortsQueueOperations.kt`, `ShortsInteractionOperations.kt`, `ShortsTagOperations.kt`, `ShortsDialogsAndSheets.kt`, `ShortsPagerScreen.kt`
  - Tag 共通 & Main: `VideoTagEditOperations.kt`, `MainShellPlayerOverlays.kt`
- **テスト基盤 & 回帰テスト**:
  - [build.gradle.kts](../app/build.gradle.kts)（`testImplementation(libs.kotlinx.coroutines.test)` 追加）
  - [AccountSessionRepositoryGuardTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/domain/session/AccountSessionRepositoryGuardTest.kt)
  - [AccountSessionViewModelIsolationTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/session/AccountSessionViewModelIsolationTest.kt)
  - 既存テスト契約追従: `SearchViewModelTest.kt`, `UserDetailOperationsTest.kt`, `VideoTagMutationHelperTest.kt`

### 4. 注意点・ハマりどころ

- 一括タグ編集 (`VideoTagMutationHelper.executeBatch`) やコメント投稿前のキー取得 (`getPostKey` → `postComment`) は 1 操作で複数 HTTP リクエストを発行するため、開始時 1 回だけでなく各 HTTP 送信直前に現在セッション・世代を再検証する。
- JVM 単体テストでは `android.util.Log` がモックされないため、ViewModel・操作拡張側では `SafeLog` を用いる。
- アカウント境界と別軸のコメント動画別下書き（保持・失敗時復元・ログイン前導線）は **Batch M66-5a (`R-030`)** で実装する（本バッチでは `CommentInputSheet(sessionKey = uiState.sessionGeneration)` によるセッション切替時の入力状態破棄を担当）。

---

## Batch M66-1b: クラウド履歴・公式一覧の復旧とエラー表示（`R-004`, `R-006`, `R-024`）

### 1. 責務と概要

- **クラウド履歴の同期キャンセル解除（`R-004`）**: 4 種履歴（視聴・いいね・ニコられた・ニコった）の初回／追加読込中にサブタブ切替・大分類タブ切替・投稿者フィルタ切替を行う際、`cloudHistoryRequestId` を更新して Job をキャンセルし、読込中フラグを同期的に解除する。`finally` のフラグ解除も `cloudHistoryRequestId` 一致時のみ実行し、遅延完了した旧処理が新要求を阻害しないようにする。
- **追加読込失敗時の手動再試行（`R-024`）**: 追加読込失敗時は一覧とカーソルを維持したまま専用の `*LoadMoreError` を設定し、`EndlessScrollEffect`（`shouldAutoLoadMore`）による自動再発行を 1 回で停止してフッターの「再試行」ボタンから同一カーソル/ページで再開可能にする。
- **公式一覧・詳細のエラー識別とキャンセル（`R-006`）**: 「あとで見る」「公式マイリスト一覧」「マイリスト詳細」へ専用の `watchLaterError` / `cloudMylistsError` / `cloudMylistDetailError` を追加。初回失敗時はエラー＋再試行 UI を表示し（空扱いしない）、更新失敗時は既存一覧を維持しつつインラインバナー＆一時通知を出す。詳細 A→B 切替時は即座に旧動画を消去し、`closeCloudMylist()` で進行中取得をキャンセルする。

### 2. 変更・新設ファイル一覧

- [LibraryUiState.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryUiState.kt), [LibraryViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryViewModel.kt), [LibrarySessionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibrarySessionOperations.kt)
- [LibraryCloudHistoryOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudHistoryOperations.kt), [LibraryCloudNicoruHistoryOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudNicoruHistoryOperations.kt), [LibraryCloudMylistOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudMylistOperations.kt)
- [CloudHistoryPagingComponents.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/CloudHistoryPagingComponents.kt), [CloudHistoryViews.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/CloudHistoryViews.kt), [CloudNicoruHistoryViews.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/CloudNicoruHistoryViews.kt)
- [WatchLaterListView.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/WatchLaterListView.kt), [CloudLibraryViews.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/CloudLibraryViews.kt), [CloudMylistDetailView.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/CloudMylistDetailView.kt), [LibraryTabContainers.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryTabContainers.kt), [LibraryScreen.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryScreen.kt)
- テスト: [LibraryCloudHistoryAndMylistTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudHistoryAndMylistTest.kt)

---

## Batch M66-1c: 補完キャッシュ上限導入（`R-022`）

### 1. 責務と概要

動画補完用メモリキャッシュを無制限の `ConcurrentHashMap` から最大 500 件のスレッドセーフ LRU キャッシュ (`BoundedSummaryCache`) へ置換し、`LibraryViewModel` の履歴・プレイリスト削除時の対象無効化および `HomeViewModel` のセッション切替時クリアを追加した。

### 2. 変更・新設ファイル一覧

- [BoundedSummaryCache.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/BoundedSummaryCache.kt)
- [LibraryViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryViewModel.kt), [HomeViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/home/HomeViewModel.kt)
- テスト: [BoundedSummaryCacheTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/common/BoundedSummaryCacheTest.kt)

---

## Batch M66-2a: 再生要求・再試行・画質変更調停（`R-003`, `R-005`）

### 1. 責務と概要

- **失敗時再試行の救済（`R-003`）**: `PlaybackRequestCoordinator` が動画切替前・初回詳細失敗前（`videoDetail == null` 時）も含め `activeVideoId` と開始要求引数 (`PlaybackStartRequest`) を保持し、`retryCurrentVideo()` で同一 ID・引数・キューを維持して再試行する。`closePlayer()` 後の遅延タップは無視する。
- **再生世代・画質世代・最新状態調停（`R-005`）**: 動画切替 (`A -> B`)・連続画質切替 (`360p -> 1080p`)・閉鎖 (`closePlayer`) の各境界で世代を進めて遅延応答や復元シークを抑止する。`PlaybackEngine.prepareAndPlay(..., playWhenReady)` を拡張し、画質取得中にユーザーがシークや一時停止しても直前の最新位置・最新 `playWhenReady` を維持して置換し、実適用された `selectedVideoQualityId` を UI へ反映する。画質変更失敗時は既存再生を継続したまま `userFeedbackMessage` のみで通知する。

### 2. 変更・新設ファイル一覧

- [PlaybackEngine.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/PlaybackEngine.kt), [NicoPlaybackManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/NicoPlaybackManager.kt)
- [PlaybackRequestCoordinator.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlaybackRequestCoordinator.kt), [PlayerQualityAndRetryOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerQualityAndRetryOperations.kt)
- [PlayerViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerViewModel.kt), [PlayerPlaybackTransitions.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerPlaybackTransitions.kt), [PlayerResumeHelper.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerResumeHelper.kt)
- **再生開始・失敗時再試行・画質切替調停**:
  - [PlaybackRequestCoordinator.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlaybackRequestCoordinator.kt) / [PlayerQualityAndRetryOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerQualityAndRetryOperations.kt)
  - テスト: [PlaybackRequestCoordinatorTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlaybackRequestCoordinatorTest.kt), [PlayerRetryAndQualityTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerRetryAndQualityTest.kt)

---

## Batch M66-2b: PiP・通常画面・ミニプレイヤー・ウィジェット操作統一（`R-013`）

### 1. 責務と概要

バッファリング中 (`STATE_BUFFERING`) にユーザーが再生／一時停止を切り替えた際、PiP・通常画面・ミニプレイヤー・ウィジェットのすべてで Pause/Play アイコンとトグル動作が反転・不整合を起こさないよう、`isActiveOrBuffering`（実再生中または `playWhenReady == true` のバッファ中）を操作状態の共通基準として統一した。一方で弾幕の時間補間および自動 PiP 突入判定 (`PipAutoEnterPolicy`) は従来通り実再生状態 (`isPlaying`) のみを参照する。

### 2. 変更・新設ファイル一覧

- [PlaybackState.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/model/PlaybackState.kt), [PlaybackSnapshot.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/model/PlaybackSnapshot.kt), [PlaybackCommandDispatcher.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/PlaybackCommandDispatcher.kt), [NicoPlaybackManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/NicoPlaybackManager.kt)
- [PipAutoEnterPolicy.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PipAutoEnterPolicy.kt), [PipAutoEnterCoordinator.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PipAutoEnterCoordinator.kt), [PipHelper.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PipHelper.kt), [MainActivity.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/MainActivity.kt)
- [VideoPlayerSurface.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/VideoPlayerSurface.kt), [FloatingMiniPlayer.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/FloatingMiniPlayer.kt)
- テスト: [PipAutoEnterPolicyTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PipAutoEnterPolicyTest.kt), [PlaybackControlStateParityTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/player/PlaybackControlStateParityTest.kt), [SessionIsolationTestFixtures.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/session/SessionIsolationTestFixtures.kt)

---

## Batch M66-2c: リアクション世代照合とコメント削除失敗の非破壊復元（`R-016`, `R-017`）

### 1. 責務と概要

- **非破壊的なコメント削除ロールバック（`R-016`）**: `PlayerCommentOperations.deleteComment` の失敗時、削除前リストや旧 `ngConfig` へ丸ごと戻さず、最新の `uiState.value.comments` 上に対象コメントのみを復元し、最新の `ngConfig` を再適用することで、削除待ち中に投稿された新着コメントや変更した NG 設定を保持する。
- **リアクション系非同期の世代・動画 ID 整合（`R-017`）**: `PlayerViewModel` には `PlaybackRequestCoordinator.isVideoGenerationCurrent` と `cancelPlaybackScopedJobs()`、送信中フラグの `playVideo`/`closePlayer` 時リセットを導入し、機能分割と 300 行制限維持のためコメント操作を `PlayerCommentOperations.kt` へ分離した。`ShortsViewModel` には `activeShortGeneration` と `cancelInteractionJobs()`・`followSyncJob` を追加し、プレイリスト操作を `ShortsPlaylistOperations.kt` へ分離のうえ、ページ遷移・再生停止・閉鎖時の遅延応答上書きを完全に遮断した。

### 2. 変更・新設ファイル一覧

- [PlaybackRequestCoordinator.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlaybackRequestCoordinator.kt), [PlayerPlaybackTransitions.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerPlaybackTransitions.kt), [PlayerViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerViewModel.kt)
- [PlayerInteractionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerInteractionOperations.kt), [PlayerCommentOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerCommentOperations.kt), [PlayerNicoruOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerNicoruOperations.kt)
- [ShortsViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsViewModel.kt), [ShortsPageLoadOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsPageLoadOperations.kt), [ShortsSessionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsSessionOperations.kt), [ShortsQueueOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsQueueOperations.kt), [ShortsInteractionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsInteractionOperations.kt), [ShortsPlaylistOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsPlaylistOperations.kt)
- テスト: [InteractionRaceAndRollbackTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/InteractionRaceAndRollbackTest.kt)

---

## Batch M66-2d: `DownloadEnqueueResult` 貫通と予約/失敗の集計分離（`R-025`）

### 1. 責務と概要

オフライン保存予約の戻り値 `Boolean` による「既登録」「削除中」「DB失敗」「サービス起動失敗」の識別欠落を解消するため、5 状態の `DownloadEnqueueResult` シールド型を新設し、`DownloadDao`〜`DownloadRepository`〜`OfflineDownloadOperations`〜`OfflineDownloadManager`〜プレイヤー／ショート／`MainShellVideoActionHost` 呼び出し元まで貫通させた。一括予約 (`enqueueBatch` / `BatchEnqueueAccumulator`) では既登録 (`AlreadyRegistered`) を `skippedCount`、削除中や失敗を `failedCount` として正確に集計する。

### 2. 変更・新設ファイル一覧

- [DownloadEnqueueResult.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/model/DownloadEnqueueResult.kt), [SafeLog.kt](../app/src/main/java/com/github/stm7128/hycohyco/util/SafeLog.kt)
- [DownloadDao.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/DownloadDao.kt), [DownloadRepository.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/repository/DownloadRepository.kt), [DownloadRepositoryImpl.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/DownloadRepositoryImpl.kt)
- [OfflineDownloadOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadOperations.kt), [OfflineBatchEnqueueHelper.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineBatchEnqueueHelper.kt), [OfflineDownloadManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadManager.kt)
- [PlayerViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerViewModel.kt), [PlayerPlaybackControls.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerPlaybackControls.kt), [MainShellVideoActionHost.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/main/MainShellVideoActionHost.kt), [ShortsInteractionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsInteractionOperations.kt)
- テスト: [DownloadEnqueueResultTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/DownloadEnqueueResultTest.kt), [OfflineBatchEnqueueTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineBatchEnqueueTest.kt), [OfflineDownloadOperationsTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadOperationsTest.kt), [DownloadDaoAndroidTest.kt](../app/src/androidTest/java/com/github/stm7128/hycohyco/data/local/db/DownloadDaoAndroidTest.kt)

---

## Batch M66-3a: バックアップ往復検証と原子性・プレイリスト順序正規化（`R-002`, `R-008`）

### 1. 責務と概要

- **書き出し/復元共通検証と失敗 7 分類（`R-002`）**: `BackupImportValidation` にインポート・エクスポート共通の形式/上限/ID/URL/正規表現/弾幕範囲補正＆サマリ生成を集約し、`BackupPreferencesCoordinator` で共有 `DataStore<Preferences>` への単一 `edit` 適用と対象キー限定スナップショット・ロールバックを実装した。SQLite 失敗時・キャンセル時の設定巻き戻し、ロールバック失敗の明示通知、`notifyDataChanged()` 失敗分離 (`notifyFailed`) まで一貫して処理する。
- **決定的レガシー ID とマージ後 `order_index` 正規化（`R-008`）**: `HycoDatabaseBatchImporter` で ID 省略プレイリストに `legacy-pl-` 接頭辞付きのタイトル・`createdAt`・全動画 ID 列 SHA-256（重複時は出現順サフィックス）を割り当て、マージ時はバックアップ順を先頭に・既存ローカル固有項目を末尾に保って `0..N-1` へ連番正規化し、2 回連続インポートのべき等性を保証した。

### 2. 変更・新設ファイル一覧

- [BackupModels.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupModels.kt), [BackupImportValidation.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupImportValidation.kt), [BackupPreferencesCoordinator.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupPreferencesCoordinator.kt), [BackupManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupManager.kt)
- [ThemePreferencesDataSource.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/ThemePreferencesDataSource.kt), [PlayerPreferencesDataSource.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/PlayerPreferencesDataSource.kt), [NgPreferencesDataSource.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/NgPreferencesDataSource.kt)
- [HycoDatabaseBatchImporter.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabaseBatchImporter.kt), [SettingsBackupSection.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsBackupSection.kt)
- テスト: [BackupRoundTripAndRollbackTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/backup/BackupRoundTripAndRollbackTest.kt), [HycoDatabaseBackupMergeAndroidTest.kt](../app/src/androidTest/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabaseBackupMergeAndroidTest.kt)

---

## Batch M66-3b: 起動時 DL 復旧・実行直前アカウント照合・DB v6 移行（`R-018`）

### 1. 責務と概要

- **DB スキーマ v6 (`owner_account_key`) と移行**: `HycoDatabaseHelper.DATABASE_VERSION` を `5` → `6` へ引き上げ、`HycoDatabaseMigrations` で既存 `downloaded_videos` に `owner_account_key`（既定 `UNKNOWN`）を追加した。未ログイン時予約の `GUEST` と明確に区別する。
- **起動時 DL 復旧と排他/キュー反映保証**: `HycoHycoApp.onCreate` および予約前に `OfflineDownloadManager` の `Mutex` 下で一度だけ復旧を実行し、`COMPLETED` を維持、`DOWNLOADING` は途中ファイル削除のうえ `FAILED` へ、同一アカウントの `QUEUED` はサービスへ再投入して `OfflineDownloadQueueSyncNotifier` でキュー反映まで確認（開始/DB 読込/確認失敗時は `FAILED`）する。異アカウントおよび `UNKNOWN` は通信せず `FAILED` へ移行する。
- **DL 実行直前の認証照合**: `OfflineDownloader.downloadVideo` 先頭で `resolveVerifiedDownloadCookie` により予約元アカウントと現在セッションの一致を検証し、待機中のアカウント切替時は通信・途中ファイル作成前に `DownloadAccountMismatchException` で中断する。

### 2. 変更・新設ファイル一覧

- [DownloadedVideoItem.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/model/DownloadedVideoItem.kt), [HycoDatabaseHelper.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabaseHelper.kt), [HycoDatabaseMigrations.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabaseMigrations.kt), [DownloadDao.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/DownloadDao.kt)
- [OfflineDownloadRecovery.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadRecovery.kt), [OfflineDownloadManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadManager.kt), [OfflineDownloader.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloader.kt), [OfflineDownloadOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadOperations.kt), [OfflineDownloadQueueSync.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadQueueSync.kt), [OfflineDownloadService.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadService.kt)
- [AppModule.kt](../app/src/main/java/com/github/stm7128/hycohyco/di/AppModule.kt), [HycoHycoApp.kt](../app/src/main/java/com/github/stm7128/hycohyco/HycoHycoApp.kt)
- テスト: [OfflineDownloadRecoveryTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadRecoveryTest.kt), [HycoDatabaseMigrationsAndroidTest.kt](../app/src/androidTest/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabaseMigrationsAndroidTest.kt)

---

## Batch M66-3c: SQLite プレイリスト追加順の単一トランザクション化（`R-020`）

### 1. 責務と概要

`LibraryRepositoryImpl.addVideoToPlaylist` がトランザクション外で `getPlaylistVideos` を読み出してから `insertPlaylistItem` を呼ぶ TOCTOU 競合を解消するため、`HycoDatabasePlaylistOps.kt` (`appendOrUpdatePlaylistItem`) を新設し、既存 `order_index` 照会・`COALESCE(MAX(order_index), -1) + 1` 採番・挿入・`updated_at` 更新を単一の SQLite トランザクション内で完結させた。

### 2. 変更・新設ファイル一覧

- [HycoDatabasePlaylistOps.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabasePlaylistOps.kt), [LibraryRepositoryImpl.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/LibraryRepositoryImpl.kt)
- テスト: [HycoDatabasePlaylistOpsAndroidTest.kt](../app/src/androidTest/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabasePlaylistOpsAndroidTest.kt)

---

## Batch M66-4a: 画像メモリ予算・コメント変更系 URL 検証・リリースログ整理（`R-007`, `R-011`, `R-029`）

### 1. 責務と概要

- **画像受信メモリ予算と並列制限（`R-007`）**: `HycoImageDownloadGuard` を新設し、非同期画像取得に `parseHttpsUrl` 検証・`Semaphore(MAX_CONCURRENT_IMAGE_FETCHES = 6)`・`readBoundedResponse(MAX_ASYNC_IMAGE_BYTES = 8 MiB)` を導入。`HycoAsyncImage` からは `followRedirects = false` 派生クライアント越しに呼び出し、申告超過・チャンク超過・不正 URL 時も代替 UI に安全フォールバックする。
- **コメント変更系サーバー URL 共通検証（`R-011`）**: `NicoTrustedUrls.nicoCommentEndpointUrl` を新設して `NicoCommentApiClient` と `NicoInteractionApiClient`（`postComment` / `deleteComment` / `postNicoru`）の接続先検証を統一し、`NicoInteractionApiClient` へ `followRedirects = false` 派生クライアントを適用。さらに `InteractionRepositoryImpl` ではキー取得 API（`getPostKey` / `getDeleteKey` / `getNicoruKey`）呼び出し前に `serverUrl` を事前拒否する。
- **リリースログ整理と依存削除（`R-029`）**: 未使用だった `libs.ktor.client.logging` 依存を `app/build.gradle.kts` から削除。`SafeLog` へ `SafeLogConfig.isDebugBuild`（`HycoHycoApp.onCreate` で `FLAG_DEBUGGABLE` から設定）と `sanitizeLogText` を導入し、Release 時は `safeLogD` を抑止、`safeLogW`/`safeLogE` はサニタイズ済み要約＋`[例外クラス名]` のみ出力して `Throwable` や生メッセージ・認証情報を出力しない構成へ統一し、全 `android.util.Log` 直接呼び出しと `.message` 文字列補間を移行した。

### 2. 変更・新設ファイル一覧

- [HycoImageDownloadGuard.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/HycoImageDownloadGuard.kt), [HycoAsyncImage.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/HycoAsyncImage.kt), [ExternalWebLink.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/ExternalWebLink.kt)
- [NicoTrustedUrls.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/api/NicoTrustedUrls.kt), [NicoCommentApiClient.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/api/NicoCommentApiClient.kt), [NicoInteractionApiClient.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/api/NicoInteractionApiClient.kt), [InteractionRepositoryImpl.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/InteractionRepositoryImpl.kt)
- [SafeLog.kt](../app/src/main/java/com/github/stm7128/hycohyco/util/SafeLog.kt), [WebLoginCookies.kt](../app/src/main/java/com/github/stm7128/hycohyco/util/WebLoginCookies.kt), [HycoHycoApp.kt](../app/src/main/java/com/github/stm7128/hycohyco/HycoHycoApp.kt), [build.gradle.kts](../app/build.gradle.kts)
- ログ移行先: `NicoAuthApiClient.kt`, `NicoSearchApiClient.kt`, `NicoWatchApiClient.kt`, `AuthPreferencesDataSource.kt`, `AuthStoreMigration.kt`, `OfflineDownloadService.kt`, `PlaybackCommandDispatcher.kt`, `HycoPlayerWidget.kt`, `HycoPlayerWidgetActions.kt`, `HycoPlayerWidgetReceiver.kt`, `HycoWidgetUpdater.kt`, `HomeSessionOperations.kt`, `LibraryCloudHistoryOperations.kt`, `LibraryCloudMylistOperations.kt`, `LibraryCloudNicoruHistoryOperations.kt`
- テスト: [HycoImageDownloadGuardTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/common/HycoImageDownloadGuardTest.kt), [NicoInteractionApiClientTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/api/NicoInteractionApiClientTest.kt), [ReleaseLogSanitizationTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/util/ReleaseLogSanitizationTest.kt)

---

## Batch M66-4b: `SigningInfo` 準拠 APK 署名検証・配布サプライチェーン固定（`R-009`, `R-010`）

### 1. 責務と概要

- **`SigningInfo` 準拠の複数署名・鍵更新検証（`R-009`）**: `ApkPackageVerifier` へ `ApkSigningProfile`（`hasMultipleSigners` + 署名 SHA-256 列）を導入し、`hasMultipleSigners()` 時は `apkContentsSigners` 集合の全一致を必須化（部分一致を拒否）、単独署名時は `signingCertificateHistory` に基づく現行鍵一致および順方向鍵更新のみを許可し、未継承履歴・過去鍵への逆方向回転を拒否する判定へ改めた。
- **CI / Release 配布サプライチェーン固定（`R-010`）**: `.github/workflows/release.yml` と `.github/workflows/android-ci.yml` の外部 Action（`actions/checkout`, `actions/setup-java`, `gradle/actions/setup-gradle`）をすべて 40 桁コミット SHA で固定し、`gradle/wrapper/gradle-wrapper.properties` へ公式 `gradle-9.9.3-bin.zip` の `distributionSha256Sum` を固定した。あわせて `.github/scripts/test_supply_chain_pinning.py` で継続検証する。

### 2. 変更・新設ファイル一覧

- [ApkPackageVerifier.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/update/ApkPackageVerifier.kt)
- [release.yml](../.github/workflows/release.yml), [android-ci.yml](../.github/workflows/android-ci.yml), [gradle-wrapper.properties](../gradle/wrapper/gradle-wrapper.properties)
- テスト: [ApkPackageVerifierTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/update/ApkPackageVerifierTest.kt), [test_supply_chain_pinning.py](../.github/scripts/test_supply_chain_pinning.py)

---

## Batch M66-5a: 検索直開き修正・タグ削除確認・コメント下書き＆事前ログイン導線（`R-012`, `R-015`, `R-030`）

### 1. 責務と概要

- **検索 IME 単独一致のみ直開き（`R-012`）**: `NicoUrlParser.parseDirectSearchInput` を新設し、`SearchScreen` の IME 検索確定時は入力全体が単独の URL または ID（`sm9` 等）に一致した場合のみ直開きし、`sm9 解説` や投稿者名検索は通常検索へ進める。一方で `DirectVideoJumpCard` と外部共有インテント向け `NicoUrlParser.parse` は従来仕様を維持した。
- **一括タグ削除の対象確認と全ロック時無効化（`R-015`）**: `VideoTagEditOperations.buildBatchTagDeletePlan` で削除対象件数・ロック中除外件数・実行可否を算出し、`VideoTagEditSheet` では全ロック時に「まとめて削除」を無効化、タップ時は `TagBatchDeleteConfirmDialog` で件数・対象プレビュー・ロック除外数を確認してから送信するよう改めた（個別 1 タップ削除は維持）。
- **アカウント×動画別コメント下書きと事前ログイン導線（`R-030` / `UX-10`）**: `CommentDraftStore` を DI シングルトンとして導入し、通常・ショートとも `(accountKey, videoId)` 単位で下書きを保持・分離し、投稿成功時のみ対象動画の下書きを消去し失敗時は保持して再送信できるようにした。あわせて `MainShellScreen` へルート `LoginSheet` ＋ `LocalLoginLauncher` を配置し、`CommentInputSheet`・`LibraryTabContainers`・`HomeFollowFeedView` の未ログイン画面から直接ログインできるようにした。

### 2. 変更・新設ファイル一覧

- [NicoUrlParser.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/util/NicoUrlParser.kt), [SearchScreen.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/search/SearchScreen.kt)
- [VideoTagEditOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/video/VideoTagEditOperations.kt), [VideoTagEditSheet.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/video/VideoTagEditSheet.kt), [VideoTagDialogs.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/video/VideoTagDialogs.kt)
- [LoginNavigation.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/LoginNavigation.kt), [CommentDraftStore.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/CommentDraftStore.kt), [CommentInputSheet.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/CommentInputSheet.kt)
- [AppModule.kt](../app/src/main/java/com/github/stm7128/hycohyco/di/AppModule.kt), [ViewModelModule.kt](../app/src/main/java/com/github/stm7128/hycohyco/di/ViewModelModule.kt), [MainShellScreen.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/main/MainShellScreen.kt), [MainShellPlayerOverlays.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/main/MainShellPlayerOverlays.kt)
- [PlayerUiState.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerUiState.kt), [PlayerViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerViewModel.kt), [PlayerSessionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerSessionOperations.kt), [PlayerCommentOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerCommentOperations.kt), [PlayerDialogsAndSheets.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerDialogsAndSheets.kt)
- [ShortsUiState.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsUiState.kt), [ShortsViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsViewModel.kt), [ShortsSessionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsSessionOperations.kt), [ShortsPageLoadOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsPageLoadOperations.kt), [ShortsInteractionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsInteractionOperations.kt), [ShortsDialogsAndSheets.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsDialogsAndSheets.kt)
- [LibraryTabContainers.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryTabContainers.kt), [HomeFollowFeedView.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/home/HomeFollowFeedView.kt)
- テスト: [SearchDirectOpenRuleTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/search/SearchDirectOpenRuleTest.kt), [VideoTagMutationHelperTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/repository/VideoTagMutationHelperTest.kt), [CommentDraftStateTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/CommentDraftStateTest.kt)

---

## Batch M66-5b: アクセシビリティ・テーマコントラスト・非対応設定・通知権限タイミング（`R-014`, `R-019`, `R-027`, `R-028`）

### 1. 責務と概要

- **シークバー Semantics（`R-014`）**: 共通ヘルパー `SeekBarAccessibility.kt` (`hycoSeekBarSemantics`) を新設し、`HycoVideoSeekBar`・`InteractiveMiniBottomSeekBar`・`ShortsBottomSeekBar` へ適用した。シーク可能時（`durationMs > 0`）は `progressBarRangeInfo`（200ms 更新での毎フレーム読み上げ抑止のため 1% 刻み量子化）と `setProgress` を公開し、長さ未確定時（`<= 0`）は `ProgressBarRangeInfo.Indeterminate` として安全に操作を無効化する。
- **通知権限の要求タイミング最適化（`R-019`）**: `MainActivity.onCreate()` 直後の無条件 `POST_NOTIFICATIONS` 要求を廃止し、`NotificationPermissionCoordinator` を新設。再生開始時 (`PLAYBACK`) とオフライン保存起動時 (`DOWNLOAD`) に機能別の理由ダイアログを表示してから OS 権限画面へ誘導し、拒否時も閲覧・操作を継続できるようにした。
- **HyperOS 塗りボタン・エラー通常文字の WCAG AA 4.5:1 適合（`R-027`）**: `HycoThemeSchemes.kt` と `HycoButtons.kt` でブランド図形用の `HyperOsPrimaryBlue` を保ちつつ、通常文字を載せる塗りボタンに `HyperOsFilledButtonBlue` (`#0066CC`・白対比 5.57:1) と `HyperOsFilledButtonDestructiveRed` (`#C9241D`・白対比 5.60:1)、明暗エラー文字に `HyperOsLightErrorRed` / `HyperOsDarkErrorRed` を採用した。
- **API 31 未満の Dynamic Color 無効化（`R-028`）**: `SettingsThemeSection` に `resolveDynamicColorPreferenceUi` を導入し、Android 12 (`API 31`) 未満では保存済み設定値を書き換えずにスイッチを無効化して非対応理由を表示する。

### 2. 変更・新設ファイル一覧

- [SeekBarAccessibility.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/SeekBarAccessibility.kt), [HycoVideoSeekBar.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/HycoVideoSeekBar.kt), [InteractiveMiniBottomSeekBar.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/InteractiveMiniBottomSeekBar.kt), [ShortsControlComponents.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsControlComponents.kt)
- [NotificationPermissionCoordinator.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/NotificationPermissionCoordinator.kt), [MainActivity.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/MainActivity.kt), [MainShellPlayerOverlays.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/main/MainShellPlayerOverlays.kt), [MainShellVideoActionHost.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/main/MainShellVideoActionHost.kt), [ShortsPagerScreen.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsPagerScreen.kt), [ShortsDialogsAndSheets.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsDialogsAndSheets.kt), [LibraryScreen.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryScreen.kt)
- [HycoThemeSchemes.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/designsystem/HycoThemeSchemes.kt), [HycoButtons.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/designsystem/components/HycoButtons.kt), [SettingsThemeSection.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsThemeSection.kt)
- テスト: [SeekBarSemanticsLogicTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/SeekBarSemanticsLogicTest.kt), [NotificationPermissionTimingTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/common/NotificationPermissionTimingTest.kt), [HycoThemeColorsTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/designsystem/HycoThemeColorsTest.kt)

---

## Batch M66-5c: 弾幕倍率・速度レイアウト統一＆二重倍率解消（`R-021`）

### 1. 責務と概要

- **文字倍率・速度倍率のレイアウト計算への統一組み込み**: `DanmakuScaleMetrics` を新設し、文字サイズ倍率（`0.5f..2.0f`）をフォント寸法・行高・複数行 95% 安全枠・固定コメント 94% 安全枠の計算前に反映させ、あわせて基準レーン高さと動的レーン数（`resolveBaseLaneHeight` / `resolveLaneCount`）により 75%/100%/125% や `BIG`/`MEDIUM`/`SMALL` 混在時でもレーンが重ならないようにした。さらに `NAKA` コメントの表示期間・`selfHeadLeaveScreenMs` 衝突判定にも `speedScale` を反映した。
- **Canvas 側の二重倍率・二重速度の廃止**: `DanmakuCanvas` から `settings.scale` の再乗算を撤去してビューポート倍率 `scale` のみを乗じる構成へ統一し、`DanmakuRenderItem.calculateVirtualX` も `appliedSpeedScale` を考慮して二重割り算を防止した。
- **全 7 生成経路統一と非同期再計算の世代・対象照合**: `DanmakuRenderPipeline` を経由して通常再生（`PlayerPlaybackControls`）・コメント投稿削除（`PlayerCommentOperations`）・過去ログ（`PlayerPastLogOperations`）・オフライン（`PlayerOfflinePlaybackHelper`）・ショート再生（`ShortsPageLoadOperations`）・先読み/再計算（`ShortsQueueOperations`）・ショート投稿（`ShortsInteractionOperations`）の全経路へ設定を反映した。`scale`/`speedScale`/`ngConfig` 変更時は `danmakuLayoutGeneration`・動画 ID・`ngConfig`・`(scale, speedScale)` の一致検証付きで非同期再計算し、高速切替や動画切替で旧結果が混入しないようにした。

### 2. 変更・新設ファイル一覧

- [DanmakuScaleMetrics.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuScaleMetrics.kt), [DanmakuRenderPipeline.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuRenderPipeline.kt)
- [DanmakuRenderItem.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuRenderItem.kt), [DanmakuLayoutEngine.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutEngine.kt), [DanmakuCanvas.kt](../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuCanvas.kt)
- [PlayerViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerViewModel.kt), [PlayerPlaybackControls.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerPlaybackControls.kt), [PlayerSessionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerSessionOperations.kt), [PlayerCommentOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerCommentOperations.kt), [PlayerPastLogOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerPastLogOperations.kt), [PlayerOfflinePlaybackHelper.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerOfflinePlaybackHelper.kt)
- [ShortsViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsViewModel.kt), [ShortsSessionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsSessionOperations.kt), [ShortsQueueOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsQueueOperations.kt), [ShortsPageLoadOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsPageLoadOperations.kt), [ShortsInteractionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsInteractionOperations.kt)
- テスト: [DanmakuLayoutScaleTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutScaleTest.kt)

---

## Batch M66-6a: 仕様書・アーキテクチャ同期 & 表示順連続再生統一（`R-026` + `D-4`）

### 1. 責務と概要

- **ローカルプレイリストの表示順連続再生（`D-4`）**: `PlaylistDetailView` に `resolveDisplayedPlaylistVideoIds` と表示順 `displayedVideoIds` を導入し、「▶ 全曲再生」および個別動画タップ時の双方で画面上のソート済み順（`sortedSummaries`）と表示インデックスのまま再生キューへ渡すように統一した（手動並べ替えで保存された SQLite `orderIndex` は変更しない）。
- **終了時保存寿命・タイマー所有整理（`R-026`）**: `AppModule` にプロセス寿命の `named("applicationIoScope")`（`SupervisorJob() + Dispatchers.IO`）とプロセス寿命 `SleepTimerManager` ↔ `NicoPlaybackManager` 接続を明示化し、`ViewModelModule` 経由で `PlayerViewModel.persistOnClearedProgress()` へ注入。`viewModelScope` 終了後のベストエフォート保存失敗時も `CancellationException` 以外を `safeLogW` で記録してクラッシュを防ぐ構成とした。
- **ルート `EGM.md` / `doc/FILE_GUIDE.md` / `EGM.md` 全体同期（`R-026`）**: `HycoPlaybackService` が `ui` で参照するのは通知タップ先 `MainActivity` のみでウィジェット監視起動は `HycoHycoApp` である点、および `NicoWebLoginNavigation` の認証遷移が HTTPS（port 443）限定である点をルート `EGM.md`・`doc/00_overview.md`・`doc/03_player_service.md` へ反映し、`doc/FILE_GUIDE.md` の未記載 6 ファイルと各パッケージ `EGM.md` の未記載 4 ファイル（＋`di/EGM.md`, `ui/library/EGM.md`, `ui/player/EGM.md`）を完全に同期した。

### 2. 変更・新設ファイル一覧

- [PlaylistDetailView.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/PlaylistDetailView.kt), [LibraryScreen.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryScreen.kt)
- [AppModule.kt](../app/src/main/java/com/github/stm7128/hycohyco/di/AppModule.kt), [ViewModelModule.kt](../app/src/main/java/com/github/stm7128/hycohyco/di/ViewModelModule.kt), [PlayerViewModel.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerViewModel.kt)
- ドキュメント: [EGM.md](../EGM.md), [doc/FILE_GUIDE.md](FILE_GUIDE.md), [doc/00_overview.md](00_overview.md), [doc/03_player_service.md](03_player_service.md) ほか関係 `EGM.md`
- テスト: [PlaylistDisplayOrderPlaybackTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/library/PlaylistDisplayOrderPlaybackTest.kt), [PlayerOnClearedPersistenceTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerOnClearedPersistenceTest.kt)

> [!NOTE]
> `M66-6b`（`R-023`: ProGuard 広域 keep の 1 ライブラリ単位最適化）は設計判断 `D-1` に基づき本編完了後の別検証枠として保留しています。

---

## Batch M66-6c: 実装レビュー是正（復元前確認・コメント所有初期化・初回画質競合・DL 同期競合）

### 1. 責務と概要

- **バックアップ復元前の確認画面 & 非バックアップ JSON 拒否（`R-002`・`R-008`）**: `decodePreparedBackupForImport` にルート `JsonObject` ＋`version`・バックアップ構成セクションキー必須検証（`{}` 等拒否）を追加し、あわせて `BackupNgRegexValidator.kt` を分離して 300 行制限を維持した。`BackupManager.previewImportBackup` / `applyPreparedImport` と `SettingsBackupSection` の `HycoAlertDialog` により、ファイル選択後にマージ/上書き方針・復元件数・除外/補正理由を確認してから適用する 3 段階フローを実装した。
- **アカウント切替後のコメント所有情報初期化・再取得・世代照合（`R-001`）**: `CommentItem.clearAccountOwnership()` を新設し、通常 (`PlayerSessionOperations`)・ショート (`ShortsSessionOperations`) 双方でセッション切替時に即座に `isMyComment` / `nicoruId` と `danmakuRenderItems` を初期化するとともに、オンライン通常再生時は新セッションでコメントを再取得するよう修正した。`PlayerPastLogOperations.loadCommentsWithTimestamp` でも取得前後に `expectedSession` と `playbackGeneration` を照合して遅延応答を破棄する。
- **初回再生準備中の画質変更競合 & `hasPreparedCurrentVideo` 整合（`R-005`）**: `PlaybackRequestCoordinator.markPreparedByQualityChange` を追加し、未準備中の `changeQuality` 成功時は準備済み昇格とレジューム位置復元を行い、未準備時の `changeQuality` 失敗時はオフライン代替または再試行可能な `errorMessage` へ遷移するようにした。
- **DL キュー同期待機競合と途中ファイル削除 `IOException` 継続（`R-018`）**: `OfflineDownloadManager` に `syncMutex` を追加してキュー同期を直列化しつつ、`OfflineDownloadQueueSyncNotifier` を複数待機リスト管理へ変更して先行待機キャンセルを解消した。また `recoverInterruptedDownloads` で `CancellationException` を再送出しながら `IOException` 等を項目単位で捕捉して後続復旧を継続し、`HomeSessionOperations` の末尾空行 1 件を除去した。

### 2. 変更・新設ファイル一覧

- [BackupNgRegexValidator.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupNgRegexValidator.kt), [BackupImportValidation.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupImportValidation.kt), [BackupModels.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupModels.kt), [BackupManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupManager.kt), [SettingsBackupSection.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsBackupSection.kt)
- [CommentItem.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/model/CommentItem.kt), [PlayerSessionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerSessionOperations.kt), [PlayerPastLogOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerPastLogOperations.kt), [ShortsSessionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsSessionOperations.kt)
- [PlaybackRequestCoordinator.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlaybackRequestCoordinator.kt), [PlayerQualityAndRetryOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerQualityAndRetryOperations.kt)
- [OfflineDownloadQueueSync.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadQueueSync.kt), [OfflineDownloadManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadManager.kt), [HomeSessionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/home/HomeSessionOperations.kt)
- テスト: [BackupRoundTripAndRollbackTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/backup/BackupRoundTripAndRollbackTest.kt), [OfflineDownloadRecoveryTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadRecoveryTest.kt), [PlayerRetryAndQualityTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerRetryAndQualityTest.kt), [PlayerCommentSessionIsolationTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerCommentSessionIsolationTest.kt)

---

## Batch M66-6d: 再レビュー是正 & ユーザー提案反映（部分保護＆項目選択・オフライン所有除去・過去ログ読込解除・DL 要求 ID 照合・更新確認間隔設定）

### 1. 責務と概要

- **部分バックアップ復元時の既存設定保護 & `HycoCheckbox` 項目選択（`R-002`・`R-008` + 提案 A）**: JSON 内に実際に含まれているセクションのみを表す `BackupImportSections` とユーザー選択状態を管理し、`BackupPreferencesCoordinator` でもプレイヤー設定キー (`ALL_PLAYER_SETTINGS_KEYS`) と弾幕設定キー (`ALL_DANMAKU_KEYS`) を分離した。ファイルに含まれないセクションおよび `SettingsBackupConfirmDialog`（新設 `HycoCheckbox` 使用）でチェックを外したセクションは DataStore スナップショット/書き込みおよび SQLite 統合の双方から除外され、既存設定・NG・履歴を初期値で上書きしない。
- **オフライン動画再生時の旧アカウント所有情報除去（`R-001`）**: `DownloadRepositoryImpl.loadLocalComments` の復号時と `PlayerOfflinePlaybackHelper` の弾幕生成・オフライン再生適用時の双方で `clearAccountOwnership()` を適用し、別アカウント切替後に保存済み動画を開いても旧アカウントの `isMyComment` / `nicoruId` が復活しないようにした。
- **過去ログ読込中のアカウント切替時 `isCommentLoading` 残存解消（`R-001`）**: `PlayerSessionOperations.resetSessionBoundState` 内で `commentLoadJob?.cancel()` と同時に `isCommentLoading = false` を同期リセットした。
- **DL キュー同期タイムアウト後の遅延完了通知混入防止（`R-018`）**: `OfflineDownloadQueueSyncNotifier` に `AtomicLong` ベースの `syncRequestId` 追跡を導入し、`requestQueuedDownloadSync` → `OfflineDownloadService.syncQueue` の Intent 経由で同一要求 ID の待機ハンドルのみを完了させることで、5 秒タイムアウト後に遅延到着した完了/失敗通知が後続同期を誤完了させない構造にした。
- **アップデート自動確認間隔の設定化（提案 B）**: `AppUpdateCheckInterval`（6 時間 / 12 時間 / 24 時間〔既定〕 / 3 日 / 7 日）を追加して `AppUpdatePreferencesDataSource` で永続化し、`AppUpdatePolicy.shouldRunAutoCheck` と `AppUpdateController.checkOnLaunchIfNeeded` で適用するとともに、`SettingsAppInfoSection` に `HycoDropdownPreference`（「アップデート確認間隔」）を配置した。

### 2. 変更・新設ファイル一覧

- [BackupModels.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupModels.kt), [BackupImportValidation.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupImportValidation.kt), [BackupPreferencesCoordinator.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupPreferencesCoordinator.kt), [BackupManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupManager.kt)
- [HycoControls.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/designsystem/components/HycoControls.kt), [SettingsBackupSection.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsBackupSection.kt), [SettingsBackupConfirmDialog.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsBackupConfirmDialog.kt)
- [DownloadRepositoryImpl.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/DownloadRepositoryImpl.kt), [PlayerOfflinePlaybackHelper.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerOfflinePlaybackHelper.kt), [PlayerSessionOperations.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerSessionOperations.kt)
- [OfflineDownloadQueueSync.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadQueueSync.kt), [OfflineDownloadService.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadService.kt), [OfflineDownloadManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadManager.kt)
- [AppUpdateInfo.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/model/AppUpdateInfo.kt), [AppUpdatePreferencesDataSource.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/AppUpdatePreferencesDataSource.kt), [AppUpdateUiModels.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/AppUpdateUiModels.kt), [AppUpdateController.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/common/AppUpdateController.kt), [SettingsAppInfoSection.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsAppInfoSection.kt)
- テスト: [BackupRoundTripAndRollbackTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/backup/BackupRoundTripAndRollbackTest.kt), [OfflineCommentOwnershipTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/OfflineCommentOwnershipTest.kt), [PlayerCommentSessionIsolationTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerCommentSessionIsolationTest.kt), [OfflineDownloadRecoveryTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadRecoveryTest.kt), [AppUpdateInfoTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/domain/model/AppUpdateInfoTest.kt)

---

## Batch M66-6e: 最終軽微改善（バックアップ選択別集計・NG 正規表現件数合算・DL 進行済み保護・確認表示共通化）

### 1. 責務と概要

- **選択項目限定の除外・補正集計**: `BackupSectionReports` にセクション別検証結果を保持し、`BackupImportPreview.validationReportFor` および `BackupManager.applyPreparedPayload` が選択かつファイル含有セクションのみの除外・補正件数／理由を集計するよう修正した。
- **NG 設定件数への有効正規表現合算**: `BackupManager` のプレビュー・復元結果サマリーの双方で `ngWords.size + ngUserIds.size + prepared.compiledNgRegexes.size` を算出し、正規表現のみ登録された場合でも 0 件表示にならないようにした。
- **DL 同期確認時の進行済み状態保護**: `OfflineDownloadManager.confirmQueueSync` で未確認 ID の DB 状態を再照合し、`DOWNLOADING` または `COMPLETED` へ進んだ項目を失敗集計対象から除外した。
- **確認 UI・テスト表示ロジックの共通化**: `BackupImportConfirmation.kt` に `BackupImportSectionKind`・`buildBackupImportConfirmRows`・`buildBackupImportValidationNotice` をまとめ、`SettingsBackupConfirmDialog` と `buildBackupImportConfirmMessage` の双方で同一ロジックを参照させた。

### 2. 変更・新設ファイル一覧

- [BackupModels.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupModels.kt), [BackupImportConfirmation.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupImportConfirmation.kt), [BackupImportValidation.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupImportValidation.kt), [BackupManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupManager.kt), [SettingsBackupConfirmDialog.kt](../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsBackupConfirmDialog.kt)
- [OfflineDownloadManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadManager.kt)
- テスト: [BackupImportValidationTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/backup/BackupImportValidationTest.kt), [DownloadEnqueueResultTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/DownloadEnqueueResultTest.kt)

---

## Batch M66-6f: M66 完了判定前最終是正（DL 状態遷移の原子性確保・NG 件数共通化）

### 1. 責務と概要

- **DL 状態遷移の条件付き原子的更新 & 失敗件数の実結果整合（P1）**: `DownloadDao.updateStatusIfCurrent`（SQLite `WHERE video_id = ? AND status = ?`）・`DownloadRepository.updateStatusIfCurrent` を新設し、`OfflineDownloadService.executeDownload` の `QUEUED → DOWNLOADING` と `OfflineDownloadQueueSync.markQueuedDownloadFailed` の `QUEUED → FAILED` を双方条件付き更新へ統一した。状態確認と更新の間に Service 側が `DOWNLOADING` へ進めた場合も上書きを許さず、`markQueuedDownloadFailed` の戻り値で実際に失敗へ遷移した項目だけを `confirmQueueSync` の `failedIds` へ集計する。
- **NG 件数・プレビュー生成の本番共通化（P2）**: `BackupImportConfirmation.kt` に `countValidNgEntries` と `buildBackupImportPreview` を共通抽出し、`BackupManager.previewImportBackup`・`applyPreparedPayload` と回帰テスト `BackupImportValidationTest` が同一ロジックを実行する構成にした。

### 2. 変更ファイル一覧

- [DownloadDao.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/DownloadDao.kt), [DownloadRepository.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/repository/DownloadRepository.kt), [DownloadRepositoryImpl.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/DownloadRepositoryImpl.kt), [OfflineDownloadService.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadService.kt), [OfflineDownloadQueueSync.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadQueueSync.kt), [OfflineDownloadManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadManager.kt)
- [BackupImportConfirmation.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupImportConfirmation.kt), [BackupManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupManager.kt)
- テスト: [DownloadEnqueueResultTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/DownloadEnqueueResultTest.kt), [OfflineDownloadRecoveryTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadRecoveryTest.kt), [DownloadDaoAndroidTest.kt](../app/src/androidTest/java/com/github/stm7128/hycohyco/data/local/db/DownloadDaoAndroidTest.kt), [BackupImportValidationTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/backup/BackupImportValidationTest.kt)

---

## Batch M66-6g: 境界条件是正（DL 予約一意識別子・NG 重複除去・テスト条件厳密化）

### 1. 責務と概要

- **古い同期タイムアウトによる再予約 DL の誤失敗防止（P2）**: `DownloadedVideoItem` と SQLite `downloaded_videos`（DB バージョン `7` へ移行）に `reservation_id` 列を追加し、`OfflineDownloadManager` で単体・一括予約ごとに一意な UUID `reservationId` を払い出すようにした。`DownloadDao.updateStatusIfCurrent` / `markQueuedDownloadFailed` / `OfflineDownloadService.executeDownload` / `confirmQueueSync` の各条件付き遷移に `expectedReservationId` を組み込み、削除後の再予約に対して旧同期処理が `FAILED` 上書き・誤集計を行わないようにした。
- **事前検証時の NG 重複除去（P2）**: `BackupImportValidation.sanitizeBackupPayload` で `ngUserIds` / `ngWords` / `ngRegexPatterns` の重複を事前排除し、プレビュー件数・確認ダイアログ表示・`DataStore` 保存内容・復元結果サマリーが完全一致するようにした。
- **回帰テスト条件の厳密化（P3）**: `DownloadEnqueueResultTest` で未登録 ID ではなく事前登録済み `FAILED` レコードに対して `QUEUED → DOWNLOADING` が拒否されることを検証するよう補正した。

### 2. 変更ファイル一覧

- [DownloadedVideoItem.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/model/DownloadedVideoItem.kt), [HycoDatabaseHelper.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabaseHelper.kt), [HycoDatabaseMigrations.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabaseMigrations.kt), [DownloadDao.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/DownloadDao.kt), [DownloadRepository.kt](../app/src/main/java/com/github/stm7128/hycohyco/domain/repository/DownloadRepository.kt), [DownloadRepositoryImpl.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/repository/DownloadRepositoryImpl.kt)
- [OfflineDownloadQueueSync.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadQueueSync.kt), [OfflineDownloadRecovery.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadRecovery.kt), [OfflineBatchEnqueueHelper.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineBatchEnqueueHelper.kt), [OfflineDownloadService.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadService.kt), [OfflineDownloadManager.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadManager.kt)
- [BackupImportValidation.kt](../app/src/main/java/com/github/stm7128/hycohyco/data/backup/BackupImportValidation.kt)
- テスト: [DownloadEnqueueResultTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/DownloadEnqueueResultTest.kt), [OfflineDownloadRecoveryTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadRecoveryTest.kt), [DownloadDaoAndroidTest.kt](../app/src/androidTest/java/com/github/stm7128/hycohyco/data/local/db/DownloadDaoAndroidTest.kt), [HycoDatabaseMigrationsAndroidTest.kt](../app/src/androidTest/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabaseMigrationsAndroidTest.kt), [BackupImportValidationTest.kt](../app/src/test/java/com/github/stm7128/hycohyco/data/backup/BackupImportValidationTest.kt)
