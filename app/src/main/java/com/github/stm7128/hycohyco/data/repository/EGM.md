# repository

## Overview
`domain/repository` インターフェース群の具象実装、Watch v3 API 短時間キャッシュ、タグ編集キー自動リトライヘルパー、および Watch DTO から `VideoDetail` へのマッパーを提供するパッケージ。

## Interface
- `[AuthRepositoryImpl.kt:AuthRepositoryImpl]`: `AuthRepository` 実装。`userSession`, `importSessionCookie()`, `refreshProfile()`, `logout()` を提供する。
- `[AppUpdateRepositoryImpl.kt:AppUpdateRepositoryImpl]`, `[AppUpdateRepositoryImpl.kt:GitHubReleaseMapper]`: `AppUpdateRepository` 実装。`draft`/`prerelease` 除外、許可 GitHub Release URL 検証、`.apk` アセット解決、`AppReleaseInfo` 変換を行う。
- `[CloudLibraryRepositoryImpl.kt:CloudLibraryRepositoryImpl]`: `CloudLibraryRepository` 実装。あとで見る・マイリスト・フォロー新着・投稿者情報/動画/ショート/シリーズ/フォロー関係・ユーザー検索・クラウド視聴/いいね/ニコる履歴 CRUD を提供する。
- `[DownloadRepositoryImpl.kt:DownloadRepositoryImpl]`: `DownloadRepository` 実装。`getAllDownloads()`, `getDownload()`, `getDownloadFlow()`, `insertOrUpdate()`, `updateProgress()`, `updateStatus()`, `markCompleted()`, `deleteDownload()`, `getTotalDownloadSizeBytes()`, `loadLocalComments()` を提供する。
- `[InteractionRepositoryImpl.kt:InteractionRepositoryImpl]`: `InteractionRepository` 実装。`likeVideo()`, `unlikeVideo()`, `followUser()`, `unfollowUser()`, `isUserFollowed()`, `postComment()`, `deleteComment()`, `postNicoru()`, `deleteNicoru()` を提供する。
- `[LibraryRepositoryImpl.kt:LibraryRepositoryImpl]`: `LibraryRepository` 実装。ローカル視聴履歴・ローカルプレイリスト・検索履歴の Flow 購読/更新および `notifyDataChanged()` を提供する。
- `[ThemeRepositoryImpl.kt:ThemeRepositoryImpl]`: `ThemeRepository` 実装。`themeSettings` および各設定更新メソッドを `ThemePreferencesDataSource` へ委譲する。
- `[VideoRepositoryImpl.kt:VideoRepositoryImpl]`: `VideoRepository` 実装。`getVideoDetail()`, `getStreamSession()`, `getVideoComments()`, `searchVideos()`, `getGenreRanking()`, `getRecommendVideos()`, `getVideoSummaries()`, `getRecommendedShorts()`, `getShortsPlaylist()`, `searchShorts()`, `addVideoTag()`, `deleteVideoTag()`, `enrichTagsWithNicodic()`, `getHomeRecommendFeed()` を提供する。
- `[VideoDetailMapper.kt:VideoDetailMapper]`: `mapToVideoDetail(rootDto: WatchResponseRootDto): VideoDetail` を提供する。
- `[VideoTagMutationHelper.kt:VideoTagMutationHelper]`: internal ヘルパー。`mutateTag()` でタグ追加/削除と編集キー再取得リトライを行う。
- `[WatchDataCache.kt:WatchDataCache]`: `getWatchData()`, `invalidate()` により Watch v3 API レスポンスを短時間キャッシュおよび重複リクエスト統合する。

## Invariants
- `[AuthRepositoryImpl.kt:importSessionCookie]`: Cookie 文字列から `user_session=` 前置詞と `;` 以降を除去し、空文字なら `IllegalArgumentException` を返却し、`NicoAuthApiClient.fetchMe()` による検証成功後にのみ永続化する。
- `[CloudLibraryRepositoryImpl.kt:withCookie]`, `[InteractionRepositoryImpl.kt:InteractionRepositoryImpl]`: 認証必須操作は `formattedCookieHeader` が空の場合 `IllegalStateException` で失敗させる。例外として `[InteractionRepositoryImpl.kt:isUserFollowed]` は未ログイン時に `Result.success(false)` を返す。
- `[InteractionRepositoryImpl.kt:postComment]`, `[InteractionRepositoryImpl.kt:deleteComment]`, `[InteractionRepositoryImpl.kt:postNicoru]`: 毎回対応するワンタイムキー（`getPostKey`, `getDeleteKey`, `getNicoruKey`）を取得してから本体 API を呼び出す。
- `[LibraryRepositoryImpl.kt:LibraryRepositoryImpl]`: 視聴履歴・プレイリスト・検索履歴の変更通知を `MutableSharedFlow<Unit>(replay = 1)`（初期値 `Unit`）で管理し、DB 操作は `Dispatchers.IO` で実行する。`recordSearch()` は空白文字列を無視する。
- `[VideoDetailMapper.kt:mapToVideoDetail]`: `rootDto.data?.video == null` の場合は `formatWatchErrorMessage()` を用いて `IllegalStateException` をスローし、`defaultThreadId` は `isDefaultPostTarget` → `forkLabel == "main"` → `nvComment.params.targets` の順で解決する。
- `[VideoRepositoryImpl.kt:getStreamSession]`: 画質指定または固定画質設定時は選択ペア 1 組のみを `outputs` に要求し、`QualityPreference` が `AUTO` の場合は利用可能な映像×音声トラックの全直積ペアを要求して ABR を有効化する。
- `[VideoRepositoryImpl.kt:getVideoSummaries]`: スナップショット検索 API で欠落した最新動画 ID 群は `NicoVideoApiClient.fetchVideoEssential()` を並列実行して補完する。
- `[WatchDataCache.kt:getWatchData]`: `ttlMs`（既定 15,000ms）以内の同一 `(videoId, userSessionCookie)` はキャッシュを返し、進行中の同一キー通信は `inFlightMap` の `CompletableDeferred` で待機して二重通信を防ぐ。`data?.video != null` の結果のみキャッシュへ保存する。
- `[VideoTagMutationHelper.kt:mutateTag]`: `require(userSessionCookie.isNotBlank())` により未ログイン時のタグ編集を `IllegalArgumentException` で失敗させ、`TagKeyExpiredException` 発生時は `watchDataCache.getWatchData(..., forceRefresh = true)` で最新キーを再取得して 1 回リトライし、成功後は `watchDataCache.invalidate()` を呼ぶ。

## Side Effects
- `[AuthRepositoryImpl.kt:logout]`: `AuthPreferencesDataSource.clearSession()` に加え、Android `CookieManager.getInstance().removeAllCookies(null)` および `flush()` を実行する。
- `[DownloadRepositoryImpl.kt:DownloadRepositoryImpl]`, `[LibraryRepositoryImpl.kt:LibraryRepositoryImpl]`: SQLite（`DownloadDao` / `HycoDatabaseHelper`）の読み書き、変更通知シグナル発火、およびローカル `comments.json` ファイルの読み込みを行う。
- `[CloudLibraryRepositoryImpl.kt:CloudLibraryRepositoryImpl]`, `[InteractionRepositoryImpl.kt:InteractionRepositoryImpl]`, `[VideoRepositoryImpl.kt:VideoRepositoryImpl]`: ニコニコ外部 API へ HTTP リクエストを送信し、いいね・コメント・ニコる・フォロー・タグ・あとで見る・マイリスト・視聴履歴の状態を変更する。
- `[WatchDataCache.kt:WatchDataCache]`: `stateMutex` 配下でインメモリキャッシュフィールドと `inFlightMap` を更新・破棄する。
- `[VideoDetailMapper.kt:mapToVideoDetail]`: `android.util.Log.d` へデバッグログを出力する。

## Verification
- Run: `./gradlew :app:assembleDebug`
