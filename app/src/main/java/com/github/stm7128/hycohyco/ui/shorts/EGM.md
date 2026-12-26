# ui/shorts

## Overview
HycoHyco 向けの全画面縦スワイプニコニコショート視聴プレイヤー（`VerticalPager`）。確定ページ単位の ExoPlayer セッション分離、縦型弾幕描画、2 ページ先読み、キュー延長、いいね／フォロー／コメント／ニコる／タグ編集、プレイリスト保存、オフライン保存を提供する。

## Interface
- `[ShortsUiState.kt:ShortPageCache]` - `VideoDetail`, `VideoStreamSession`, 生コメント, `DanmakuRenderItem` 一覧, および 300,000 ms TTL（`isExpired`）を保持する先読みキャッシュモデル。
- `[ShortsUiState.kt:ShortsUiState]` - オーバーレイ状態・ショートキュー・現在動画詳細/コメント/弾幕・操作中フラグ・DL 状態マップ・シート表示状態を保持する不変 UI 状態。
- `[ShortsViewModel.kt:ShortsViewModel]` - `PlaybackEngine`・`pageCache`・`openShortById`・`ensureTabFeedLoaded`・`onPageSettled`・`togglePlayPause`・`seekTo`・`toggleDanmaku`・`stopShortsPlayback`・`closeOverlay` を統括する ViewModel。
- `[ShortsSessionOperations.kt]` - `AccountSessionTracker` によるセッション切替監視・全進行中 Job／先読み Job キャンセル・`pageCache`／`userMylists`／リアクション／`sessionGeneration` 初期化・設定/ライブラリ監視拡張。
- `[ShortsQueueOperations.kt]` - `internal` `ShortsViewModel` 拡張群（`openShortByIdInternal`, `ensureTabFeedLoadedInternal`, `fetchShortPageData`, `prefetchNextShort`, `extendQueueFromSeed`, `saveHistoryIfNeeded`, `refreshOwnerFollowState`, `recomputeActiveDanmakuLayout`, `createPlaceholderSummary`）。
- `[ShortsPageLoadOperations.kt]` - 確定ページ読込・再生開始拡張（`loadPageInternal` — ページ切替時の `activeShortGeneration` 更新とリアクションジョブ／送信中フラグ初期化・最新 `scale`/`speedScale` での弾幕再構築・`VideoDetail` 確定時の `PlaybackStatsRecorder.recordVideoMeta` 非同期保存を含む）。
- `[ShortsInteractionOperations.kt]` - リアクション／シート／保存操作拡張（`toggleLike`, `dismissLikeThanks`, `toggleFollowOwner`, `updateCommentDraft`, `submitComment`, `toggleNicoru`, `toggleCommentSheet`, `toggleCommentInput`, `toggleShareSheet`, `toggleDetailSheet`, `clearFeedbackMessage`, `downloadActiveShort` — `activeShortGeneration` ＋動画 ID＋セッション一致ガード、および `(accountKey, videoId)` 単位の成功時消去／失敗時保持のコメント下書き付き）。
- `[ShortsPlaylistOperations.kt]` - プレイリスト／マイリスト／あとで見る保存拡張（`togglePlaylistSheet`, `addToWatchLater`, `addToMylist`, `addToLocalPlaylist`, `createPlaylistAndAdd`）。
- `[ShortsTagOperations.kt]` はタグの単発追加・削除・ロック切替、一括編集、大百科の非同期補完を行う。`[ShortsDialogsAndSheets.kt]` が `VideoTagActions` と `tagEditState` を `[ShortsDetailSheet.kt]` へ渡す。
- `[ShortsPagerScreen.kt:ShortsPagerScreen]` - 全画面 `VerticalPager` 視聴画面。フレーム補間再生位置（`animPositionMs`）、確定ページへの再試行接続、`!hasActiveOverlay` ガード付き `BackHandler` を統括。
- `[ShortPageContent.kt:ShortPageContent]` - `internal` ページ単位コンポーザブル。分離された `TextureView` ベース `PlayerView` と `DanmakuCanvas` を接続する。確定ページで再生準備中・失敗時の再試行・一時停止中の再生ボタンを表示する。
- `[ShortsOverlayControls.kt:ShortsOverlayControls]` - 上部バー・右側アクション列・左下メタデータ／本編誘導カード・シークバーを表示するオーバーレイ HUD。投稿者プロフィールとフォローは個別の 48 dp 操作枠を使う。
- `[ShortsControlComponents.kt]` - `internal` `ShortsTopBar`、`ShortActionButton`、カスタム `Canvas`+`pointerInput`+`hycoSeekBarSemantics` 実装の極細シークバー `ShortsBottomSeekBar`、および `Locale.ROOT` 対応済み `formatCompactNumber`。
- `[ShortsDialogsAndSheets.kt:ShortsDialogsAndSheets]` - 詳細・コメント・コメント投稿・プレイリスト（`isLoggedIn` 連携込み）・共有・お礼・ユーザープロフィール全 7 シート／ダイアログを `HycoAnimatedOverlaySlot`／常駐 `visible` でホスト。
- `[ShortsDetailSheet.kt:ShortsDetailSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）で全文タイトル・統計・投稿者・保存カード（`contentPadding = PaddingValues(12.dp)`）・ピン留め本編動画・編集可能タグ・`DescriptionLinkParser(..., linkColor = HycoTheme.colors.primary)` を表示。
- `[ShortsCommentSheet.kt:ShortsCommentSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）でコメント一覧・タップシーク・ニコる・投稿導線を表示。
- `[ShortDetailDownloadCard.kt:ShortDetailDownloadCard]` - `internal` 保存状態表示および保存予約カード（`VIDEO_AND_DANMAKU` / `AUDIO_ONLY_AND_DANMAKU`）。
- サブディレクトリ: なし。

## Invariants
- `[ShortPageContent.kt:ShortPageContent]` - `isCurrentSettled && uiState.errorMessage == null` 時のみ `AndroidView`（`PlayerView`）と `DanmakuCanvas` を接続し、`onRelease` で `pv.keepScreenOn = false; pv.player = null` を設定して隣接ページ間の `TextureView` 暗転・競合を防ぐ。
- `[ShortsViewModel.kt:ShortsViewModel.onPageSettled]` / `[ShortsViewModel.kt:ShortsViewModel.stopShortsPlayback]` - アクティブな `(index, contentId)` の重複確定を無視し、セッション開始時に `prevRepeatOne` / `prevSpeed` を退避して単曲リピート（`setRepeatOne(true)`）と再生速度リセット（`setPlaybackSpeed(1.0f)`）を有効化し、停止時に元へ戻す。離脱時は再生開始前でもフィード取得を取り消し、再入までページ通知を拒否する。`ShortsPageLoadOperations.kt` の `loadPageInternal` は範囲と重複を検査した後で通常キュー操作を無効化する。
- `[ShortsViewModel.kt:ShortsViewModel.retryPage]` は読込または再生に失敗した確定ページだけを受け付け、その動画の先読みキャッシュを外して `stopPreservingPlaybackStatsSession()` で視聴統計セッションを維持したまま再生セッションを取得し直す。通常のページ移動・停止・明示的な開き直しでは従来どおり `stop()` で区切る。
- `[ShortsViewModel.kt:ShortsViewModel.getPageCache]` / `putPageCache` - 300,000 ms TTL 失効と最大 20 件上限（最古 `cachedAt` 削除）を強制し、`[ShortsQueueOperations.kt:prefetchNextShort]` は `prefetchingIds` で同時先読みを重複抑止する。
- `[ShortsQueueOperations.kt:extendQueueFromSeed]` - `extendJob?.isActive == true` で延長処理を直列化し、`contentId` で重複排除する。
- インタラクションとタグ編集は各送信中フラグで連打を抑止し、ページ切替 (`loadPage`)・再生停止 (`stopShortsPlayback`)・アカウント交代時には `activeShortGeneration` を進めて進行中 Job のキャンセルと送信中フラグのリセットを同期的に行う。すべてのリアクション応答（いいね・フォロー・フォロー状態同期・コメント投稿・ニコる）は `SessionRequestGuard`・`activeShortGeneration`・`activeDetail?.id` の 3 点一致時のみ反映する。`toggleNicoru` は `"temp_"` 仮 ID を無視し、失敗時に楽観 UI をロールバックする。アカウント交代時は `[ShortsSessionOperations.kt]` と `SessionRequestGuard` により `pageCache`・先読み Job・`userMylistsSessionGeneration`・リアクション・既存コメントの `isMyComment`／`nicoruId`・`danmakuItems`・`CommentInputSheet(sessionKey)` 状態を即座にリセットし、旧アカウントの一覧再利用・自分表示残留・遅延応答混入を防ぐ。
- タグ編集の確定結果は表示中の詳細とページキャッシュへ反映する。ページ切り替え・再生停止時は送信を中断して編集状態を初期化し、送信中だった動画の詳細キャッシュも破棄する。
- `[ShortsPagerScreen.kt:ShortsPagerScreen]` - プログラム的なページ移動を `uiState.scrollRequestToken` に限定し、スワイプ操作との競合を防ぐ。
- `[ShortsPagerScreen.kt:ShortsPagerScreen]` の位置取得ラムダは再生中のフレーム補間と一時停止中の実位置を切り替える。確定ページの弾幕とシークバーが描画時に位置を読み、共有シートはプレイヤーが通知する実位置を使う。

## Side Effects
- `[ShortsViewModel.kt:ShortsViewModel]` - `playerPreferencesDataSource`・`ngPreferencesDataSource.ngConfig`・`libraryRepository.getPlaylists()`・`offlineDownloadManager?.allDownloads` を監視し、`scale`/`speedScale`/`ngConfig` 変更時は `[ShortsQueueOperations.kt:recomputeActiveDanmakuLayout]` を世代・動画 ID・設定一致検証付きで起動する。
- `[ShortsQueueOperations.kt]` / `[ShortsInteractionOperations.kt]` / `[ShortsPlaylistOperations.kt]` / `[ShortsTagOperations.kt]` - リポジトリ経由の API 通信・履歴/プレイリスト永続化・`offlineDownloadManager.enqueueDownload(..., allowShort = true)` による保存予約を行う（失敗時は `feedbackMessage` を通知）。
- `[ShortsPagerScreen.kt:ShortsPagerScreen]` - `uiState.feedbackMessage` を Android `Toast` で表示し `clearFeedbackMessage()` で消去する。
- `[ShortsDetailSheet.kt:ShortsDetailSheet]` - 外部リンクを共通の `[ExternalWebLink.kt:openExternalWebLink]` 経由で開く。

## Verification
- Run: `./gradlew :app:assembleDebug`

- ショート履歴保存失敗は動画ID・例外詳細を含めず `safeLogW` で記録し、キャンセルは再送出する。
