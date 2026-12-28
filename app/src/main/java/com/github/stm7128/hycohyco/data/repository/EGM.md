# repository

## Overview
`domain/repository` インターフェース群の具象実装、Watch v3 API 短時間キャッシュ、タグ編集キー自動リトライヘルパー、および Watch DTO から `VideoDetail` へのマッパーを提供するパッケージ。

## Interface
- `[AuthRepositoryImpl.kt:AuthRepositoryImpl]`: `AuthRepository` 実装。`userSession`, `importSessionCookie()`, `refreshProfile()`, `logout()` を提供し、`AccountSessionTracker` と連携してログイン／ログアウト境界の世代を進める。
- `[SessionCookieInput.kt:normalizeSessionCookie]`: 手動入力 `user_session` Cookie 文字列の制御文字・区切り・無効値検証・正規化純粋関数。
- `[AppUpdateRepositoryImpl.kt:AppUpdateRepositoryImpl]`, `[AppUpdateRepositoryImpl.kt:GitHubReleaseMapper]`: `AppUpdateRepository` 実装。`draft`/`prerelease` 除外、許可 GitHub Release URL 検証、`.apk` アセット解決、`AppReleaseInfo` / `AppReleasePage`（API 側の `hasNextPage` 保持）変換を行う。
- `[CloudLibraryRepositoryImpl.kt:CloudLibraryRepositoryImpl]`: `CloudLibraryRepository` 実装。あとで見る・マイリスト・シリーズ (`getVideoCollection`)・フォロー新着・投稿者情報/動画/ショート/シリーズ/フォロー関係・ユーザー検索・クラウド各種履歴 CRUD を提供する。
- `[CloudCollectionReader.kt:CloudCollectionReader]`: 入口別（`WatchLater`, `Mylist(OWNED/PUBLIC/UNKNOWN_OWNER)`, `Series`）の認証境界・経路固定（`UNKNOWN_OWNER` での初回 `404` かつ `[OwnedMylistListVerifier.kt:fetchOwnedMylistsVerified]` による所有一覧完全性検証・対象不在確定時のみ `v2` 切替）・所有公開フラグ補完を統括する。
- `[OwnedMylistListVerifier.kt:fetchOwnedMylistsVerified]`: 所有マイリスト一覧の全ページ完全性（総数既知・不変・不正 ID なし・重複なし・早期終了なし・終端件数一致）を検証し、429/401/5xx 等の失敗理由を呼び出し元へそのまま返す。
- `[CollectionPageLoader.kt:CollectionPageLoader]`: あとで見る・マイリスト・シリーズの直列ページング取得（1 ページ 100 件・安全上限 100 ページ・シリーズ一括→不足時ページ方式切替・`cloudItemId` 優先重複排除・異常停止）を提供する。
- `[DomandStreamSelection.kt:resolveDomandStreamPlan]`: Watch v3 DTO から Domand HLS 映像・音声トラックおよび固定画質／ABR 出力組を解決する純粋ヘルパー。
- `[SessionVerificationHelper.kt:resolveVerifiedSessionCookie]`: HTTP 送信直前に期待された `SessionRequestGuard` と現在セッション・世代の一致を検証し、不一致時は `SessionMismatchException` を送出する共通ヘルパー。
- `[DownloadRepositoryImpl.kt:DownloadRepositoryImpl]`, `[DownloadRepositoryImpl.kt:loadSanitizedLocalCommentsFile]`: `DownloadRepository` 実装。`getAllDownloads()`, `getDownload()`, `getDownloadFlow()`, `reserveDownload()`, `updateProgress()`, `updateProgressIfCurrent()`, `updateStatus()`, `updateStatusIfCurrent()`, `updateStatusIfLegacyEmptyReservation()`, `assignReservationIdIfEmpty()`, `markCompleted()`, `markCompletedIfCurrent()`, `deleteDownload()`, `deleteDownloadIfCurrent()`, `getTotalDownloadSizeBytes()`, `loadLocalComments()` を提供する。
- `[InteractionRepositoryImpl.kt:InteractionRepositoryImpl]`: `InteractionRepository` 実装。`likeVideo()`, `unlikeVideo()`, `followUser()`, `unfollowUser()`, `isUserFollowed()`, `postComment()`, `deleteComment()`, `postNicoru()`, `deleteNicoru()` を提供する。
- `[LibraryRepositoryImpl.kt:LibraryRepositoryImpl]`: `LibraryRepository` 実装。ローカル視聴履歴・ローカルプレイリスト・検索履歴の Flow 購読/更新、端末履歴削除に連動する視聴統計削除、および `notifyDataChanged()` を提供する。
- `[LibraryWatchHistoryDeleteOperations.kt:deleteWatchHistoriesWithStats]`, `[LibraryWatchHistoryDeleteOperations.kt:clearAllWatchHistoryWithStats]`: 端末履歴削除と統計削除を `PlaybackStatsRecorder` の保存・削除 Mutex 内で一体実行する内部ヘルパー。ロック取得後にも削除対象のアカウント ID とセッション世代を確認し、旧世代の要求では DB 更新・差分破棄・再計測・通知を行わない。
- `[LibraryLocalDataSource.kt:LibraryLocalDataSource]`: `LibraryRepositoryImpl` が利用するローカル SQLite データソース契約と実装。本番実装は履歴削除と統計削除を同一 SQLite トランザクションで実行する `deleteMergedWatchHistoriesAndStats` / `clearMergedWatchHistoryAndStats` を提供する。
- `[PlaybackStatsStoreImpl.kt:PlaybackStatsStoreImpl]`: `PlaybackStatsDao` / `PlaybackStatsVideoMetaDao` を `Dispatchers.IO` 上で `Mutex` 直列実行する `PlaybackStatsStore` 実装。差分加算・期間/時間帯集計・記録範囲・初回視聴日・動画メタ非破壊 upsert/取得・動画指定削除・全削除を提供する。
- `[PlaybackStatsRecorder.kt:PlaybackStatsRecorder]`: `PlaybackStatsTracker` のイベントを処理し、未保存差分の 30 秒定期保存と境界保存、`recordVideoMeta()` による非同期メタデータ保存、保存失敗時の復元、キャンセル再送出、統計削除との直列化を担う単一の記録担当。
- `[ThemeRepositoryImpl.kt:ThemeRepositoryImpl]`: `ThemeRepository` 実装。`themeSettings`・`themeSettingsStrict`・`homeTabLayout`・各設定更新・`completeFirstLaunch`・ホームタブ配置の `loadHomeTabLayout` / `saveHomeTabLayout` を `ThemePreferencesDataSource` へ委譲する。
- `[VideoRepositoryImpl.kt:VideoRepositoryImpl]` は `VideoRepository` の動画詳細・再生・検索・タグ編集・ストーリーボード取得等を実装し、タグ編集ではログイン情報を取得して `VideoTagMutationHelper` に委譲する。
- `[VideoStoryboardHelper.kt:fetchVideoStoryboardWithCache]`: 既存 `WatchDataCache` を再利用して `isStoryboardAvailable` を確認し、対応時のみ `NicoStoryboardApiClient` でストーリーボードを取得する。
- `[VideoDetailMapper.kt:VideoDetailMapper]`: `mapToVideoDetail(rootDto: WatchResponseRootDto): VideoDetail` を提供する（`data.genre` の `isNotSet`/`"none"` 正規化を含む）。
- `[VideoTagMutationHelper.kt:VideoTagMutationHelper]` は `mutateTag` で単発編集を行い、`executeBatch` で入力順に実行する。成功時の最新一覧とスキップ件数を途中通知し、最初の失敗でそれまでの確定結果を返す。
- `[WatchDataCache.kt:WatchDataCache]`: `getWatchData()`, `invalidate()` により Watch v3 API レスポンスを短時間キャッシュおよび重複リクエスト統合する。

## Invariants
- `[AuthRepositoryImpl.kt:importSessionCookie]`: Cookie 文字列から `user_session=` 前置詞と `;` 以降を除去し、空文字なら `IllegalArgumentException` を返却し、`NicoAuthApiClient.fetchMe()` による検証成功後にのみ永続化する。認証操作の世代番号（`authOperationEpoch`）と `stateMutex`・取消確認で、古いログイン／プロフィール更新が新しいセッションやログアウト状態を上書きしない。プロフィール更新では保存直前にロック内で利用者 ID と Cookie を再照合し、不一致なら更新を破棄する。保存／ログアウト成功時にロック内で `sessionTracker?.markExplicitSessionTransition()` を通知する。
- `[CloudLibraryRepositoryImpl.kt:withCookie]`, `[CloudCollectionReader.kt:verifySession]`, `[InteractionRepositoryImpl.kt:InteractionRepositoryImpl]`, `[VideoRepositoryImpl.kt:verifySessionCookie]`: `expectedSession: SessionRequestGuard?` 指定時は送信直前（キー取得と本体送信の間、一括タグ編集、およびコレクション各ページ送信前を含む）に `[SessionVerificationHelper.kt:resolveVerifiedSessionCookie]` で現在セッション一致を検証し、不一致なら HTTP 送信を行わず `SessionMismatchException` で中止する。認証必須操作は `formattedCookieHeader` が空の場合 `IllegalStateException` で失敗させ、`[InteractionRepositoryImpl.kt:isUserFollowed]` のみセッション一致下の未ログイン時に `Result.success(false)` を返す。
- `[InteractionRepositoryImpl.kt:postComment]`, `[InteractionRepositoryImpl.kt:deleteComment]`, `[InteractionRepositoryImpl.kt:postNicoru]`: 毎回対応するワンタイムキー（`getPostKey`, `getDeleteKey`, `getNicoruKey`）を取得してから本体 API を呼び出す。
- `[LibraryRepositoryImpl.kt:LibraryRepositoryImpl]`: 視聴履歴・プレイリスト・検索履歴の変更通知を `MutableSharedFlow<Unit>(replay = 1)`（初期値 `Unit`）で管理し、DB 操作は `Dispatchers.IO` で実行する。`recordSearch()` は空白文字列を無視する。端末履歴の単件・複数・全削除は既存の削除スコープ確認を維持したまま `PlaybackStatsRecorder` の統計削除を連動するが、`clearImportedWatchHistory()`（取り込み履歴のみ削除）・クラウド操作・同期・バックアップ復元では統計を変更しない。
- `[PlaybackStatsRecorder.kt:PlaybackStatsRecorder]`: イベント更新は短いロックで行い、保存・削除は同じ `Mutex` で順序付けて IO 上で実行する。保存は成功分のみ破棄し、失敗分を `restorePendingDeltas` で戻して次の保存機会に再試行、DB 書き込み中のキャンセルは書き込み完了後に再送出する。削除は履歴削除と統計削除を一体で行う DB コールバックの成功後にのみ対象（全削除は全件）の保留差分を破棄し、計測中の動画が対象なら削除時点から再計測させる。Mutex 待機キャンセルや DB 削除失敗時は保留差分と計測状態を変更しない。
- `[LibraryLocalDataSource.kt:HycoLibraryLocalDataSource]`: `deleteMergedWatchHistoriesAndStats` と `clearMergedWatchHistoryAndStats` は `HycoDatabaseHelper.writableDatabase.transaction` 内で履歴 DAO と `PlaybackStatsDao` を順に呼び、途中失敗時に両方をロールバックする。
- `[DownloadRepositoryImpl.kt:loadLocalComments]`: ローカル `comments.json` 復号時に全コメントへ `clearAccountOwnership()` を適用し、別アカウントへ切り替えても保存時の `isMyComment` / `nicoruId` が復活しないことを保証する。
- `[VideoDetailMapper.kt:mapToVideoDetail]`: `rootDto.data?.video == null` の場合は `formatWatchErrorMessage()` を用いて `IllegalStateException` をスローし、`defaultThreadId` は `isDefaultPostTarget` → `forkLabel == "main"` → `nvComment.params.targets` の順で解決する。
- `[VideoRepositoryImpl.kt:getStreamSession]`: 画質指定または固定画質設定時は選択ペア 1 組のみを `outputs` に要求し、`QualityPreference` が `AUTO` の場合は利用可能な映像×音声トラックの全直積ペアを要求して ABR を有効化する。
- `[VideoRepositoryImpl.kt:getVideoSummaries]`: スナップショット検索 API で欠落した最新動画 ID 群は `NicoVideoApiClient.fetchVideoEssential()` を並列実行して補完する。
- `[WatchDataCache.kt:getWatchData]`: `ttlMs`（既定 15,000ms）以内の同一 `(videoId, userSessionCookie)` はキャッシュを返し、進行中の同一キー通信は `inFlightMap` の `CompletableDeferred` で待機して二重通信を防ぐ。`data?.video != null` の結果のみキャッシュへ保存する。先発がキャンセルされた場合は共有枠を削除し、自身がアクティブな後発が取得をやり直す。
- タグ編集にはログインが必要。`KEY_EXPIRED` が発生した操作は Watch API から新しいキーを取得して 1 回再試行し、残りの操作にも新しいキーを使う。一括削除では最新一覧にあるロック中の対象をスキップする。更新リクエストを開始した場合は処理の終了・中断時に Watch キャッシュを無効化する。

## Side Effects
- `[AuthRepositoryImpl.kt:logout]`: `authOperationEpoch` を進めて進行中の保存・更新を無効化した上で、`stateMutex` 配下で `AuthPreferencesDataSource.clearSession()` と `sessionTracker?.markExplicitSessionTransition()` を実行し、`clearWebLoginCookies()`（直列キュー経由の `CookieManager.removeAllCookies` / `flush()`）を呼び出す。
- `[DownloadRepositoryImpl.kt:DownloadRepositoryImpl]`, `[LibraryRepositoryImpl.kt:LibraryRepositoryImpl]`: SQLite（`DownloadDao` / `HycoDatabaseHelper`）の読み書き、変更通知シグナル発火、およびローカル `comments.json` ファイルの読み込みを行う。`LibraryRepositoryImpl` の端末履歴削除は `PlaybackStatsRecorder` 経由で `playback_stats_daily` も削除する。
- `[PlaybackStatsStoreImpl.kt:PlaybackStatsStoreImpl]`, `[PlaybackStatsRecorder.kt:PlaybackStatsRecorder]`: `playback_stats_daily` への差分加算・削除を IO 上で行う。`PlaybackStatsRecorder` は再生中のみアプリ寿命スコープで定期保存コルーチンを動かし、一時停止・セッション終了・クローズ・解放時に停止、再生再開時に重複なく再起動する。
- `[CloudLibraryRepositoryImpl.kt:CloudLibraryRepositoryImpl]`, `[InteractionRepositoryImpl.kt:InteractionRepositoryImpl]`, `[VideoRepositoryImpl.kt:VideoRepositoryImpl]`: ニコニコ外部 API へ HTTP リクエストを送信し、いいね・コメント・ニコる・フォロー・タグ・あとで見る・マイリスト・視聴履歴の状態を変更する。
- `[WatchDataCache.kt:WatchDataCache]`: `stateMutex` 配下でインメモリキャッシュフィールドと `inFlightMap` を更新・破棄する。

## Verification
- Run: `./gradlew :app:assembleDebug`
- `PlaybackStatsRecorderTest` で保存失敗後の再試行・キャンセル再送出・保存中の削除直列化・保存失敗後の削除で保留差分が復活しないこと・削除 DB 失敗時の保留維持・Mutex 待機キャンセルを、`LibraryRepositoryStatsDeletionTest` で履歴削除失敗・Mutex 待機キャンセル・保存待ち中のアカウント切替／同一 ID 再ログインによる削除拒否・履歴 0 件の正常削除を確認する。
