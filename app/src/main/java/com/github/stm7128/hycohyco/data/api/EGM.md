# api

## Overview
ニコニコ動画の各種外部 Web API（Watch v3 / Domand HLS、nvcomment、スナップショット検索 v2、レコメンド、ショート、アカウント、クラウドライブラリ・履歴、ユーザー、タグ編集、ニコニコ大百科、インタラクション）と通信する Ktor / OkHttp クライアント群および共通 HTTP ヘッダ・例外・コメント変換ユーティリティを提供するパッケージ。

## Interface
- `[HycoHttpClientProvider.kt:HycoHttpClientProvider]`: アプリ共通シングルトン `sharedOkHttpClient` と `sharedKtorClient` を提供する。
- `[ApiResponseSizeLimit.kt:ApiResponseSizeLimit]`: Ktor 専用 OkHttp クライアントの API 応答読み込みを展開後 32 MiB で制限する。
- `[NicoApiCommon.kt:NicoApiConstants]`, `[NicoApiCommon.kt:applyNicoHeaders]`, `[NicoApiCommon.kt:NicoApiException]`, `[NicoApiCommon.kt:ensureSuccess]`, `[NicoApiCommon.kt:toDomainComments]`: 共通定数、認証/フロントエンドヘッダ付与、HTTP ステータス検証、`NvCommentResponseRootDto` から `List<CommentItem>` への変換を提供する。
- `[NicoAuthApiClient.kt:NicoAuthApiClient]`: `fetchMe()` でログイン中ユーザープロフィールを取得する。
- `[NicoWatchApiClient.kt:NicoWatchApiClient]`: `fetchWatchData()`（Watch v3 / v3_guest と `nicosid` 取得）および `fetchDomandHlsAccessRight()`（HLS マスターURL と `domand_bid` Cookie 取得）を提供する。
- `[NicoStoryboardApiClient.kt:NicoStoryboardApiClient]`: `fetchDomandStoryboardAccessRight()`, `fetchStoryboardManifest()`（1 MB 上限）, `fetchStoryboardSheetBytes()`（4 MB 上限）を提供し、`parseNicoServiceUrl` と `domandBidCookieForHost` で接続先と Cookie 送信先を制限する。
- `[NicoCommentApiClient.kt:NicoCommentApiClient]`: `fetchThreads()` で nvcomment `/v1/threads` からコメントスレッドを取得する。
- `[NicoTrustedUrls.kt:parseNicoServiceUrl]`, `[NicoTrustedUrls.kt:nicoCommentEndpointUrl]` と `[BoundedResponseBody.kt:readBoundedResponse]`: 公式 HTTPS URL の確認・コメント系エンドポイント URL 組み立て・応答のバイト数制限を提供する。
- `[NicoSearchApiClient.kt:NicoSearchApiClient]`: `searchVideos()` および `fetchVideoSummariesByContentIds()` でスナップショット検索 API v2 を呼び出す（`SEARCH_FIELDS` に `genre,tags` を含め、視聴統計メタ補完にも対応）。
- `[NicoVideoApiClient.kt:NicoVideoApiClient]`: `fetchVideoEssential()` で `nvapi.nicovideo.jp/v1/videos` から最新動画の指標を補完取得する。
- `[NicoRecommendApiClient.kt:NicoRecommendApiClient]`: `fetchRecommendVideos(videoId, userSessionCookie)` および `fetchHomeRecommendFeed()` を提供する。
- `[NicoShortsApiClient.kt:NicoShortsApiClient]`: `fetchRecommendedShorts()`, `fetchShortsPlaylist()`, `searchShorts()` を提供する。
- `[NicoCloudApiClient.kt:NicoCloudApiClient]`: マイリスト一覧取得およびあとで見る/マイリストアイテム追加・削除（`fetchMylists`, `addMylistItem`, `deleteWatchLater`, `deleteMylistItem`）・フォロー新着フィード (`fetchFollowFeed`) を提供する。`deleteWatchLater` と `deleteMylistItem` は正の数値 `itemId`（`Long > 0L`）のみを受理し、非数値・0 以下は曖昧な一覧再検索を行わず `IllegalArgumentException` を返す。
- `[CloudRateLimitTracker.kt:CloudRateLimitTracker]`: セッション世代と API 系統（`CloudRateLimitGroup`）ごとに 429 待機期限を保持・判定し、画面再生成や別入口を跨いでも期限短縮せず送信前ブロックする。
- `[NicoMylistMutationApiClient.kt:NicoMylistMutationApiClient]`: 公式マイリストの作成・更新・削除（既定順引き継ぎ・フォーム送信フォールバック対応）を提供する。
- `[NicoCloudHistoryApiClient.kt:NicoCloudHistoryApiClient]`: クラウド視聴履歴・いいね履歴・ニコる送受信履歴の取得および削除を提供する。
- `[NicoUserApiClient.kt:NicoUserApiClient]`: 投稿者動画 (`fetchUserVideos`, `UserVideoPage` 返却, `VideoSortOrder` 型指定, `selectContentType` 任意指定)・投稿者ショート (`fetchUserShorts`, `selectContentType="short"`, `UserVideoPage` 返却)・プロフィール (`followeeCount`/`followerCount` 取得)・シリーズ・公開マイリスト・フォロー/フォロワー一覧・ユーザー検索 (`searchUsers(keyword, offset, limit)` は `UserSearchPage` を返す) を提供する。
- `[NicoVideoSortMapping.kt:toUserVideoApiSortOrNull]`, `[NicoVideoSortMapping.kt:toMylistApiSort]`, `[NicoVideoSortMapping.kt:toWatchLaterApiSort]`, `[NicoVideoSortMapping.kt:parseMylistDefaultSortOrder]`: `VideoSortOrder` から投稿動画・マイリスト（`mylistComment`）・あとで見る（`memo`）API クエリ組への変換およびマイリスト既定順の逆変換を提供する。
- `[NicoCollectionPageApi.kt:NicoCollectionPageApi]`: あとで見る（`fetchWatchLaterPage`）・自分用マイリスト（`fetchOwnedMylistPage`）・公開マイリスト（`fetchPublicMylistPage`）・所有マイリスト一覧（`fetchOwnedMylistsPage`）・シリーズ（`fetchSeriesPage`）の単発 GET と欠損値を保持した DTO 検証を提供する。
- `[NicoInteractionApiClient.kt:NicoInteractionApiClient]`: いいね送信/解除、ユーザーフォロー/解除/判定、コメント投稿/削除キー取得と実行、ニコるキー取得と実行/解除を提供する。
- `[NicoTagApiClient.kt:NicoTagApiClient]` はタグの追加（`addTag`）、削除（`deleteTag`）、ロック・解除（`setTagLock`）を提供する。ロックはクエリに `tag` と `isLocked` を載せ、ボディを付けずに `PUT .../tags/lock` を送信する。
- `[NicoCommonsApiClient.kt:NicoCommonsApiClient]`: `fetchRelatives()` / `fetchRelativesPage()` でコンテンツツリー（親作品・子作品）を取得する。
- `[NicoDicApiClient.kt:NicoDicApiClient]`: `resolveTags()` でニコニコ大百科記事の有無・URL・要約を並列かつキャッシュ付きで補完する。
- `[GitHubReleaseApiClient.kt:GitHubReleaseApiClient]`, `[GitHubReleaseApiClient.kt:GitHubRateLimitException]`: 共通 `HttpClient` を用いて GitHub Releases API (`releases/latest`・`releases?per_page=N&page=P`・互換 `releases?per_page=limit`、応答上限 2 MiB) を取得し、`rawCount <= 0` 終了および `Link` ヘッダ `rel="next"`（トークン境界・公式エンドポイント・`page > currentPage` 検証、欠落時は件数フォールバック）による次ページ判定と HTTP 403/429 レート制限例外変換を提供する。

## Invariants
- `[HycoHttpClientProvider.kt:HycoHttpClientProvider]`: 単一の `OkHttpClient`（`ConnectionPool(8, 5, MINUTES)`, connect 10s / read 15s / write 15s）と `[NicoApiCommon.kt:NicoApiConstants.sharedJsonParser]` を共有する Ktor `HttpClient`（`requestTimeoutMillis = 15_000L`）をアプリ全体で共有する。
- `[HycoHttpClientProvider.kt:HycoHttpClientProvider]`: OkHttp と Ktor の自動リダイレクトを無効化し、Cookie・認可ヘッダーを予期しない転送先へ引き継がない。API がリダイレクトを返した場合はその応答を失敗として扱う。
- `[NicoApiCommon.kt:applyNicoHeaders]`: `X-Frontend-Id = "6"`, `X-Frontend-Version = "0"` を付与し、`userSessionCookie` が非空なら `user_session=` 形式へ正規化して `Cookie` ヘッダに設定する。
- `[NicoApiCommon.kt:ensureSuccess]`: HTTP 2xx 以外では `[NicoApiCommon.kt:NicoApiException]` をスローする。
- `[NicoApiCommon.kt:toDomainComments]`: 変換後の `CommentItem` リストは `vposMs` 昇順でソートされる。
- `[NicoWatchApiClient.kt:fetchWatchData]`: `userSessionCookie` の有無で `v3` と `v3_guest` を切り替え、`Accept: */*` を指定して 406 応答を回避する。
- `[NicoTrustedUrls.kt:requireNicoVideoId]`, `[NicoTrustedUrls.kt:requireSafePathSegment]`: 動画 ID（`domain/util/NicoVideoId.kt` の `nicoVideoIdPattern` を共有）と不透明 ID を URL パスへ埋め込む前に形式検証し、パス区切り・クエリ注入を拒否する。Watch / Domand およびニコる解除で使用する。
- `[BoundedResponseBody.kt:bodyAsBoundedText]`: Ktor 応答本文をストリームから読み、申告長と展開後の実読み取り量を上限内に制限して UTF-8 テキスト化する。Watch v3 は 8 MiB を上限とする。
- `[ApiResponseSizeLimit.kt:ApiResponseSizeLimit]`: Ktor 共通 API クライアント専用の OkHttp 派生クライアントで、HTTP 応答の申告長と展開後のストリーム読み取り量を 32 MiB に制限する。API ごとの通常応答を大きく上回る共通上限で過大応答を防ぐ。
- `[NicoCommentApiClient.kt:fetchThreads]` および `[NicoInteractionApiClient.kt]` のコメント変更系（`postComment`, `deleteComment`, `postNicoru`）: 共通の `nicoCommentEndpointUrl` で `nicovideo.jp`、`dmc.nico`、`nimg.jp` と各サブドメインの既定ポート 443 HTTPS（クエリ・フラグメント・ユーザー情報なし）を検証し、`followRedirects = false` の派生クライアントで送信する。`fetchThreads` の応答は `bodyAsBoundedText` と `NicoApiConstants.sharedJsonParser` を用い、申告長と実データの両方を 16 MiB 以下に制限する。
- `[NicoSearchApiClient.kt:fetchVideoSummariesByContentIds]`: 重複と空白 ID を除去した上で `chunked(100)` により API 上限 100 件単位で分割取得する。
- `[NicoDicApiClient.kt:NicoDicApiClient]`: 同時リクエスト数を `Semaphore(MAX_CONCURRENCY = 6)` で制限し、`LruCache(MAX_CACHE_ENTRIES = 1000)` に結果をキャッシュする。
- `[NicoTagApiClient.kt:parseTagMutationResponse]` は HTTP と `meta` の両方を検証する。`KEY_EXPIRED` は `[NicoTagApiClient.kt:TagKeyExpiredException]` に変換し、正常応答では `data.tags` または `data.items` を返す。
- `[NicoCollectionPageApi.kt:NicoCollectionPageApi]`: 公開取得（`fetchPublicMylistPage`, `fetchSeriesPage`）では Cookie を送信せず、HTTP エラー・`meta` エラー（`meta.status == 429` の `CloudRateLimitTracker` 記録含む）・必須配列欠損を空一覧に変換しない。`NicoCloudApiClient.fetchMylists` も `CollectionMylistListRootDto` を用いて `meta` 検証と `data`/`mylists` 欠損検出・`meta.status == 429` 記録を行う。`fetchOwnedMylistsPage` は `/v1/users/me/mylists` で `pageSize=100` が `500 INTERNAL_SERVER_ERROR` となる実仕様に基づき `pageSize` を `OWNED_MYLIST_LIST_PAGE_SIZE = 50` 以内にクランプする。
- `[NicoUserApiClient.kt:buildUserVideoPage]`: `meta` エラーおよび `data` 欠損を例外とし、空 ID・ページ内重複を除外した `videos` と変換前の生件数 `rawItemCount`、負値除外済みの `totalCount` を返す。
- `[NicoUserApiClient.kt:searchUsers]`: `api.cas.nicovideo.jp/v1/search/users` の仕様上限に従い `limit` を `USER_SEARCH_MAX_LIMIT = 25` 以内にクランプし、`offset >= 0` を付与する（`26` 以上は HTTP 400 となるため禁止）。戻り値は `UserSearchPage`（`meta.totalCount` と生件数から `hasMore` / `nextOffset` を算出）。ユーザーID直接指定は `offset <= 0` のときのみ 1 件解決して `hasMore = false` で終了する。

## Side Effects
- `[NicoAuthApiClient.kt:NicoAuthApiClient]` 〜 `[NicoWatchApiClient.kt:NicoWatchApiClient]`: ニコニコ各外部 HTTPS エンドポイントに対して HTTP GET/POST/PUT/DELETE 通信を実行し、いいね・コメント投稿/削除・ニコる・フォロー・タグ編集・あとで見る/マイリスト/視聴履歴の変更を伴う。
- `[NicoDicApiClient.kt:articleCache]`: インメモリ `LruCache` を `synchronized` ブロック内で読み書きする。
- `[NicoAuthApiClient.kt:fetchMe]`, `[NicoSearchApiClient.kt:fetchVideoSummariesByContentIds]`, `[NicoWatchApiClient.kt:fetchWatchData]`: デコード/通信エラー時に `[SafeLog.kt:safeLogE]` へ例外種別付きサニタイズ要約ログを出力する。

## Verification
- Run: `./gradlew assembleDebug`

- 個別本文上限を持つ Watch・認証・キー取得・変更系・GitHub Releases は `prepareGet` / `preparePost` 等の `execute` 内で検証と解析を完了する。通常の `get` / `post` による全量キャッシュを先行させず、例外・取消時も execute の応答破棄に委ねる。`BoundedStreamingApiTest` は実クライアント経路で上限超過時に全量受信せずに失敗することを検証する。
