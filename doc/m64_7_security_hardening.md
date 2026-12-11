# M64-7 通信・認証・バックアップの多層防御

## 責務と概要

オフライン保存・コメント取得・権限付き APK 転送・認証・バックアップ復元の各入力境界を補強する。作業ブランチは `wip/m64-7-security-hardening`。対象は監査の `SEC-01`、`SEC-02` の特権側サイズ上限、`SEC-03`、`SEC-05`、`SEC-06`。`SEC-08`、`SEC-11`、マニフェスト、ビルド設定、デザインシステムは別バッチの対象とする。

## ステップと変更予定ファイル

### 1. 配信・コメントの URL と応答サイズ（SEC-01）

- `data/api/NicoTrustedUrls.kt` を追加する。パース済み URL の HTTPS・ユーザー情報の有無・ホストを検証し、`nicovideo.jp`、`dmc.nico`、`nimg.jp` の完全一致またはドット境界のサブドメインを許可する。既存の Watch は `www.nicovideo.jp`、Domand アクセス権発行は `nvapi.nicovideo.jp`、代表的なコメントサーバーは `public.nvcomment.nicovideo.jp`。HLS 配信先は Watch / Domand 応答で決まり、ソース上に固定配信ホスト一覧はない。
- `data/download/OfflineDownloader.kt` は専用の OkHttp 派生クライアントを使用する。マスター・映像・音声の各プレイリストと、解決後の初期化セグメント・メディアセグメント・AES 鍵・サムネイルの各 URL を送信前に検証する。リダイレクトの自動追従を無効化する。正規の配信に追従が必要な場合は、同じ許可規則で各遷移先を検証し、回数を制限する。
- `data/api/BoundedResponseBody.kt` を追加し、申告長と実読み出しバイト数を検証する。上限案はプレイリスト 2 MiB、コメント 16 MiB、サムネイル 8 MiB、セグメント 64 MiB、AES-128 鍵は 16 バイト固定。長さ不明の応答も上限を適用し、既存のキャンセル伝播と不完全ファイルの後始末を維持する。
- `data/api/NicoCommentApiClient.kt` は `server` を検証してから `/v1/threads` を組み立て、Cookie とスレッドキーを送信する。コメント専用の設定でリダイレクトを無効化し、上限内の応答を既存の JSON 設定に従ってデコードする。最新コメントと日時指定のリクエスト形式は共通とする。

### 2. 特権 APK 転送と認証データの管理（SEC-02 / SEC-03 / SEC-05）

- `data/update/ShizukuInstallUserService.kt` は `pm install-create` の前に APK サイズを `1..200 MiB` に制限する。申告長や取得可能な実ファイル長を照合し、転送時も申告長を超えたデータを拒否する。不完全なセッションは既存の終了処理で破棄する。
- `ui/settings/NicoWebLoginView.kt` と新規 `NicoWebLoginNavigation.kt` で HTTPS 遷移ポリシーと WebView のライフサイクルを扱う。トップレベルはニコニコと外部連携に必要な Google、Apple、X/Twitter、LINE の認証ホストを許可する。reCAPTCHA や OAuth が必要とする HTTPS のサブリソースを考慮し、平文 HTTP と非 Web スキームを遮断する。`shouldOverrideUrlLoading` が呼ばれない POST を考慮して、初回リクエストの検査とページ開始時の検査を併用する。セッションの抽出は既存のニコニコ公式オリジンに限る。終了時に Cookie・キャッシュ・フォームデータ・Web Storage を消去して WebView を破棄する。 [Android の WebViewClient 仕様](https://developer.android.com/reference/android/webkit/WebViewClient)
- `res/xml/backup_rules.xml` と `res/xml/data_extraction_rules.xml` で `hycohyco_library.db`、一般設定 DataStore、`app_webview` を除外する。従来のバックアップ、クラウドバックアップ、端末間転送に適用する。 [Android の Auto Backup 仕様](https://developer.android.com/identity/data/autobackup)
- `data/local/AuthStoreMigration.kt` で暗号化保存の確定後に旧認証 5 キーを削除する。削除例外を DataStore に返し、次のアクセスで後始末を再実行する。移行済みマーカーは旧セッションの再取り込み防止に使う。ログアウト後に残った旧 Cookie からセッションを復活させない。 [DataMigration の再試行仕様](https://developer.android.com/reference/androidx/datastore/core/DataMigration)

### 3. JSON 復元時の入力検証（SEC-06）

- `data/backup/BackupImportValidation.kt` に正規表現・動画 ID・サムネイル URL の検証を置く。復元時の NG 正規表現は 200 文字以内とし、ネストした反復や曖昧な選択肢の反復など、明らかな高負荷構造を除いた上でコンパイルする。構文エラーと危険なパターンは個別にスキップする。動画 ID は既存のオフライン保存と同じ英数字・アンダースコア・ハイフンの 1〜32 文字を許可し、不正な ID の項目は除外する。サムネイルは空値または適切な HTTPS URL を許可し、不正な URL は空にして動画項目を保持する。
- `data/backup/BackupManager.kt` は既存の JSON 入力サイズ・件数・形式バージョン検証に続けて、設定・SQLite へ反映する前に復元対象を整える。既存のバージョン 1 形式と空のサムネイルを受け入れ、復元件数は実際に反映する項目で集計する。

### 4. 回帰検証と記録

- `app/src/test` に URL ホスト境界と応答長のテストを追加し、APK サイズ、ログイン遷移ポリシー、認証移行失敗後の再試行、NG 正規表現とライブラリ項目の復元を回帰検証する。既存テストに適切な場所があれば追加先として使用する。
- 関連する `EGM.md` と本書を実装に合わせて更新する。作業の区切りで検証し、日本語の Conventional Commits 形式でコミットする。
- Windows PowerShell 5.1 で `.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:compileDebugAndroidTestKotlin --console=plain`、`python .github/scripts/check_designsystem_quarantine.py`、`app/src` 全体の Kotlin 300 行検査を行う。

## 実機確認が必要な事項

- 通常ログイン・reCAPTCHA・2FA と、各外部 ID プロバイダーから公式ページへの復帰。WebView 上で利用できる認証方式、プロバイダーが使用する追加ホスト、遷移時に必要なリソースは実機で確認する。
- ゲスト・ログイン状態での保存、複数画質と音声、暗号化されたセグメント、最新・過去コメントを確認する。Domand の実配信ホスト、第三者 CDN の有無、応答サイズ、正規のリダイレクト有無は実配信で確認する。
