# domain.repository

## Overview
Repository 契約を定義し、ドメイン層と画面から、データ層の Ktor、SQLite、DataStore、ファイル保存の実装を分離する。

## Interface
- `[AuthRepository.kt:AuthRepository]` - Observes `userSession` `Flow` and provides `importSessionCookie`, `refreshProfile`, and `logout`.
- `[AppUpdateRepository.kt:AppUpdateRepository]` - GitHub Releases から最新の安定版リリース情報 (`AppReleaseInfo`)、直近一覧、およびページング一覧 (`AppReleasePage`) を取得する契約。
- `[CloudLibraryRepository.kt:CloudLibraryRepository]` - コレクション統合取得 (`getVideoCollection(target, sortOrder, expectedSession)`：あとで見る・マイリスト・シリーズ)・所有マイリスト一覧/作成/更新/削除・フォロー新着・投稿者動画/ショート (`getOwnerVideos` / `getOwnerShorts`: `VideoSortOrder` 型指定 → `UserVideoPage`)・プロフィール・シリーズ・公開マイリスト・フォロー/フォロワー・ユーザー検索・クラウド各種履歴の契約。
- `[DownloadRepository.kt:DownloadRepository]` - Observes and updates offline download records (`getAllDownloads`, `getDownload`, `getDownloadFlow`, `reserveDownload`, `updateProgress`, `updateProgressIfCurrent`, `updateStatus`, `updateStatusIfCurrent`, `assignReservationIdIfEmpty`, `markCompleted`, `markCompletedIfCurrent`, `deleteDownload`, `deleteDownloadIfCurrent`, `getTotalDownloadSizeBytes`, `loadLocalComments`).
- `[InteractionRepository.kt:InteractionRepository]` - Contract for video likes (`likeVideo`, `unlikeVideo`), user follow (`followUser`, `unfollowUser`, `isUserFollowed`), comments (`postComment`, `deleteComment`), and nicoru (`postNicoru`, `deleteNicoru`).
- `[LibraryRepository.kt:LibraryRepository]` - Contract for local watch history, local playlists and playlist items, search history/pinned tags, and `notifyDataChanged`.
- `[PlaybackStatsStore.kt:PlaybackStatsStore]` - 端末ローカル `(watch_date, watch_hour)` × 動画 ID の視聴時間・再生回数差分加算、期間別合計・時間帯別集計・記録日付範囲・初回視聴日取得、動画メタデータ非破壊 upsert/取得、指定動画/全削除の保存契約（既定実装で既存呼び出し互換）。
- `[ThemeRepository.kt:ThemeRepository]`, `[ThemeRepository.kt:HomeTabLayoutConflictException]` - Observes `themeSettings` `Flow`（フォールバック付き）、失敗を伝播する専用 `themeSettingsStrict` / `homeTabLayout` `Flow` を提供し、テーマ・ダーク・ダイナミックカラー・AMOLED・ブラー・単一トランザクションの `completeFirstLaunch(themeMode)`・既定ホームタブ、および競合検出付き `loadHomeTabLayout` / `saveHomeTabLayout` を扱う。
- `[VideoRepository.kt:VideoRepository]` - Contract for `getVideoDetail`, `getStreamSession`, `getVideoComments`, `searchVideos`, `getGenreRanking`, `getRecommendVideos`, `getVideoSummaries`, `getRecommendedShorts`, `getShortsPlaylist`, `searchShorts`, `addVideoTag`, `deleteVideoTag`, `enrichTagsWithNicodic`, `getHomeRecommendFeed`, `getContentTreeRelatives`, and `getContentTreePage`.
- `[VideoRepository.kt:VideoRepository.setVideoTagLock]` は投稿者向けのロック状態変更、`[VideoRepository.kt:VideoRepository.executeVideoTagOperations]` は進捗通知付きの順次編集を提供する。

## Invariants
- `[VideoRepository.kt:VideoRepository.getVideoComments]` & `[DownloadRepository.kt:DownloadRepository.loadLocalComments]`: Returned `CommentItem` lists are documented as sorted in ascending `vposMs` order.
- タグ編集にはログインと編集権限が必要で、ロック状態の変更は投稿者本人のみ実行できる。一括編集では各操作の確定結果を `onProgress` で通知し、途中失敗時は確定済みのタグ一覧を `TagBatchMutationResult` に保持する。`enrichTagsWithNicodic` の既定実装は渡されたタグをそのまま返す。
- `[DownloadRepository.kt:DownloadRepository.deleteDownload]`: Removes only repository record state; physical file deletion is the caller/manager's responsibility.
- `[CloudLibraryRepository.kt:CloudLibraryRepository.deleteCloudWatchHistory]`: Passing `videoId = null` deletes all cloud watch history entries.

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug`
