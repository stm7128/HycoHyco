# ニコニコ動画 内部API 完全リファレンス & 知見チートシート (HycoHyco 開発ナレッジ)

このドキュメントは、サードパーティ製ニコニコ動画クライアント **「HycoHyco（ハイコハイコ）」** の開発過程で解析・検証・蓄積された、**ニコニコ動画（nicovideo.jp）の内部 API 仕様・エンドポイント・必須ヘッダー・通信フロー・注意点・ハマりどころ** を網羅的に集約した総合辞書です。

通信の変更時には該当節の観測時点と、[API クライアントの実装](../app/src/main/java/com/github/stm7128/hycohyco/data/api/EGM.md)・テストを照合してください。[依頼別の案内](00_overview.md) から関連機能を探せます。

---

## 目次

1. [共通ルール・認証・必須ヘッダー](#1-共通ルール認証必須ヘッダー)
2. [Watch API & Domand HLS (動画再生基盤)](#2-watch-api--domand-hls-動画再生基盤)
3. [nvcomment API (コメント取得・投稿・自コメント削除・ニコる)](#3-nvcomment-api-コメント取得投稿自コメント削除ニコる)
4. [スナップショット検索 API v2 & ランキング](#4-スナップショット検索-api-v2--ランキング)
5. [公式クラウドライブラリ API (あとで見る・マイリスト)](#5-公式クラウドライブラリ-api-あとで見るマイリスト)
6. [フォロー新着タイムライン API (2024年8月リニューアル版)](#6-フォロー新着タイムライン-api-2024年8月リニューアル版)
7. [双方向インタラクション API (「いいね！」送信/解除)](#7-双方向インタラクション-api-いいね送信解除)
8. [ユーザー・シリーズ・レコメンド・検索 API](#8-ユーザーシリーズレコメンド検索-api)
9. [知っておくべきエラーコード & トラブルシューティング](#9-知っておくべきエラーコード--トラブルシューティング)
10. [アカウント各種クラウド履歴 API (視聴・いいね！・ニコられた・ニコった)](#10-アカウント各種クラウド履歴-api-視聴いいねニコられたニコった)
11. [ニコニコショート (Niconico Shorts) API](#11-ニコニコショート-niconico-shorts-api)
12. [動画タグ (Tags) 取得・追加・削除・ロック API](#12-動画タグ-tags-取得追加削除ロック-api)
13. [コンテンツツリー (親作品・子作品 / ニコニ・コモンズ) API](#13-コンテンツツリー-親作品子作品--ニコニコモンズ-api)

---

## 1. 共通ルール・認証・必須ヘッダー

### 1.1 基本リクエストヘッダー
ニコニコ動画の API (`nvapi.nicovideo.jp`, `www.nicovideo.jp`, `api.feed.nicovideo.jp`) を叩く際は、以下のヘッダーが必須です。

| ヘッダー名 | 推奨値 / 仕様 | 備考 |
| :--- | :--- | :--- |
| `User-Agent` | `Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 ... HycoHyco/1.0` | 公式クライアントまたはモダンブラウザを模倣 |
| `X-Frontend-Id` | `6` | Web フロントエンド識別子 (Android 公式は `3` だが API 仕様が一部異なるため Web の `6` を推奨) |
| `X-Frontend-Version` | `0` | フロントエンドバージョン |
| `X-Request-With` | `https://www.nicovideo.jp` | CSRF 防止ヘッダー（後述の更新・判定 API で必須。Watch API / キー取得系では省略） |
| `Origin` | `https://www.nicovideo.jp` | POST / DELETE 送信時の CORS/CSRF チェック用（`X-Request-With` とセットで制御） |
| `Referer` | `https://www.nicovideo.jp/watch/{videoId}` | 動画視聴・操作時の参照元 URL |

- ⚠️ **`X-Request-With` / `Origin` の付与ルール（`applyNicoHeaders` の使い分け）**:
  - Watch API（`watch/v3`, `watch/v3_guest`）およびコメントキー取得系（`comment/keys/post`, `comment/keys/delete`, `comment/keys/nicoru`）は `requestWith = null` を指定し、`X-Request-With` および `Origin` を送信しない。
  - 一方、クラウドライブラリ操作、いいね！、タグ編集、フォロー判定/変更、コメント投稿などでは `X-Request-With: https://www.nicovideo.jp` と `Origin: https://www.nicovideo.jp` の付与が必要となる。

### 1.2 認証 Cookie の取り扱い
- ニコニコの認証は Cookie (`user_session` および `user_session_secure`) で管理されます。
- **WebView からの抽出**:
  - `https://account.nicovideo.jp/login` でユーザーがログインを完了した後、`android.webkit.CookieManager` から `user_session` (`user_session_XXXXX`) を抽出し、DataStore に永続化。WebView は即破棄します。
- **リクエスト時の送信形式**:
  - `Cookie: user_session=user_session_XXXXX`
- 共通 Ktor / OkHttp クライアントは自動リダイレクトを無効化する。認証 Cookie を含む API が 3xx を返した場合、別ホストへ追従せず応答をエラーとして処理する。新たなリダイレクト対応を追加する場合は、遷移先 URL と送信ヘッダーを個別に検証する。
- Ktor 共通 API 通信は展開後 32 MiB を上限とし、申告長またはストリーム実読み取り量が超過した場合は本文読み込みを失敗させる。個別上限は Watch v3 が 8 MiB、認証・キー取得・タグ編集などの小さい応答が 1 MiB、GitHub リリース確認が 2 MiB。対象の要求は Ktor の `prepareGet` 等で準備し、`execute` 内で本文を順次読み取る。全量のキャッシュを避け、上限を超える最初の 1 バイトで解析を中止する。
- URL パスへ展開する動画 ID は `sm` / `nm` / `so` / `ss` と数字の形式に限定する。不透明なニコる ID は英数字・`_`・`-` のみ、1〜128 文字に制限し、パス区切り等を拒否する。

---

## 2. Watch API & Domand HLS (動画再生基盤)

アプリ実装では Watch API の動画 ID を `sm` / `nm` / `so` / `ss` + 数字に制限し、応答本文は展開後 8 MiB 以下に制限する。Domand マスター URL と各 HLS リソース URL は HTTPS・443 番ポート・`nicovideo.jp` / `dmc.nico` / `nimg.jp` のいずれかのホストに限定する。再生用専用 OkHttp クライアントは自動リダイレクトを無効化し、`domand_bid` Cookie は `*.domand.nicovideo.jp` の要求にのみ送信する。

ニコニコ動画は 2024 年現在、従来の DMC 配信から **Domand (HLS)** 配信へ完全移行しています。動画を再生するには **2段階のリクエスト** が必要です。

```mermaid
sequenceDiagram
    autonumber
    participant App as HycoHyco Client
    participant WatchApi as www.nicovideo.jp/api/watch
    participant DomandApi as nvapi.nicovideo.jp/v1/watch

    App->>WatchApi: ① GET /api/watch/v3/{videoId} (または v3_guest)<br>Header: Accept: */*, Cookie: user_session
    WatchApi-->>App: 200 OK (watchTrackId, accessRightKey, トラック一覧, Set-Cookie: nicosid)

    App->>DomandApi: ② POST /v1/watch/{videoId}/access-rights/hls?actionTrackId={watchTrackId}<br>Header: X-Access-Right-Key, Cookie: nicosid=..., Body: outputs(直積ペア)
    DomandApi-->>App: 201 Created (contentUrl .m3u8, Set-Cookie: domand_bid)
    
    App->>App: Media3 (ExoPlayer) に contentUrl と Cookie: domand_bid を渡して HLS 再生開始
```

### 2.1 Step ①: Watch メタデータ取得
- **URL**:
  - 未ログイン時: `GET https://www.nicovideo.jp/api/watch/v3_guest/{videoId}?actionTrackId={actionTrackId}`
  - ログイン時: `GET https://www.nicovideo.jp/api/watch/v3/{videoId}?actionTrackId={actionTrackId}`
- `actionTrackId`: クライアント生成の任意文字列。本アプリは `HycoHyco_{現在時刻ミリ秒}`（例: `HycoHyco_1796800000000`）を使用（`NicoWatchApiClient`）。
- **必須ヘッダー**:
  - `Accept: */*` (⚠️ **重要**: `application/json` を送ると Apache コンテントネゴシエーションにより `406 Not Acceptable` エラーになります)
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `Cookie: user_session=...` (ログイン時)
- **レスポンスから抽出する重要キー**:
  - `data.client.watchTrackId`: Step ② のクエリ `actionTrackId` に渡す追跡 ID
  - `data.media.domand.accessRightKey`: Step ② のヘッダー `X-Access-Right-Key` に渡すワンタイムトークン
  - `data.media.domand.videos[]`: 利用可能な映像トラック (`id`, `label`, `bitRate`, `height`)
  - `data.media.domand.audios[]`: 利用可能な音声トラック (`id`, `bitRate`)
  - `Set-Cookie`: レスポンスヘッダーから **`nicosid`** Cookie を抽出（Step ② で必須）
  - `data.comment.nvComment`: コメントサーバー情報（後述）
  - `data.video.viewer.like.isLiked`: いいね済み状態 (⚠️ **最重要**: `data.like` ではなく `data.video.viewer.like.isLiked` 配下に格納される)
  - `data.video.count.like`: 動画の総いいね数
  - `data.owner.viewer.isFollowing`: ⚠️ **注意: 常に `false` を返すダミー値**。実際のフォロー判定には後述の `user-follow-api.nicovideo.jp/v1/user/followees/bulk/niconico-users.json` を使用すること。
  - `data.genre`: 動画ジャンル情報（`key`, `label`, `isNotSet`）。`isNotSet == true` または `key == "none"` の場合は未設定として扱う（M83 視聴統計のジャンル集計に使用）。
  - `data.series`: 所属シリーズ情報（前後の動画 ID）
- **エラー時（非公開・削除・会員限定等）のレスポンス仕様**:
  - ステータス: `400 Bad Request` (errorCode: `FORBIDDEN`) または `404 Not Found`
  - `data.reasonCode`:
    - `RIGHT_HOLDER_DELETE_VIDEO`: 権利者申し立てによる削除
    - `ADMINISTRATOR_DELETE_VIDEO`: 運営管理者による削除
    - `DELETED_VIDEO` / `DELETED_POSTER_VIDEO`: 投稿者による削除
    - `DELETED_CHANNEL_VIDEO` / `DELETED_COMMUNITY_VIDEO`: チャンネル閉鎖 / コミュニティ削除
    - `HIDDEN_VIDEO` / `PRIVATE_VIDEO`: 非公開設定
    - `CHANNEL_MEMBER_ONLY`: チャンネル会員限定
    - `COMMUNITY_ONLY`: コミュニティ限定
    - `PREMIUM_ONLY`: プレミアム会員限定
    - `PPV_VIDEO`: 有料（PPV）動画
    - `HARMFUL_VIDEO`: センシティブ・年齢制限
    - `DOMESTIC_VIDEO` / `HIGH_RISK_COUNTRY_VIDEO`: 地域制限
  - `data.deletedMessage`: 公式の具体的な削除理由文面（HTMLタグ `<br>` を含む。例: `この動画は個人の申立により、肖像権侵害として削除されました。<br>対象物: 個人の肖像`）

### 2.2 Step ②: Domand HLS アクセス権取得
- **URL**: `POST https://nvapi.nicovideo.jp/v1/watch/{videoId}/access-rights/hls?actionTrackId={watchTrackId}`
- **必須ヘッダー**:
  - `X-Access-Right-Key`: `{accessRightKey}`
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `X-Request-With: https://www.nicovideo.jp`
  - `Cookie: nicosid={nicosid}; user_session={user_session}` (⚠️ `nicosid` がないと `400 INVALID_PARAMETER` エラー)
  - `Content-Type: application/json`
- **リクエストボディ (`outputs`)**:
  - 利用可能な映像トラックと音声トラックの全組み合わせ直積ペア配列を送信します。
  ```json
  {
    "outputs": [
      ["video-h264-720p", "audio-aac-192kbps"],
      ["video-h264-720p", "audio-aac-64kbps"],
      ["video-h264-360p", "audio-aac-192kbps"],
      ["video-h264-360p", "audio-aac-64kbps"]
    ]
  }
  ```
- **レスポンス (201 Created)**:
  - `data.contentUrl`: HLS マスタープレイリスト (`.m3u8`) の URL
  - `Set-Cookie`: **`domand_bid=...`** (メディアセグメントのダウンロードに必須の認可 Cookie)

### 2.3 ExoPlayer (Media3) での再生
- `contentUrl` を `HlsMediaSource` に渡す際、OkHttp `DataSource.Factory` に `Cookie: domand_bid=...` を付加します。

### 2.4 Domand ストーリーボード（シークバープレビュー）取得
- **前提**: Watch API 応答の `data.media.domand.isStoryboardAvailable == true` の場合のみリクエストします。
- **URL**: `POST https://nvapi.nicovideo.jp/v1/watch/{videoId}/access-rights/storyboard?actionTrackId={watchTrackId}`
- **必須ヘッダー・ボディ**:
  - `X-Access-Right-Key`: `{accessRightKey}`
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`, `X-Request-With: https://www.nicovideo.jp`
  - `Cookie: nicosid={nicosid}; user_session={user_session}`
  - `Content-Type: application/json`、ボディ `"{}"`
- **レスポンス**: `data.contentUrl`（マニフェスト `storyboard.json` URL）と `Set-Cookie: domand_bid=...`。
- **セキュリティ・上限**: `contentUrl` およびシート URL は `parseNicoServiceUrl` で公式 HTTPS ドメインのみ許可し、`domand_bid` Cookie は `domandBidCookieForHost` で `domand.nicovideo.jp` 配下のみ送信する。マニフェストは 1 MB、各シート画像は 4 MB を上限とする。`interval` は数値・文字列の両形式を受け付ける。

---

## 3. nvcomment API (コメント取得・投稿・自コメント削除・ニコる)

2024 年現在のニコニコ動画は、旧式メッセージサーバー（XML/パケット方式）を廃止し、**nvcomment (JSON API)** に統一されています。

> **ホスト表記の統一**: コメント系 API のホストは Watch API の `data.comment.nvComment.server`（通常 `https://public.nvcomment.nicovideo.jp`）を使用する。本セクションの `public.nvcomment.nicovideo.jp` / `{nvCommentServer}` はいずれもこの値を指す（取得できない場合のアプリ側フォールバックも `https://public.nvcomment.nicovideo.jp`）。

### 3.1 コメント取得 & 自コメント自動判定
- **URL**: `POST https://public.nvcomment.nicovideo.jp/v1/threads` (ホストは Watch API の `data.comment.nvComment.server`)
- **ヘッダー**:
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `Cookie: user_session=...` (⚠️ **推奨**: ログイン Cookie を付与してリクエストすると、サーバー側で自コメント判定が行われ、レスポンス各コメントに `isMyPost: true` が返却されます)
  - `Content-Type: application/json`
- **リクエストボディ**:
  ```json
  {
    "params": {
      "targets": [
        { "id": "スレッドID", "fork": "main" },
        { "id": "スレッドID", "fork": "easy" }
      ],
      "language": "ja-jp"
    },
    "threadKey": "{nvComment.threadKey}"
  }
  ```
- **コメントモデル**:
  - `id`: コメント固有 ID (String, 例: `"1569745841089982464"`)
  - `no`: コメント番号 (Long, 例: `35`)
  - `vposMs`: 再生開始からのミリ秒
  - `body`: コメント本文
  - `commands`: `["shita", "big", "red", "184"]` 等の修飾配列
  - `nicoruCount`: ニコられた数
  - `userId`: コメント投稿者ハッシュ ID
  - `isMyPost`: **自コメント判定フラグ** (`Boolean`)。ログイン時に自分が投稿したコメント（別ブラウザ再ログインや184匿名投稿含む）は自動的に `true` となる。公式クライアントはこのフラグをもとに弾幕に黄色枠（`#FFEE00`）を描画する。

### 3.2 コメント投稿 (2段階フロー: postKey 取得 → 投稿)
ログインユーザーがコメントを投稿する際は、事前に `postKey`（ワンタイム投稿トークン）を取得する必要があります。

1. **Step ①: `postKey` の取得**:
   - **URL**: `GET https://nvapi.nicovideo.jp/v1/comment/keys/post?threadId={threadId}`
   - ※`{threadId}` は Watch API の `data.comment.threads[]` のうち `isDefaultPostTarget == true` (または `forkLabel == "main"`) のスレッド `id`。
   - **必須ヘッダー**:
     - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
     - `Cookie: user_session=...`
     - ※ `X-Request-With` / `Origin` は付与しない (`requestWith = null`)。
   - **レスポンス (200 OK)**:
     ```json
     {
       "meta": { "status": 200 },
       "data": {
         "postKey": "eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9...",
         "challenge": { "isRequired": false }
       }
     }
     ```
2. **Step ②: コメント本体の POST**:
   - **URL**: `POST https://public.nvcomment.nicovideo.jp/v1/threads/{threadId}/comments` (ホストは Watch API の `data.comment.nvComment.server`)
   - **必須ヘッダー**:
     - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
     - `X-Request-With: https://www.nicovideo.jp`
     - `Origin: https://www.nicovideo.jp`
     - `Cookie: user_session=...` (⚠️ **必須**: Cookie がないと `400 INVALID_TOKEN` となり投稿に失敗します)
     - `Content-Type: application/json`
   - **リクエストボディ**:
     ```json
     {
       "videoId": "sm46570898",
       "body": "コメント本文",
       "commands": ["184", "shita", "red"],
       "vposMs": 45200,
       "postKey": "{postKey}"
     }
     ```
   - **レスポンス (201 Created)**:
     ```json
     {
       "meta": { "status": 201 },
       "data": {
         "id": "1569754615552978944",
         "no": 293,
         "shouldRefreshKey": false
       }
     }
     ```
     ※⚠️ **注意**: レスポンスの `data` には `id` と `no` のみが返却され、`body` や `vposMs` は含まれません。クライアント側で投稿時の本文・再生位置を引き回す必要があります。

### 3.3 自コメント削除 (2段階フロー: deleteKey 取得 → PUT 送信)
自分が投稿したコメントを削除する際、公式 Web クライアントは以下の 2段階フローで処理します。

1. **Step ①: `deleteKey` の取得**:
   - **URL**: `GET https://nvapi.nicovideo.jp/v1/comment/keys/delete?threadId={threadId}`
   - **必須ヘッダー**:
     - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
     - `Cookie: user_session=...`
     - ※ `X-Request-With` / `Origin` は付与しない (`requestWith = null`)。
   - **レスポンス (200 OK)**:
     ```json
     {
       "meta": { "status": 200 },
       "data": {
         "deleteKey": "eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9..."
       }
     }
     ```
2. **Step ②: `comment-comment-owner-deletions` への PUT 送信**:
   - **URL**: `PUT https://public.nvcomment.nicovideo.jp/v1/threads/{threadId}/comment-comment-owner-deletions`
   - **必須ヘッダー**:
     - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
     - `Referer: https://www.nicovideo.jp/watch/{videoId}`
     - `Content-Type: application/json`
   - **リクエストボディ (JSON)**:
     ```json
     {
       "videoId": "sm45478959",
       "targets": [
         {
           "no": 35,
           "operation": "DELETE"
         }
       ],
       "fork": "main",
       "language": "ja-jp",
       "deleteKey": "{deleteKey}"
     }
     ```
   - ⚠️ **最重要知見（ハマりどころ）**:
     - **外殻 `params` ラップの禁止**: `{ "params": { ... } }` で送信すると `400 INVALID_PARAMETER` になります。必ずフラットな JSON を送信すること。
      - **`targets` の構造**: 要素は `{ "id": "...", "no": ... }` ではなく、**`{ "no": commentNo, "operation": "DELETE" }`** でなければなりません。`id` を含めたり `operation: "DELETE"` が欠落すると `400 INVALID_PARAMETER` になります。

### 3.4 コメントの「ニコる（Nicoru）」機能 (2段階フロー: nicoruKey 取得 → nicorus 投稿 & 解除)
ニコニコ動画のコメントに対して「ニコる（評価・賞賛）」を送信・解除する完全ネイティブ API 仕様。

#### ① ニコるキー取得 API (`nvapi`)
- **メソッド**: `GET`
- **URL**: `https://nvapi.nicovideo.jp/v1/comment/keys/nicoru?threadId={threadId}&fork={fork}` (デフォルト `fork=main`)
- **必須ヘッダー**:
  - `User-Agent`: 公式互換 UA
  - `X-Frontend-Id`: `6`
  - `X-Frontend-Version`: `0`
  - `Cookie`: `user_session=...` (ログイン必須)
  - ※ `X-Request-With` / `Origin` は付与しない (`requestWith = null`)。
- **レスポンス**:
  ```json
  {
    "meta": { "status": 200 },
    "data": {
      "nicoruKey": "eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzUxMiJ9..."
    }
  }
  ```

#### ② ニコる実行 API (`nvcomment`)
- **メソッド**: `POST`
- **URL**: `https://{nvCommentServer}/v1/threads/{threadId}/nicorus?pc=1` (末尾の `?pc=1` が必須)
- **必須ヘッダー**:
  - `User-Agent`: 公式互換 UA
  - `X-Frontend-Id`: `6`
  - `X-Frontend-Version`: `0`
  - `X-Client-Os-Type`: `others`
  - `Content-Type`: `application/json`
  - ※ Cookie は不要（`nicoruKey` の JWT 内にユーザー識別子が含まれるため）
- **リクエストボディ (フラット JSON)**:
  ```json
  {
    "videoId": "{videoId}",
    "fork": "main",
    "no": 4118020,
    "content": "混ぜるな危険ｗｗｗ",
    "nicoruKey": "{nicoruKey}"
  }
  ```
- **レスポンス (HTTP 201 Created)**:
  ```json
  {
    "meta": { "status": 201 },
    "data": {
      "nicoruId": "01M7387GT3HJWVVSMEDHMGPK49",
      "nicoruCount": 158
    }
  }
  ```

#### ③ ニコる解除 API (`nvapi`)
- **メソッド**: `DELETE`
- **URL**: `https://nvapi.nicovideo.jp/v1/users/me/nicoru/send/{nicoruId}`
- **必須ヘッダー**:
  - `X-Frontend-Id`: `6`
  - `X-Frontend-Version`: `0`
  - `X-Request-With`: `https://www.nicovideo.jp`
  - `Cookie`: `user_session=...`
- **レスポンス (HTTP 200 OK)**:
  ```json
  {
    "meta": { "status": 200 },
    "data": []
  }
  ```

#### ④ ニコる数による背景色の階層（ヒートマップ表示）
公式アプリ・Web準拠のニコるレベル：
- **Lv0 (0件)**: 通常のダーク背景（透明）
- **Lv1 (1〜4件)**: ごく薄い琥珀色背景 (`#FFB300`, alpha: `0.08f`)
- **Lv2 (5〜9件)**: 中程度の琥珀色背景 (`#FFB300`, alpha: `0.16f`)
- **Lv3 (10〜29件)**: 濃い琥珀色背景 (`#FFB300`, alpha: `0.28f`)
- **Lv4 (30件以上)**: 最も濃い金色琥珀色背景 (`#FFB300`, alpha: `0.42f`)
- 自分がニコったコメントはアイコンが黄色点灯（`#FCD842`）し、数字も黄色表示。

---

## 4. スナップショット検索 API v2 & ランキング

### 4.1 スナップショット検索 API v2
- **URL**: `GET https://snapshot.search.nicovideo.jp/api/v2/snapshot/video/contents/search`
- **主要クエリパラメータ**:
  - `q`: 検索キーワード（一括 ID 照会時は空文字 `""`）
  - `targets`: 検索対象フィールド（`title,description,tags` またはタグ完全一致 `tagsExact`）
    - ⚠️ **重要ハマりどころ**: `targets` に `contentId` を含めると **`400 Bad Request`** になります。動画IDは `q` に含めるか、後述の `filters[contentId][{i}]` で指定します。
  - `fields`: 取得するフィールド一覧（カンマ区切り）
    - `contentId,title,userId,viewCounter,commentCounter,likeCounter,mylistCounter,thumbnailUrl,startTime,lengthSeconds,genre,tags`
    - ⚠️ `userId` を含めることで検索結果に投稿者 ID を、`genre,tags` を含めることで視聴統計のオンデマンドメタデータ補完用情報を取得できます。
  - `_sort`: 並び替え順（`SearchSort` 全 14 種に対応）
    - `-viewCounter` / `+viewCounter` (再生数多い順 / 少ない順)
    - `-startTime` / `+startTime` (投稿新しい順 / 古い順)
    - `-lastCommentTime` / `+lastCommentTime` (コメント新しい順 / 古い順)
    - `-commentCounter` / `+commentCounter` (コメント多い順 / 少ない順)
    - `-likeCounter` / `+likeCounter` (いいね多い順 / 少ない順)
    - `-mylistCounter` / `+mylistCounter` (マイリスト多い順 / 少ない順)
    - `-lengthSeconds` / `+lengthSeconds` (動画長い順 / 短い順)
  - `filters[startTime][gte]`: 投稿日時の下限フィルタ（`Asia/Tokyo` の ISO-8601 オフセット日時。ランキング期間絞り込み等で使用）
  - `filters[contentId][{index}]`: 指定動画 ID 群の一括取得（`index` は `0..99`）。`q=""`, `targets="title"`, `_sort="-viewCounter"`, `_limit=chunk.size`, `_context="HycoHyco"` と組み合わせて 100 件チャンクごとに取得する（`NicoSearchApiClient.fetchVideoSummariesByContentIds`）。
    - ⚠️ スナップショット検索はインデックス反映に数時間のラグがあるため、新規投稿など未ヒットの ID に対しては `nvapi /v1/videos?watchIds=...` を並列フォールバックして補完する（`VideoRepositoryImpl.getVideoSummaries`）。
  - `_limit`: 取得件数 (最大 100)
  - `_offset`: ページネーションオフセット
  - `_context`: アプリケーション識別子（`"HycoHyco"`）

### 4.2 人気ランキング（スナップショット検索ベース実装 & nvapi 参考）
- **HycoHyco の現行実装 (`VideoRepositoryImpl.getGenreRanking`)**:
  - 取得安定性と期間・ジャンル絞り込みを両立するため、実機ランキング取得は **スナップショット検索 API v2 (`4.1`)** を組み合わせて生成しています（`nvapi/v1/ranking` は現在未使用）。
  - **基本クエリ**: `targets=tagsExact` + `_sort=-viewCounter` + `filters[startTime][gte]`
  - **例外フォールバック（総合 × 全期間以外）**: `RankingGenre.ALL`（`総合`）かつ `term.daysAgo != null` の場合は `q=""`, `targets="title,description,tags"`（`SearchTarget.KEYWORD`）で集計期間内の全動画から再生数順に取得する。
  - **対応ジャンル (`RankingGenre`)**:
    - `ALL` (`ニコニコ動画` / 総合), `ENTERTAINMENT` (`エンターテイメント` / エンタメ), `MUSIC` (`音楽・サウンド` / 音楽), `GAME` (`ゲーム`), `ANIME` (`アニメ`), `VOCALOID` (`VOCALOID`), `COMMENTARY` (`解説・講座`), `OTHER` (`例のアレ`)
  - **対応集計期間 (`RankingTerm`)**:
    - `HOT` (急上昇: `3`日前以降), `WEEKLY` (週間: `7`日前以降), `MONTHLY` (月間: `30`日前以降), `TOTAL` (全期間: `filters[startTime][gte]` なし)
- **参考: 公式 `nvapi` ジャンルランキング API**:
  - **URL**: `GET https://nvapi.nicovideo.jp/v1/ranking/genre/{genre}?term=24h`
  - **ジャンル一覧**: `all`, `hot-topic`, `entertainment`, `radio`, `music_sound`, `dance`, `animal`, `nature`, `cooking`, `travel`, `vehicle`, `sports`, `society_politics_news`, `technology_craft`, `commentary_lecture`, `anime`, `game`, `other`

---

## 5. 公式クラウドライブラリ API (あとで見る・マイリスト)

### 5.1 「あとで見る」一覧
- **URL**: `GET https://nvapi.nicovideo.jp/v1/users/me/watch-later?page={page}&pageSize={pageSize}&sortKey={sortKey}&sortOrder={sortOrder}`（現行クライアント既定値: `pageSize=100`、安全上限 `100` ページ。M67-0 時点の旧実装には最大 `10` ページ固定・部分結果返却の制限があったが、現行の `CollectionPageLoader` では全ページ確定成功のみを採用する）
- **認証実測・公式 Web UI 実測（2026-12-14〜15）**:
  - `data.watchLater` フィールド（全 4 キー）: `items`, `hasInvisibleItems`, `totalCount`, `hasNext`。
  - `items[]` 要素キー（全 7 キー）: `itemId`, `watchId`, **`memo`**, **`decoratedMemoHtml`**, `addedAt`, `status`（`"public"` / `"hidden"` を観測）, `video`。マイリスト側の `description` / `mylistComment` と異なり、あとで見るは **`memo`** フィールド／パラメーターを使用する。
  - 公式 UI の並び替え選択肢 20 種（10 軸 × asc/desc）は `addedAt`, `title`, **`memo`**（`メモ昇順/降順`）, `registeredAt`, `viewCount`, `lastCommentTime`（`コメントが新しい順/古い順`）, `commentCount`, `likeCount`, `mylistCount`, `duration` を送信し、全 10 軸 × asc/desc で HTTP `200` を確認済み（9 軸で asc/desc 先頭 `itemId` 差異を確認、`memo` はメモ未設定標本により同一。非空 `memo` 時のサーバー比較順は別途確認対象）。
  - Cookie なし時は `401 UNAUTHORIZED`。
- **ヘッダー**: `X-Frontend-Id: 6`, `Cookie: user_session=...`

### 5.2 マイリスト一覧
- **URL**: `GET https://nvapi.nicovideo.jp/v1/users/me/mylists`（公式 Web は `?sampleItemCount=3&page=1&pageSize=50` 付きで取得）
  - ⚠️ **ページサイズ上限（2026-12-15 認証実測）**: `pageSize=100` を指定すると **`500 INTERNAL_SERVER_ERROR`** となる。`pageSize=50`・`sampleItemCount` あり/なし・無指定はいずれも **`200 OK`** を返すため、`fetchOwnedMylistsPage` は `pageSize` 上限を `50` に制限する。
- **レスポンス構造（2026-12-14〜15 観測）**: `data` キーは `totalCount`, `mylists[]`, `hasNext`（パラメータなし時も同じ 3 キーを返却）。`mylists[]` 要素（13 キー）は `id`, `isPublic`, `name`, `description`, `decoratedDescriptionHtml`, `defaultSortKey`, `defaultSortOrder`, `itemsCount`, `owner`, `sampleItems`, `followerCount`, `createdAt`, `isFollowing`。
- **ヘッダー**: `X-Frontend-Id: 6`, `Cookie: user_session=...`

### 5.3 マイリスト詳細・動画一覧
- **URL**:
  - 自身のアカウントのマイリスト（非公開含む）: `GET https://nvapi.nicovideo.jp/v1/users/me/mylists/{mylistId}?page={page}&pageSize={pageSize}`
  - 他人の公開マイリスト: `GET https://nvapi.nicovideo.jp/v2/mylists/{mylistId}?page={page}&pageSize={pageSize}`
  - ※注意: 自身の非公開マイリスト（`isPublic: false`）に対して `v2/mylists/{id}` を呼び出すと、ログインセッションがあっても `403 FORBIDDEN` となるため、`v1/users/me/mylists/{id}` を優先使用すること。
  - ※実装契約（`CloudCollectionReader` / `NicoCollectionPageApi`）: M67-0 時点の旧 `NicoCloudApiClient` 実装には `10` ページ打ち切り・理由不問フォールバック・1 ページ目のみの `fetchMylistDetail` があった。現行実装では入口別（`OWNED` / `PUBLIC` / `UNKNOWN_OWNER`）に経路を固定し、`UNKNOWN_OWNER` での初回 `404` かつ同一セッション世代の所有一覧（`/v1/users/me/mylists`, `pageSize=50` 上限）完全性検証・対象不在確定時のみ Cookie なしの `v2/mylists/{id}` へ切り替え、`CollectionPageLoader` で最大 `100` ページまで全件取得する。
- **公開マイリスト (`v2/mylists/{id}`) のレスポンス仕様（2026-12-14 観測: `mylistId=24972054`・全 337 件）**:
  - `data.mylist` フィールド（全 14 キー）: `id`, `name`, `description`, `decoratedDescriptionHtml`, `defaultSortKey`, `defaultSortOrder`, `items`, `totalItemCount`, `hasNext`, `isPublic`, `owner`, `hasInvisibleItems`, `followerCount`, `isFollowing`。総数キーは `totalCount` ではなく **`totalItemCount`**（1〜3 ページ目各 100 件 `hasNext=true`、4 ページ目 37 件 `hasNext=false`）。
  - `items[]` 要素（全 7 キー）: `itemId`, `watchId`, `description`（メモ本文）, `decoratedDescriptionHtml`, `addedAt`, `status`（`"public"` / `"deleted"` 等）, `video`。`status == "deleted"` の項目も `items[]` と `totalItemCount` に含まれ、標本では `public` 329 件 + `deleted` 8 件 = 337 件（`video.title = "削除された動画"`, `video.duration = 0` 等）となる。
  - 存在しないマイリスト ID は `404 NOT_FOUND`。
- **自分用マイリスト (`v1/users/me/mylists/{id}`) の認証実測仕様（2026-12-14〜15）**:
  - `data.mylist` の 14 キーおよび `items[]` の 7 キーは `v2/mylists/{id}` と同一（`isPublic`, `totalItemCount`, `hasNext`, `defaultSortKey`, `defaultSortOrder`, `items[].description`, `items[].status` を含む）。
  - 公式 UI の並び替え選択肢 20 種（`addedAt`, `title`, `mylistComment`, `registeredAt`, `viewCount`, `lastCommentTime`, `commentCount`, `likeCount`, `mylistCount`, `duration`）は全 10 軸 × asc/desc で HTTP `200` かつ先頭項目の変化を確認済み（100 件標本 `mylistId=73189810`、`pageSize=100` で 200）。
  - **補足（あとで見る・自分用マイリスト実測範囲）**: 2026-12-15 コンソール直接実行にて「あとで見る」（25 件）全 20 軸 200・15 パターン先頭変化、および「自分用マイリスト」（100 件）全 20 軸 200・12 パターン先頭変化を確認済み（ログイン状態で 101 件超を跨ぐ `page=2` の実応答のみ未実測）。
  - **他人の公開マイリスト vs 存在しない ID の判別**: ログイン中に他人の公開マイリスト（`24972054`）へ `v1/users/me/mylists/{id}` を直接送信すると HTTP **`404 NOT_FOUND`** が返り、存在しない ID（`999999999999`）の **`404 NOT_FOUND`** と応答上区別できない（Cookie なし時は `401 UNAUTHORIZED`）。そのため所有者不明のマイリストで公開側へ切り替えるには、同一セッション世代の `v1/users/me/mylists` 所有一覧を網羅的に確認し、非所有が確定した場合のみ `v2/mylists/{id}` へ移る必要がある。
- **サムネイル解決フォールバック (`CloudVideoItemDto.toVideoSummary`)**:
  - `thumbnail` の一部フィールドは `null` ではなく空文字 `""` が返ることがあるため、単純な `?:` ではなく `isNotBlank()` 判定で `largeUrl -> middleUrl -> url -> shortUrl -> short` の順に解決する。また `contentType` 欠損時は動画 ID の `ss` プレフィックスで `"short"` / `"long"` を補完する。
- **ヘッダー**: `X-Frontend-Id: 6`, `Cookie: user_session=...`（公開経路 `v2/mylists/{id}` は Cookie 不要）

### 5.4 「あとで見る」追加 (POST)
- **URL**: `POST https://nvapi.nicovideo.jp/v1/users/me/watch-later`
- **Content-Type**: `application/x-www-form-urlencoded`
- **Body**: `watchId={videoId}&memo=`
- **必須ヘッダー（重要）**:
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `X-Request-With: https://www.nicovideo.jp` (※必須。未付与時は `400 INVALID_PARAMETER` となる)
  - `Origin: https://www.nicovideo.jp` (※必須。未付与時は `400 INVALID_PARAMETER` となる)
  - `Referer: https://www.nicovideo.jp/watch/{videoId}`
  - `Cookie: user_session=...`
- **成功時レスポンス**: `201 Created` (`{"meta":{"status":201},"data":{"watchLater":{"item":{...}}}}`)

### 5.5 マイリスト項目追加 (POST)
- **URL**: `POST https://nvapi.nicovideo.jp/v1/users/me/mylists/{mylistId}/items?itemId={videoId}&description=`
- **必須ヘッダー（重要）**:
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `X-Request-With: https://www.nicovideo.jp` (※必須。未付与時は `400 INVALID_PARAMETER` となる)
  - `Origin: https://www.nicovideo.jp` (※必須。未付与時は `400 INVALID_PARAMETER` となる)
  - `Referer: https://www.nicovideo.jp/watch/{videoId}`
  - `Cookie: user_session=...`
- **成功時レスポンス**: `200 OK` (`{"meta":{"status":200}}`)

### 5.6 「あとで見る」項目削除 (DELETE)
- **URL**: `DELETE https://nvapi.nicovideo.jp/v1/users/me/watch-later?itemIds={itemId}`
- **クエリパラメータ**: `itemIds`（**正の数値 `WatchLaterItemDto.itemId` (`cloudItemId > 0L`) が必須**。動画ID `smXXXX` 等を渡すと削除できない。`NicoCloudApiClient.deleteWatchLater` は `itemId.toLongOrNull()?.takeIf { it > 0L }` のみを受理し、非数値・0 以下を指定した場合は旧仕様の全件一覧再取得フォールバックを行わず即座に `IllegalArgumentException` で失敗させる）
- **必須ヘッダー**:
  - `Accept: application/json;charset=utf-8`
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `X-Request-With: https://www.nicovideo.jp`
  - `Origin: https://www.nicovideo.jp`
  - `Referer: https://www.nicovideo.jp/my/watchlater`
  - `Cookie: user_session=...`
- **成功時レスポンス**: `200 OK` (`{"meta":{"status":200}}`)

### 5.7 マイリスト項目削除 (DELETE)
- **URL**: `DELETE https://nvapi.nicovideo.jp/v1/users/me/mylists/{mylistId}/items?itemIds={itemId}`
- **クエリパラメータ**: `itemIds`（**正の数値 `cloudItemId > 0L` が必須**。動画ID `smXXXX` 不可。`NicoCloudApiClient.deleteMylistItem` も同じく厳密パースのみを受理し、不正 ID 時は一覧再取得フォールバックなしで `IllegalArgumentException` を返す）
- **必須ヘッダー**:
  - `Accept: application/json;charset=utf-8`
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `X-Request-With: https://www.nicovideo.jp`
  - `Origin: https://www.nicovideo.jp`
  - `Referer: https://www.nicovideo.jp/my/mylist/{mylistId}`
  - `Cookie: user_session=...`
- **成功時レスポンス**: `200 OK` (`{"meta":{"status":200}}`)

### 5.8 マイリスト新規作成 (POST) 【2026-12-09 公式 Web 実測＋公式スクリプト解析確認済み】
- **URL**: `POST https://nvapi.nicovideo.jp/v1/users/me/mylists`
- **Content-Type**: **`application/x-www-form-urlencoded`**（公式フロントエンド `vendor.js` の `URLSearchParams` 送信を確認。⚠️ JSON ボディを送ると `200 OK` が返っても `isPublic` が文字列比較等により `false` 扱いになり反映されないため、必ずフォームエンコードで送ること）
- **必須ヘッダー**:
  - `Accept: application/json;charset=utf-8`
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `X-Request-With: https://www.nicovideo.jp`
  - `Origin: https://www.nicovideo.jp`
  - `Referer: https://www.nicovideo.jp/my/mylist`
  - `Cookie: user_session=...`
- **フォームパラメータ**:
  - `name` (文字列): マイリストタイトル
  - `description` (文字列): 説明文
  - `isPublic` (文字列 `"true"` / `"false"`): 公開設定
  - `defaultSortKey` (文字列): 例 `"addedAt"`
  - `defaultSortOrder` (文字列): 例 `"desc"`
- **成功時レスポンス (`200 OK`, `content-type: application/json`)**:
  ```json
  {
    "meta": { "status": 200 },
    "data": {
      "mylistId": 12345678,
      "mylist": {
        "id": 12345678,
        "name": "タイトル",
        "description": "説明文",
        "decoratedDescriptionHtml": "説明文",
        "defaultSortKey": "addedAt",
        "defaultSortOrder": "desc",
        "items": [],
        "totalItemCount": 0,
        "hasNext": false,
        "isPublic": false,
        "owner": {
          "ownerType": "user",
          "type": "user",
          "visibility": "visible",
          "id": "123456",
          "name": "ユーザー名",
          "iconUrl": "https://..."
        },
        "hasInvisibleItems": false,
        "followerCount": 0,
        "isFollowing": false
      }
    }
  }
  ```

### 5.9 マイリスト情報更新・編集 (PUT) 【2026-12-09 公式 Web 実測確認済み】
- **URL**: `PUT https://nvapi.nicovideo.jp/v1/users/me/mylists/{mylistId}`
  - ⚠️ **重要知見**: 一部文献の `PATCH` ではなく、公式 Web フロントエンドは **`PUT`** メソッドを使用している（実測 `200 OK`）。
- **必須ヘッダー・パラメータ**: `5.8` と同構成（`name`, `description`, `isPublic`, `defaultSortKey`, `defaultSortOrder`）。
- **成功時レスポンス (`200 OK`, `content-type: application/json`)**:
  ```json
  {
    "meta": { "status": 200 },
    "data": {
      "mylist": {
        "id": 12345678,
        "name": "変更後タイトル",
        "description": "変更後説明文",
        "decoratedDescriptionHtml": "変更後説明文",
        "defaultSortKey": "addedAt",
        "defaultSortOrder": "desc",
        "items": [],
        "totalItemCount": 0,
        "hasNext": false,
        "isPublic": true,
        "owner": { "...": "..." },
        "hasInvisibleItems": false,
        "followerCount": 0,
        "isFollowing": false
      }
    }
  }
  ```

### 5.10 マイリスト削除 (DELETE) 【2026-12-09 公式 Web 実測確認済み】
- **URL**: `DELETE https://nvapi.nicovideo.jp/v1/users/me/mylists/{mylistId}`
- **必須ヘッダー**:
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `X-Request-With: https://www.nicovideo.jp`
  - `Origin: https://www.nicovideo.jp`
  - `Referer: https://www.nicovideo.jp/my/mylist`
  - `Cookie: user_session=...`
- **成功時レスポンス (`200 OK`)**: `{"meta":{"status":200}}`

### 5.11 入口別 並び替えパラメーター・ページング対応表（M67-0 調査整理）

2026-12-14 の Cookie なし GET 観測および公式 Web UI（ログイン中 SPA 含む）実測の整理。観測値も恒久的な保証ではない。

| 並び軸（`VideoSortOrder`） | 投稿動画 `v3/users/{id}/videos` | 投稿ショート `selectContentType=short` | 公開マイリスト `v2/mylists/{id}` | 自分用マイリスト `v1/users/me/mylists/{id}` | あとで見る `v1/users/me/watch-later` | シリーズ `v1/series/{id}` |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 登録日時 (`ADDED_AT_*`) | 非対象（`addedAt` は `400`） | 非対象（`400`） | `addedAt`（200・p1/p2 境界整合） | `addedAt`（200・UI 確認・asc/desc 先頭差） | `addedAt`（200・UI 確認・asc/desc 先頭差） | 非対象（登録日時なし） |
| タイトル (`TITLE_*`) | 非対象 | 非対象 | `title`（200・asc/desc 反転確認） | `title`（200・UI 確認・asc/desc 先頭差） | `title`（200・UI 確認・asc/desc 先頭差） | 非対象（端末比較可） |
| メモ (`MEMO_*`) | 非対象 | 非対象 | `mylistComment`（200・`items[].description` 降順/昇順確認。※ `description` / `memo` は `500`） | `mylistComment`（200・UI 確認・asc/desc 先頭差） | `memo`（200・UI 確認・`items[].memo` 参照。※ 未設定標本のため同順） | 非対象（メモ項目なし） |
| 投稿日時 (`REGISTERED_AT_*`) | `registeredAt`（200・p1/p2 境界整合） | `registeredAt`（200・p1/p2 境界整合） | `registeredAt`（200・p1/p2 境界整合） | `registeredAt`（200・UI 確認・asc/desc 先頭差） | `registeredAt`（200・UI 確認・asc/desc 先頭差） | サーバー無視（端末比較可） |
| 再生数 (`VIEW_COUNT_*`) | `viewCount`（200・p1/p2 境界整合） | `viewCount`（200・p1/p2 境界整合） | `viewCount`（200・p1/p2 境界整合） | `viewCount`（200・UI 確認・asc/desc 先頭差） | `viewCount`（200・UI 確認・asc/desc 先頭差） | サーバー無視（端末比較可） |
| コメント日時 (`COMMENT_TIME_*`) | `lastCommentTime`（200・公式 UI 送信値確認・asc/desc 先頭差。※ 比較時刻欠損） | `lastCommentTime`（200・asc/desc 先頭差。※ 比較時刻欠損） | `lastCommentTime`（200・asc/desc 先頭差。※ `latestCommentAt` は `500`） | `lastCommentTime`（200・UI 確認・asc/desc 先頭差） | `lastCommentTime`（200・UI 確認・asc/desc 先頭差） | **非対応**（サーバー無視かつ比較用コメント時刻なし） |
| コメント数 (`COMMENT_COUNT_*`) | `commentCount`（200・p1/p2 境界整合） | `commentCount`（200・p1/p2 境界整合） | `commentCount`（200・p1/p2 境界整合） | `commentCount`（200・UI 確認・asc/desc 先頭差） | `commentCount`（200・UI 確認・asc/desc 先頭差） | サーバー無視（端末比較可） |
| いいね！数 (`LIKE_COUNT_*`) | `likeCount`（200・p1/p2 境界整合） | `likeCount`（200・p1/p2 境界整合） | `likeCount`（200・p1/p2 境界整合） | `likeCount`（200・UI 確認・asc/desc 先頭差） | `likeCount`（200・UI 確認・asc/desc 先頭差） | サーバー無視（端末比較可） |
| マイリスト数 (`MYLIST_COUNT_*`) | `mylistCount`（200・p1/p2 境界整合） | `mylistCount`（200・p1/p2 境界整合） | `mylistCount`（200・p1/p2 境界整合） | `mylistCount`（200・UI 確認・asc/desc 先頭差） | `mylistCount`（200・UI 確認・asc/desc 先頭差） | サーバー無視（端末比較可） |
| 再生時間 (`DURATION_*`) | `duration`（200・p1/p2 境界整合） | `duration`（200・p1/p2 境界整合） | `duration`（200・`status=="public"` のみ厳密整合。`deleted` は `duration=0` のため見かけ逆転あり） | `duration`（200・UI 確認・asc/desc 先頭差） | `duration`（200・UI 確認・asc/desc 先頭差） | サーバー無視（端末比較可） |

- **非対応パラメーター時の応答**: `v3/users/{id}/videos` は不正な `sortKey` / `sortOrder` で `400 INVALID_PARAMETER`。`v2/mylists/{id}` は非対応 `sortKey`（`description`, `memo`, `latestCommentAt` 等）や不正 `sortOrder` で `500 INTERNAL_SERVER_ERROR`。`v1/series/{id}` は `sortKey` / `sortOrder` を渡しても `200 OK` のまま無視して設定順（`items[].meta.order` 昇順）を返す。
- **メモ欄パラメーターの相違（重要）**: 公式マイリスト（公開・自分用とも）は `sortKey=mylistComment` / アイテム `description` を使用する一方、「あとで見る」は `sortKey=memo` / アイテム `memo` を使用する。
- **ページング終端仕様（観測済み）**:
  - `v3/users/{id}/videos`: `data.totalCount` と `items[].essential`。ページは `page` (1始まり) / `pageSize` (アプリ既定 `25`)。
  - `v2/mylists/{id}`・`v1/users/me/mylists/{id}`: 共通の 14 キー構造で `data.mylist.totalItemCount` と `data.mylist.hasNext`（`pageSize=100` 確認済み）。
  - `v1/users/me/watch-later`: `data.watchLater.totalCount` と `data.watchLater.hasNext`。
  - `v1/series/{id}`: `data.hasNext` **なし**。`data.totalCount` と `items` 配列のみ。無指定時は 178 件（100 件超）も一括返却、明示 `page` / `pageSize=100` 分割と同一順序・境界を確認。

---

## 6. フォロー新着タイムライン API (2024年8月リニューアル版)

⚠️ **最重要知見**:
2024 年 8 月のシステム障害・リニューアル以降、旧エンドポイント（`follow/videos` 等）は **すべて 404 Not Found** となっています。

### 6.1 正規エンドポイント
- **URL**: `GET https://api.feed.nicovideo.jp/v1/activities/followings/video?context=my_timeline`（追加ページング時は `&cursor={nextCursor}` を付与）
- **必須ヘッダー**:
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `Cookie: user_session=...`
- **ページング仕様**:
  - レスポンスの `nextCursor` を次リクエストの `cursor` クエリに渡す（`NicoCloudApiClient.fetchFollowFeed` では `maxPages=4` まで連続取得し、`nextCursor` が空 / 前回と同一 / 取得 0 件で停止して `contentId` で重複排除）。
- **レスポンス構造 (`activities` 配列形式)**:
  ```json
  {
    "activities": [
      {
        "id": "...",
        "activityType": "upload",
        "createdAt": "2024-09-01T12:00:00+09:00",
        "actor": {
          "id": "123456",
          "name": "投稿者ニックネーム",
          "iconUrl": "https://..."
        },
        "content": {
          "id": "sm43000000",
          "title": "動画タイトル",
          "startedAt": "2024-09-01T12:00:00+09:00",
          "video": { "duration": 180 }
        },
        "thumbnailUrl": "https://..."
      }
    ]
  }
  ```
- ⚠️ **データ欠落の補完 (Enrichment) 必須仕様**:
  - アクティビティ形式であるため、レスポンスに `count`（再生数・コメント数・いいね数・マイリス数）が含まれていません。
  - クライアント側で `getVideoDetail(videoId)` を非同期に呼び出し、画面表示時に 4 大指標を自動補完（Enrichment）する必要があります。

---

## 7. 双方向インタラクション API (「いいね！」送信/解除)

⚠️ **最重要知見**:
パスパラメータ形式（`/v1/users/me/likes/videos/{videoId}`）は **存在せず 404 Not Found** となります。正規エンドポイントはクエリパラメータ形式です。

### 7.1 「いいね！」送信 (POST)
- **URL**: `POST https://nvapi.nicovideo.jp/v1/users/me/likes/items?videoId={videoId}`
- **必須ヘッダー**:
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `X-Request-With: https://www.nicovideo.jp`
  - `Origin: https://www.nicovideo.jp`
  - `Referer: https://www.nicovideo.jp/watch/{videoId}`
  - `Cookie: user_session=...`
- **レスポンス (200 OK)**:
  ```json
  {
    "meta": { "status": 200 },
    "data": {
      "thanksMessage": "いいねありがとうございます！次回作は来週金曜予定です！"
    }
  }
  ```
  ※`thanksMessage` は投稿者が設定している場合のみ文字列、未設定時は `null` または空文字。

### 7.2 「いいね！」解除 (DELETE)
- **URL**: `DELETE https://nvapi.nicovideo.jp/v1/users/me/likes/items?videoId={videoId}`
- **必須ヘッダー**: 送信時と同一
- **レスポンス**: `200 OK` (`{"meta": {"status": 200}}`)

---

## 8. ユーザー・シリーズ・レコメンド・検索 API

### 8.1 ログイン中ユーザー情報 & 投稿者プロフィール
- **ログイン中ユーザー情報 (`NicoAuthApiClient.fetchMe`)**:
  - **URL**: `GET https://nvapi.nicovideo.jp/v1/users/me`
  - **必須ヘッダー**: `X-Frontend-Id: 6`, `X-Frontend-Version: 0`, `Cookie: user_session=...`
  - **注意点**: レスポンスは `data.user` 配下に格納される場合と、`data` 直下にフラットに展開される場合の両方があるため、デコード時に `data.user` 優先のフォールバックを持たせる。
- **投稿者プロフィール (`NicoUserApiClient.fetchOwnerProfile`)**:
  - **URL**: `GET https://nvapi.nicovideo.jp/v1/users/{userId}`
  - **取得可能データ**: `nickname`, `icons.large` / `icons.small`, `description` / `strippedDescription`, `isPremium` (`true`/`false`), `registeredVersion` (`"(Re:turn)"` 等), `followeeCount`, `followerCount`, `relationships.sessionUser.isFollowing`, `relationships.isMe`

### 8.2 投稿者の投稿動画・ショート一覧
- **URL**: `GET https://nvapi.nicovideo.jp/v3/users/{userId}/videos?pageSize={pageSize}&page={page}&sortKey={sortKey}&sortOrder={sortOrder}`
- **コンテンツ種別フィルタ**:
  - `selectContentType` 未指定、または `selectContentType=long`: 通常動画のみを返却（ショート動画は含まれない）。
  - `selectContentType=short`: 投稿者のショート動画一覧のみを返却（`ss...` ID、`contentType="short"`、`thumbnail.shortUrl` 付き）。※ `selectContentType=shorts` は HTTP 400。
- **並び替え検証結果（2026-12-14 観測・`5.11` 参照）**:
  - 通常動画（`userId=1582258`, `totalCount=281`, `pageSize=25`）・ショート（`userId=58474000`, `totalCount=18`, `pageSize=10`）の両方で、`registeredAt` / `viewCount` / `commentCount` / `mylistCount` / `likeCount` / `duration` の asc/desc とも 1–2 ページ内とページ境界の整合を確認済み。
  - `sortKey=lastCommentTime` は公式 Web UI の「コメントが新しい順／古い順」（`desc` / `asc`）から送信されることを実測確認済み（通常・ショートとも両方向 `200` で先頭 ID が異なるが、`essential` にコメント時刻フィールドは含まれない。`latestCommentAt` は `400`）。
- **レスポンス**: `data.totalCount` に指定コンテンツ種別の投稿総数が返却され、`data.items[].essential` に動画情報・種別・統計情報 (`count`) が完全に入った状態で返却される。

### 8.3 ユーザーシリーズ一覧 & シリーズ詳細・動画一覧
- **ユーザーのシリーズ一覧 (`NicoUserApiClient.fetchUserSeries`)**:
  - **URL**: `GET https://nvapi.nicovideo.jp/v1/users/{userId}/series`
  - **取得可能データ**: `id`, `title`, `description`, `thumbnailUrl`, `itemsCount`
- **シリーズ詳細 & 収録動画一覧 (`NicoUserApiClient.fetchSeriesDetail` / `fetchSeriesVideos`)**:
  - **URL**: `GET https://nvapi.nicovideo.jp/v1/series/{seriesId}`（明示ページ取得時は `?page={page}&pageSize={pageSize}`）
  - **レスポンス構造（2026-12-14 観測: `seriesId=321570` 107件 / `80913` 178件 / `23191` 15件）**:
    - `data.detail`: シリーズメタ情報 (`id`, `owner`, `title`, `description`, `decoratedDescriptionHtml`, `thumbnailUrl`, `isListed`, `createdAt`, `updatedAt`)。**`detail.itemsCount` は `v1/series/{id}` の JSON には存在しない**（`v1/users/{id}/series` 側のフィールド）。
    - `data.totalCount`: シリーズ総本数。**`data.hasNext` は存在しない**。
    - `data.items[]`: `meta` (`id`, `order`, `createdAt`, `updatedAt`) と `video` (`CloudVideoItemDto` 形式)。削除済み等の欠番がある場合、`23191` では `meta.order` に飛び番（`7 -> 9`）が生じ、`totalCount` と `items.size` はいずれも欠番除外後の件数（`15`）で一致した（※非公開動画を含むシリーズでの `totalCount` 挙動は別途確認対象）。
    - **ページング・並び替え**: `page` / `pageSize` 無指定時に 178 件（100 件超）の一括返却を確認済み。`page=1&pageSize=100` + `page=2&pageSize=100` の結果と一致する。`sortKey` / `sortOrder` は `200 OK` のまま無視され、`meta.order` 昇順で返る。

### 8.4 ユーザー公開マイリスト一覧
- **URL**: `GET https://nvapi.nicovideo.jp/v1/users/{userId}/mylists` (`NicoUserApiClient.fetchUserPublicMylists`)
- **レスポンス構造 (`MylistRootDto`)**: `data.mylists[]` (`id`, `name`, `description`, `isPublic`, `itemsCount`)

### 8.5 フォロー中ユーザー一覧
- **URL**: `GET https://nvapi.nicovideo.jp/v1/users/me/following/users?pageSize={pageSize}&page={page}` (または `/v1/users/{userId}/following/users`)
- **ヘッダー**: `X-Frontend-Id: 6`, `X-Frontend-Version: 0`, `Cookie: user_session=...`
- **実装知見・フォールバック**:
  - 配列キーが `data.items` ではなく `data.users` で返るケースがあるため `data.items.ifEmpty { data.users }` で受ける。
  - アイコン URL は `icons.large` → `icons.small` → `iconUrl` の優先順位、自己紹介文は `strippedDescription` → `description` の優先順位で解決する。

### 8.6 ユーザーフォロー追加 / 解除 API
⚠️ **最重要知見**:
ユーザーのフォロー追加・解除は `nvapi.nicovideo.jp` ではなく **`user-follow-api.nicovideo.jp`** ドメインで処理されます（`nvapi` に POST すると 405 Method Not Allowed または 404 Not Found となります）。

- **フォロー追加 (POST)**:
  - **URL**: `POST https://user-follow-api.nicovideo.jp/v1/user/followees/niconico-users/{userId}.json`
  - **必須ヘッダー**:
    - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
    - `X-Request-With: https://www.nicovideo.jp`
    - `Origin: https://www.nicovideo.jp`
    - `Referer: https://www.nicovideo.jp/`
    - `Cookie: user_session=...`
  - **レスポンス (200 OK)**:
    ```json
    { "meta": { "status": 200 } }
    ```
- **フォロー解除 (DELETE)**:
  - **URL**: `DELETE https://user-follow-api.nicovideo.jp/v1/user/followees/niconico-users/{userId}.json`
  - **必須ヘッダー**: 送信時と同一
  - **レスポンス (200 OK)**:
    ```json
    { "meta": { "status": 200 } }
    ```

### 8.7 ユーザーフォロー状態 判定 API (一括判定)
⚠️ **最重要知見**:
Watch API の `data.owner.viewer.isFollowing` は **常に `false` を返す未実装ダミー値** です。
公式 Web クライアントでも本エンドポイントを叩いて正確なフォロー状況を取得しています。

- **URL**: `GET https://user-follow-api.nicovideo.jp/v1/user/followees/bulk/niconico-users.json?targetIds={userId1},{userId2}`
- ⚠️ **重要ハマりどころ**:
  - クエリパラメータ名は `userIds` ではなく **`targetIds`** である必要があります（`userIds` では対象がヒットせず常に未フォロー判定になります）。
- **必須ヘッダー**:
  - `User-Agent`: 公式互換 UA
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `X-Request-With: https://www.nicovideo.jp`
  - `Origin: https://www.nicovideo.jp`
  - `Referer: https://www.nicovideo.jp/`
  - `Cookie: user_session=...`
- **レスポンス (200 OK)**:
  ```json
  {
    "meta": { "status": 200 },
    "data": {
      "followees": {
        "124354271": {
          "following": true
        }
      }
    }
  }
  ```
- `data.followees["{userId}"].following == true` で判定します。未フォローの場合は `{"following": false}` が返却されます。

### 8.8 フォロワー一覧 API
- **URL**: `GET https://nvapi.nicovideo.jp/v1/users/{userId}/followed-by/users?pageSize={pageSize}&page={page}` (または `/v1/users/me/followed-by/users`)
- **必須ヘッダー**:
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `Cookie: user_session=...`
- **レスポンス構造**: フォロー中一覧（`8.5`）と同一の `data.items[]`（フォールバック `data.users[]`、`icons` / `iconUrl`、`strippedDescription` / `description`、`relationships.sessionUser.isFollowing`）が返却されます。

### 8.9 関連動画 & ホームおすすめ (レコメンド) 取得 API
- **関連動画 URL**: `GET https://nvapi.nicovideo.jp/v1/recommend?recipeId=video_watch_recommendation&videoId={videoId}&site=nicovideo`
  - ヘッダー: `applyNicoHeaders(userSessionCookie)` + `Referer: https://www.nicovideo.jp/watch/{videoId}`（ログイン時は `user_session` Cookie を付与し、未ログイン・無効セッション時はゲスト相当の応答へフォールバック）
- **ホームおすすめ動画 URL**: `GET https://nvapi.nicovideo.jp/v1/recommend?recipeId=video_recommendation_recommend&recipeVersion=1&site=nicovideo&limit=50`
  - ヘッダー: `applyNicoHeaders(userSessionCookie)` + `Referer: https://www.nicovideo.jp/recommendations`
  - ※ `video_recommendation_recommend` は最大 50 件取得でき、ゲスト時は人気推薦、ログイン Cookie (`user_session`) 付与時は視聴履歴ベースのパーソナライズ推薦と `reason.tag`（おすすめ理由タグ）が返却されます（`X-Frontend-Id: 6`, `X-Frontend-Version: 0` 必須）。
- **必須ヘッダー**:
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`, `X-Request-With: https://www.nicovideo.jp`
- **レスポンス構造**:
  - `data.items[]` のうち `contentType == "video"` の要素の `content` に、4大指標（`count.view`, `comment`, `mylist`, `like`）や投稿者情報（`owner.id`, `owner.name`, `owner.iconUrl`）、サムネイル、再生時間がすべて入った完全な動画オブジェクト（`CloudVideoItemDto` 互換）と `reason.tag` が返却されます。

### 8.10 動画基本情報 (Essential) 即時取得 API
- **URL**: `GET https://nvapi.nicovideo.jp/v1/videos?watchIds={watchId}`
- **必須ヘッダー**:
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`, `X-Request-With: https://www.nicovideo.jp`
- **特徴・用途**:
  - スナップショット検索 API (`snapshot.search.nicovideo.jp`) はインデックス更新に数時間のタイムラグがあるため、投稿直後の超新着動画は 0 件で返却されます。
  - 一方、本エンドポイントは**投稿直後の最新動画でも即座（約 170ms）に正確な再生数・コメント・いいね・マイリスト数・投稿者名・アイコン URL** を返却します。
  - スナップショット検索 API で欠落した ID に対するフォールバック補完として活用されます。
- **レスポンス構造**:
  ```json
  {
    "meta": { "status": 200 },
    "data": {
      "items": [
        {
          "watchId": "sm47037798",
          "video": {
            "id": "sm47037798",
            "title": "...",
            "registeredAt": "2026-11-12T21:33:08+09:00",
            "count": { "view": 1, "comment": 0, "mylist": 0, "like": 0 },
            "thumbnail": { "nHdUrl": "...", "listingUrl": "...", "url": "..." },
            "duration": 41,
            "owner": { "id": "145874556", "name": "...", "iconUrl": "..." }
          }
        }
      ]
    }
  }
  ```

### 8.11 ユーザーキーワード検索 API (生放送・コミュニティ共通API)
- **URL**: `GET https://api.cas.nicovideo.jp/v1/search/users?searchWord={keyword}&offset={offset}&limit={limit}`
- **必須ヘッダー**:
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
- **制約・注意点**:
  - **`limit` の上限は `25` 固定**。`26` 以上（旧設定の `30` など）を渡すと `HTTP 400 Bad Request`（`INVALID_PARAMETER / invalid offset`）が返り、ユーザー検索が全滅する。
  - **ページング**: `offset` を `0, 25, 50, ...` と進めることで全件走査できる（`searchWord=a` で `meta.totalCount=29326` に対し `offset=29300` まで `200 OK` を確認。`offset` 自体に目立った上限はない）。HycoHyco では不正 ID 除外前の生件数で `offset` を進め、`nextOffset < meta.totalCount` で続行判定する（`UserSearchPage`）。
  - アイコン `50x50` にはダミー値 `https://example.com` が返る場合があるため、`150x150` を優先しダミー URL は空として扱う。
- **レスポンス構造**:
  ```json
  {
    "meta": { "status": 200, "totalCount": 4267 },
    "data": {
      "users": [
        {
          "id": "3343223",
          "nickname": "40mP",
          "icons": {
            "urls": {
              "150x150": "https://img.nicoprofile.nimg.jp/usericon/334/3343223.jpg?...",
              "50x50": "https://..."
            }
          },
          "description": "プロフィール文",
          "followerCount": 153418,
          "videoCount": 164,
          "liveCount": 191
        }
      ]
    }
  }
  ```
- ⚠️ ユーザーID直接指定（`user/12345` や数字）の場合は `https://nvapi.nicovideo.jp/v1/users/{userId}` を直接参照し、ニックネーム等のキーワード指定の場合は本 API で一括検索します。

---

## 9. 知っておくべきエラーコード & トラブルシューティング

| HTTP コード / エラー | 発生箇所 | 原因 | 解決策 |
| :--- | :--- | :--- | :--- |
| **`406 Not Acceptable`** | Watch API (`v3` / `v3_guest`) | `Accept: application/json` を送信した | `Accept: */*` を送信する |
| **`404 Not Found`** | いいね API | `likes/videos/{id}` を叩いた | `likes/items?videoId={id}` に変更する |
| **`404 Not Found`** | フォロー新着 API | 旧 `follow/videos` を叩いた | 新 `activities/followings/video` を叩く |
| **`405 / 404`** | ユーザーフォロー API | `nvapi.nicovideo.jp` に POST した | `user-follow-api.nicovideo.jp/v1/user/followees/niconico-users/{id}.json` を叩く |
| **`isFollowing: false` 固定** | Watch API (`owner.viewer`) | Watch API の `isFollowing` は未実装ダミー値 | `user-follow-api.nicovideo.jp/v1/user/followees/bulk/niconico-users.json` で判定する |
| **`400 Bad Request`** | スナップショット検索 | `targets` に `contentId` を含めた | `targets` から除外し `q` で検索する |
| **`400 INVALID_PARAMETER`** | Domand HLS 発行 | `Cookie` に `nicosid` がない | Watch API レスポンスヘッダから `nicosid` を引き回す |
| **`400 INVALID_PARAMETER`** | コメント削除 API | `params` でラップした、または `targets` に `id` を渡した | `{ no, operation: "DELETE" }` のフラット JSON を送信する |
| **`400 INVALID_TOKEN`** | コメント投稿 API | リクエストヘッダーに `Cookie: user_session` が欠落していた | ログイン Cookie をヘッダーに付与する |
| **`isFollowing: false` 固定** | フォロー状態 bulk API | パラメータに `userIds` を渡した、またはヘッダー不足 | `?targetIds={userId}` と完全な Origin/Referer/Cookie を送信する |
| **`400 INVALID_PARAMETER`** | ユーザー検索 API | `limit` に `26` 以上（例: `30`）を指定した | `limit <= 25`（`USER_SEARCH_MAX_LIMIT = 25`）と `offset >= 0` を指定する |
| **`400 Bad Request`** | 投稿ショート動画一覧 (`v3/users/{id}/videos`) | `selectContentType=shorts`（複数形）を指定した | 単数形 `selectContentType=short` を指定する |
| **サムネイル空表示** | `CloudVideoItemDto` 系全般 | サムネイル URL に `null` ではなく空文字 `""` が返却される | `isNotBlank()` 判定で `largeUrl -> middleUrl -> url -> shortUrl -> short` 順に解決する |
| **制限動画エラー** | Watch API | `reasonCode == "HARMFUL_VIDEO"` | ゲスト再生不可。`user_session` 付きの `v3` で再リクエストして昇格 |

---

## 10. アカウント各種クラウド履歴 API (視聴・いいね！・ニコられた・ニコった)

### 10.1 クラウド視聴履歴 (v2)
- **取得**: `GET https://nvapi.nicovideo.jp/v2/users/me/watch/history?limit={limit}&cursor={cursor}`
  - ※ `selectContentType=long|short` を任意指定可能。レスポンスは `data.nextCursor`（カーソルページング）と `data.items[]` (`itemId`, `viewedAt`, `video` 内に `playbackPosition` 秒)。
- **削除**: `DELETE https://nvapi.nicovideo.jp/v2/users/me/watch/history?target={target}`
  - ※ `X-Request-With: https://www.nicovideo.jp` 必須。個別削除は `target={videoId}`、全削除は `target=all` (ショートは `target=shortAll`)。
  - ⚠️ **M68-3b/F3 個別削除安全ガード**: 一括選択削除経路（`CloudLibraryRepositoryImpl.deleteCloudWatchHistoryVideo`）では、空文字・空白または大文字小文字を問わない `"all"` を受信した場合に意図しない全履歴消去を防ぐため、HTTP 送信前に `IllegalArgumentException` で即時拒否する。

### 10.2 いいね！履歴
- **取得**: `GET https://nvapi.nicovideo.jp/v1/users/me/likes?page={page}&pageSize={pageSize}`
  - ※ ⚠️ パスは `/like/history`（404）ではなく `/v1/users/me/likes`。
  - レスポンス: `data.summary.hasNext`、`data.items[]` (`likedAt`, `thanksMessage`, `video`)。

### 10.3 ニコられた / ニコった履歴
- **ニコられた取得**: `GET https://nvapi.nicovideo.jp/v1/users/me/nicoru/receive?limit=100&cursor={cursor}&byVideoOwner={bool}`（`byVideoOwner=true` で投稿動画コメントへのニコられ等に絞り込み。`Referer: https://www.nicovideo.jp/my/nicoru/passive`）
- **ニコられた合計数**: `GET https://nvapi.nicovideo.jp/v1/users/me/nicoru/receive/count` (`data.count`)
- **ニコった取得**: `GET https://nvapi.nicovideo.jp/v1/users/me/nicoru/send?limit=100&cursor={cursor}`（`Referer: https://www.nicovideo.jp/my/nicoru/active`）
- **ニコる解除**: `DELETE https://nvapi.nicovideo.jp/v1/users/me/nicoru/send/{nicoruId}`（`Referer: https://www.nicovideo.jp/my/nicoru/active` / セクション `3.4` 参照）
- ⚠️ **最重要知見**:
  - ページネーションキーは `nextCursor` ではなく **`data.next`**。その値を次回リクエストの `cursor={cursor}` にそのまま渡す。
  - コメント本文は **`commentBody`**、再生位置 **`commentVpos` は 10ms 単位**（ミリ秒換算は `commentVpos * 10L`）。
  - ニコる件数は「ニコられた」が **`count`**、「ニコった」が **`totalCount`**。
  - **削除用 ID の分離 (`deletableNicoruId`)**: 「ニコった履歴」レスポンスに `id` が含まれない（空文字の）場合、`NicoruHistoryItemDto.toDomain()` はリスト key 用の合成 `id` と削除 API 用の `deletableNicoruId = null` を分離し、`DELETE .../nicoru/send/{nicoruId}` への合成 ID 誤送信を防止する。

### 10.4 クラウド一括削除・解除エラーハンドリング知見 (M68-3b / M68-F3)
- **HTTP 404 の扱い**: 一括削除中の `404 Not Found` は他端末等で既に削除済みの可能性があるが、クライアント独断で「成功確定」とせず `unknown`（未確定）に分類し、一括処理完了後のサーバー再取得で最新状態を確定する。
- **HTTP 429 レート制限**: `NicoApiCommon` で応答ヘッダの `Retry-After`（数値秒）を抽出して `NicoApiException` に保持し、一括削除中に 429 を受けた場合は後続送信を中止するとともに該当スコープへ `cloudRateLimitUntilMs` クールダウンを設定して自動追加ページングを抑止する（時間経過または手動リフレッシュで解除）。
- **中断保護**: `401 Unauthorized`・`403 Forbidden` は即座に中断、一過性 `5xx`・通信例外は連続エラー上限で打ち切り、`CancellationException` は握りつぶさず再送出する。

---

## 11. ニコニコショート (Niconico Shorts) API

### 11.1 Watch API 上のショート固有フィールド & ピン留め動画
- **URL**: `GET https://www.nicovideo.jp/api/watch/v3(_guest)/{ssVideoId}?actionTrackId=...`
- 通常の `smXXXX` と同じ `v3` / `v3_guest`、Domand HLS アクセス権、および `nvcomment` で再生・コメント取得可能。
- **`data.video.contentType`**: `"short"`（通常動画は `"long"`）
- **`data.media.domand.videos[]`**: `width`・`height` により縦長解像度（例: `720×1280`）を判別。
- **`data.baseVideo`**: ピン留め動画（元動画・本編動画）情報。
  ```json
  "baseVideo": {
    "baseVideoId": "sm46540519",
    "contentType": "long",
    "title": "本編タイトル",
    "thumbnail": { "url": "...", "middleUrl": "...", "largeUrl": "...", "short": null }
  }
  ```
  - ⚠️ **最重要知見**: 通常動画 (`long`) およびピン留め動画が未設定のショート動画では、`"baseVideo": {"baseVideoId": null, "contentType": null, "title": null, "thumbnail": null}` として各フィールドに明示的 `null` が返る。DTO を Nullable (`String? = null`) にし、`Json { coerceInputValues = true }` を指定しないと全動画のデコードに失敗する。

### 11.2 おすすめショート動画フィード取得
- **URL**: `GET https://nvapi.nicovideo.jp/v1/recommend?recipeId=video_short_watch_recommendation&recipeVersion=1&site=nicovideo&limit=20`
- **必須ヘッダー**: `Accept: application/json;charset=utf-8`, `X-Frontend-Id: 6`, `X-Frontend-Version: 0`, `X-Request-With: https://www.nicovideo.jp`
- **レスポンス**: `data.recommendId` および `data.items[]`（各要素の `content` に `id: "ss..."`, `contentType: "short"`, `title`, `duration`, `count`, `thumbnail.shortUrl` (9:16), `owner` が格納）。

### 11.3 連続再生用ショートプレイリスト取得
- **URL**: `GET https://nvapi.nicovideo.jp/v1/playlist/recipe-id?recipeId=video_short_watch_recommendation&recipeVersion=1&site=nicovideo&videoId={videoId}&currentVideoId={videoId}`
- **必須ヘッダー**: 同上（および任意で `Referer: https://www.nicovideo.jp/shorts/{videoId}`）
- **レスポンス**: `data.items[].watchId` および `data.items[].content`（連続視聴キュー）。

### 11.4 ショート動画キーワード / タグ検索
- **URL**: `GET https://nvapi.nicovideo.jp/v2/search/video?keyword={kw}&sortKey={sortKey}&sortOrder={sortOrder}&pageSize={pageSize}&page={page}&selectContentType=short`
  - タグ検索時は `keyword` ではなく `tag={tag}` を指定（`keyword` / `tag` / `lockTag` のいずれか1つは必須、`400 INVALID_PARAMETER` 注意）。

---

## 12. 動画タグ (Tags) 取得・追加・削除・ロック API

### 12.1 タグ一覧 & 編集可否取得 (`watch/v3` / `v3_guest`)
- Watch API の `data.tag` に格納：
  - `items[]`: `name`, `isCategory`, `isCategoryCandidate`, `isNicodicArticleExists`, `isLocked`
  - `hasR18Tag`: Boolean
  - `edit`: `{ isEditable, uneditableReason, editKey }`
- `data.video.viewer.isOwner` はログイン中の視聴者が投稿者本人かを示す。`VideoDetail.isOwner` へ変換し、`viewer` が省略された場合は `false` とする。
- ⚠️ **最重要知見（大百科「百」バッジ判定）**:
  - Watch API (`v3` / `v3_guest`) が返す `isNicodicArticleExists` は仕様変更以降 **常に `false` 固定** のダミー値となっており、Watch v4 ではフィールド自体が廃止されている。
  - 「百」バッジの有無・正規化URL・記事要約は `GET https://api.dic.nicovideo.jp/v1/articles/article/{URLEncodedTag}`（`Accept: application/json`、HTTP 200 で記事あり / HTTP 404 で記事なし）へ並列（`NicoDicApiClient`: `Semaphore(6)` 最大 6 並列 + LRU キャッシュ最大 1000 件）で照会して補完する。
  - URL エンコード時は `URLEncoder.encode(tag, "UTF-8")` の半角スペース `+` を **`%20`** に置換すること（`+` のままでは記事名と一致せず 404 となる）。
- ニコニコ大百科記事 URL: `https://dic.nicovideo.jp/a/{URLエンコード済みタグ名}`（`api.dic.nicovideo.jp` から返る `url` を優先使用）

### 12.2 タグ追加・削除・ロック (`nvapi`)
- **追加**: `POST https://nvapi.nicovideo.jp/v2/videos/{watchId}/tags?tag={tagName}`
- **削除**: `DELETE https://nvapi.nicovideo.jp/v2/videos/{watchId}/tags?tag={tagName}`
- **ロック・解除** `PUT https://nvapi.nicovideo.jp/v2/videos/{watchId}/tags/lock?tag={tagName}&isLocked={true|false}`。ボディは空で、`isLocked=true` がロック、`isLocked=false` が解除。
- 公式視聴ページの 2026-12-09 の実装調査では、watch v4 の `data.video.isOwnedByViewer` が `true` の場合にロック・解除を許可する。本アプリは watch v3 の `data.video.viewer.isOwner` とタグ編集可否を使う。
- ロック済みのタグを削除すると `TAG_LOCKED` が返る。一括削除では最新の一覧でロック中の対象をスキップし、件数を表示する。
- **必須ヘッダー**:
  - `Accept: application/json;charset=utf-8`
  - `X-Tag-Edit-Key: {editKey}`（`watch/v3` の `data.tag.edit.editKey`）
  - `X-Request-With: https://www.nicovideo.jp`
  - `Origin: https://www.nicovideo.jp`
  - `Referer: https://www.nicovideo.jp/watch/{watchId}`
  - `X-Frontend-Id: 6`, `X-Frontend-Version: 0`
  - `Cookie: user_session=...`

- **レスポンス & エラー知見**:
  - 正常時は `data.tags[]`（フォールバックは `data.items[]`）に変更後の最新タグ一覧が返る。最後のタグを削除した場合は空配列を受け付ける。
  - `KEY_EXPIRED` が返った操作は `watch/v3` を `forceRefresh` で再取得し、新しい `editKey` で 1 回再試行する。一括編集の残りの操作にも更新済みキーを使う。
  - 主なエラーは `TAG_TOO_LONG`、`TAG_RESERVED`、`TAG_ALREADY_REGISTERED`、`TAG_LIMIT_EXCEEDED`、`TAG_LOCKED`、`INVALID_PARAMETER`、`FORBIDDEN`、`UNAUTHORIZED`、`NEED_LOGIN`、`MAINTENANCE`、`TAG_LOCK_LIMIT_EXCEEDED`。アプリは日本語のエラーに変換する。
  - 編集シートでは対象の操作を 1 件ずつ送信する。途中で失敗した場合は送信を止め、最後に成功したタグ一覧と成功件数を保持する。

---

## 13. コンテンツツリー (親作品・子作品 / ニコニ・コモンズ) API

認証不要で取得可能（公開コンテンツの親子関係一覧）。

### 13.1 親作品・子作品 一括プレビュー取得
- **GET** `https://public-api.commons.nicovideo.jp/v1/tree/{videoId}/relatives`
- **必須ヘッダー**: `User-Agent`, `Accept: application/json`
- **クエリパラメータ**: `with_meta=1`, `_limit={limit}` (`1..50`), `_sort=-id`
- **レスポンス構造**: `meta.status`, `data.parents: { total, contents[] }`, `data.children: { total, contents[] }`

### 13.2 親作品／子作品 個別ページング取得
- **親作品**: `GET https://public-api.commons.nicovideo.jp/v1/tree/{videoId}/relatives/parents?with_meta=1&_limit=20&_offset={offset}&_sort=-id`
- **子作品**: `GET https://public-api.commons.nicovideo.jp/v1/tree/{videoId}/relatives/children?with_meta=1&_limit=20&_offset={offset}&_sort=-id`
- **レスポンス構造 & 要素フィールド (`CommonsTreeItemDto`)**: `meta.status`, `data.parents` または `data.children` (`{ total, contents[] }`)。各要素は `id`, `globalId`, `contentKind` (`video` / `commons` / `seiga` / `live` 等), `visibleStatus` (`"visible"` または空文字 `""` を表示対象 `isVisible` として扱う), `title`, `thumbnailURL`, `watchURL`, `treeURL`, `logoURL`, `userId`。
