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
