# M64-7 通信・認証・バックアップの多層防御

## 責務と概要

オフライン保存・コメント取得・権限付き APK 転送・認証・バックアップ復元の各入力境界を補強する。作業ブランチは `wip/m64-7-security-hardening`。対象は監査の `SEC-01`、`SEC-02` の特権側サイズ上限、`SEC-03`、`SEC-05`、`SEC-06`。`SEC-08`、`SEC-11`、マニフェスト、ビルド設定、デザインシステムは別バッチの対象とする。

## ステップと関連ファイル

### 1. 配信・コメントの URL と応答サイズ（SEC-01）

- `data/api/NicoTrustedUrls.kt` はパース済み URL を確認し、ユーザー情報を含まない既定ポートの HTTPS のみを許可する。ホストは `nicovideo.jp`、`dmc.nico`、`nimg.jp` との完全一致またはドット境界のサブドメインを条件とする。Watch の `www.nicovideo.jp`、アクセス権の `nvapi.nicovideo.jp`、コメントの `public.nvcomment.nicovideo.jp` を含む。配信先は API 応答で決まり、公開事例の `delivery.domand.nicovideo.jp`、`asset.domand.nicovideo.jp`、`dcdn.cdn.nimg.jp` はいずれも許可範囲に入る。 [Domand 配信先の観測例](https://golabo.net/nicovideo_server_change/) [取得ログの例](https://github.com/yt-dlp/yt-dlp/issues/16973)
- `data/download/OfflineDownloader.kt` は `OfflineDownloadHttp.kt` を経由して、マスター・映像・音声の各プレイリストと、解決後の初期化セグメント・メディアセグメント・AES 鍵・サムネイルの URL を送信前に検証する。保存専用の OkHttp 派生クライアントで転送応答を拒否する。主ストリームの失敗は既存の後始末へ伝播し、コメント・サムネイルの失敗時は既存の空値へフォールバックする。
- `data/api/BoundedResponseBody.kt` は申告長と実読み出しバイト数を検査し、長さが不明な場合にも適用する。上限はプレイリスト 2 MiB、コメント 16 MiB、サムネイル 8 MiB、初期化・メディアセグメント各 64 MiB とする。AES-128 鍵は実データが 16 バイトの場合に受理する。
- `data/api/NicoCommentApiClient.kt` は `server` の検証後に `/v1/threads` を組み立て、Cookie とスレッドキーを送信する。コメント専用の設定でリダイレクトを無効化し、応答を上限内で読み取って UTF-8 JSON をデコードする。既存と同じ未知フィールドの無視と既定値への調整を適用する。最新コメントと日時指定の送信形式は共通。

### 2. 特権 APK 転送と認証データの管理（SEC-02 / SEC-03 / SEC-05）

- `data/update/ShizukuInstallUserService.kt` は `pm install-create` の前に APK サイズを 1 バイト以上 200 MiB 以下に制限する。取得可能な実ファイル長と申告長を照合し、転送時も申告長との完全一致を要求する。中断したセッションは既存の終了処理で破棄する。
- `ui/settings/NicoWebLoginView.kt` と `NicoWebLoginNavigation.kt` は、トップレベルをニコニコと外部 ID の認証ホスト（Google、Apple、X/Twitter、LINE、Yahoo! JAPAN、Facebook、Nintendo、PlayStation Network）の HTTPS に限定する。フレーム内の HTTPS リソースと限定した内部 URL は、reCAPTCHA と OAuth に必要なため許可する。混在コンテンツを無効化し、`shouldOverrideUrlLoading`、初回リクエストの `shouldInterceptRequest`、`onPageStarted` を併用する。初回リクエストと転送後の遷移で WebView が通知するイベントが異なる。セッション抽出はニコニコ公式オリジンで行う。終了時に Cookie、キャッシュ、フォームデータ、Web Storage を消去し WebView を破棄する。 [Android の WebViewClient 仕様](https://developer.android.com/reference/android/webkit/WebViewClient)
- `res/xml/backup_rules.xml` と `res/xml/data_extraction_rules.xml` は `hycohyco_library.db` とその関連ファイル、一般設定 DataStore、`app_webview` を除外する。従来のバックアップ、クラウドバックアップ、端末間転送に適用する。キャッシュは Android が既定で除外する。 [Android の Auto Backup 仕様](https://developer.android.com/identity/data/autobackup)
- `data/local/AuthStoreMigration.kt` で暗号化保存の確定後に旧認証 5 キーを削除する。削除例外を DataStore に返し、次のアクセスで後始末を再実行する。移行済みマーカーは旧セッションの再取り込み防止に使う。ログアウト後に残った旧 Cookie からセッションを復活させない。 [DataMigration の再試行仕様](https://developer.android.com/reference/androidx/datastore/core/DataMigration)

### 3. JSON 復元時の入力検証（SEC-06）

- `data/backup/BackupImportValidation.kt` で、NG 正規表現を 200 文字以内に制限し、反復の入れ子・グループ全体の選択肢の反復・後方参照・先読みなどを除く。無制限の反復は 1 個まで、明示的な反復回数は 200 以下、有限の反復候補数の積は 128 以下とする。構文エラーや制限を超えるパターンは個別にスキップする。
- `domain/util/NicoVideoId.kt` でオフライン保存と同じ英数字・アンダースコア・ハイフンの 1〜32 文字を許可する。不正な ID の項目は除外する。不正なサムネイル URL は空にして動画項目を保持する。空またはユーザー情報を含まない HTTPS URL を許可する。
- `data/backup/BackupManager.kt` は既存の JSON 入力サイズ・件数・形式バージョンの検証に続き、設定・SQLite へ書き込む前にライブラリ項目と NG 正規表現を検証する。既存のバージョン 1 形式と空のサムネイルを受け入れる。視聴履歴の復元件数は検証を通過した項目を集計する。

### 4. 回帰検証と記録

- `app/src/test` に URL ホスト境界と応答長のテストを追加し、APK サイズ、ログイン遷移ポリシー、認証移行失敗後の再試行、NG 正規表現とライブラリ項目の復元を回帰検証する。既存テストに適切な場所があれば追加先として使用する。
- 関連する `EGM.md` と本書を実装に合わせて更新する。作業の区切りで検証し、日本語の Conventional Commits 形式でコミットする。
- Windows PowerShell 5.1 で `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:compileDebugAndroidTestKotlin --console=plain`、`python .github/scripts/check_designsystem_quarantine.py`、`app/src` 全体の Kotlin 300 行検査を行う。

## 検証結果

- Windows PowerShell 5.1.26100.10248 で Gradle の 4 タスクが成功した。単体テストは 193 件、失敗・エラー・スキップは 0 件。認証移行の単体テストでは Windows JVM 上のファイル置換に依存しないよう旧側をメモリで実行し、暗号化先の永続化は実ファイルで確認した。
- デザインシステム隔離は Stage 4 で違反 0 件。`app/src` の Kotlin 413 ファイルで 300 行超過は 0 件。

## 実機確認が必要な事項

- 通常ログイン・reCAPTCHA・2FA と、各外部 ID プロバイダーから公式ページへの復帰。追加ホストや必要リソースは実機で確認する。Google の OAuth 認可エンドポイントは埋め込み WebView の利用を制限しており、ホストを許可してもプロバイダー側の制限が適用される。 [Google の OAuth 2.0 ポリシー](https://developers.google.com/identity/protocols/oauth2/policies)
- ゲスト・ログイン状態での保存、複数画質と音声、暗号化されたセグメント、最新・過去コメントを確認する。Domand の実配信ホスト、第三者 CDN の有無、応答サイズ、正規のリダイレクト有無は実配信で確認する。
