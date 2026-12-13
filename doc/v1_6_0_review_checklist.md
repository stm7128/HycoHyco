# HycoHyco v1.6.0 レビュー確認票

[リリース内容](releases/v1.6.0.md) ｜ [全体設計](00_overview.md) ｜ [設計上の契約](../EGM.md)

セキュリティ、UX、コード品質の 18 観点を確認するための手順と判定基準。各行は確認項目であり、調査結果は別に記録する。利用者による端末確認と開発環境での検証結果を分ける。

## 0. 開発環境での検証

対象コミット、作業差分、JDK・SDK、実行したコマンド、結果、未実行の理由を記録する。

| 検証 | 手順 | 判定すること |
| --- | --- | --- |
| 構成 | `android describe` と `app/build.gradle.kts` を照合 | モジュール、Debug・Release の出力と署名の前提 |
| CI 相当 | `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:compileDebugAndroidTestKotlin --no-configuration-cache --max-workers=2` | 単体テスト、Lint、両ビルド、端末テストのコンパイルを個別に記録。Windows では `.\gradlew.bat` を使用 |
| 規約 | `python -m unittest discover -s .github/scripts -p "test_*.py" -v` と `python .github/scripts/check_designsystem_quarantine.py` | 検査自体のテストとデザインシステムの隔離結果を区別 |
| ファイル構成 | [CI](../.github/workflows/android-ci.yml) と同じ行数集計を本体に適用し、テストも別集計 | 300 行超過、責務の重複、分割によって追いにくくなった処理 |

## 1. セキュリティとプライバシー

認証情報、視聴・検索履歴、保存動画、更新 APK を対象に「入力元 → 検証 → 利用先 → 保存・共有 → 消去」を図示する。各境界で誰が何を渡せるか、拒否・失敗時に何が残るかを追う。報告には実際の Cookie、個人情報、署名情報、認証付き URL を残さない。

以下の Kotlin 名は `app/src/main/java/com/github/stm7128/hycohyco/` 配下の確認起点。呼び出し元・先と例外処理を含めて読む。

| ID | 起点と責務 | 確認する条件と期待結果 |
| --- | --- | --- |
| S1 | `NicoWebLoginView`、`NicoWebLoginNavigation`、`AuthSessionCipher`、`AuthStoreMigration`、`AuthRepositoryImpl` | ログイン専用 WebView、外部 ID からの復帰、セッション抽出直後の破棄、中断時の Cookie 消去を追う。移行失敗・ログアウト・再起動で旧認証が復活せず、別アカウントに表示が残らないか確認 |
| S2 | `HycoHttpClientProvider`、`NicoTrustedUrls`、`NicoCommentApiClient`、`OfflineDownloadHttp`、`BoundedResponseBody`、`HycoAsyncImage` | Watch 応答から配信・コメント・画像取得まで、接続先、転送時の認証情報、読込上限、タイムアウトを経路別に比較。通信失敗時のログや `IssueFeedbackHelper` の出力に機密が含まれないか確認 |
| S3 | `AndroidManifest.xml`、`MainActivity`、`NicoUrlParser`、`ExternalWebLink`、`HycoPlaybackService`、`PipRemoteActions`、`HycoPlayerWidgetReceiver` | マージ後の公開設定と目的を対応付ける。共有・リンク受信、再生コマンド、通知・PiP・ウィジェットで許される操作、権限、古い操作の扱いを確認。公開設定単独で問題と断定しない |
| S4 | `BackupManager`、`BackupImportValidation`、`OfflineDownloader`、`res/xml/backup_rules.xml`、`data_extraction_rules.xml` | 自動バックアップ、端末移行、手動 JSON の対象を比較。認証情報の除外、履歴の扱い、形式・容量・ID・NG 条件の検証、保存先、復元失敗時の既存データ保全を確認 |
| S5 | `AppUpdateController`、`ApkPackageVerifier`、`IntentApkInstaller`、`PrivilegedApkInstaller`、`ShizukuInstallUserService`、`file_paths.xml` | 更新取得から通常・権限付きインストールまで、パッケージ名・署名・版・サイズの照合、URI 権限、利用者の選択、拒否・中断時の終了と一時ファイルの扱いを比較 |
| S6 | `gradle/libs.versions.toml`、Gradle Wrapper、`app/build.gradle.kts`、`.github/workflows/` | 依存元・固定版・既知の注意事項の該当条件、CI 権限、タグとビルド対象の一致、秘密情報の扱い、公開 APK の対応を確認。外部の仕様・勧告を根拠にする場合は一次資料と確認日を記載 |

**成果物**　データの流れ、公開機能と権限の一覧、S1〜S6 の判定。既存の `AuthPreferencesSecurityTest`、`NicoTrustedUrlsTest`、`BackupImportValidationTest`、`ApkUpdateVerificationTest` 等がどの条件を保証するかを対応付ける。

## 2. UX とアクセシビリティ

各操作を「開始状態 → 操作 → 途中表示 → 成功／失敗 → 戻る・再試行 → 保持される状態」の順に記録する。共通部品と画面側の両方を読み、HyperOS と Material You の機能差を確認する。テーマ固有の挙動はローカルの `docs/miuix/`、`docs/material3/` と `android docs search`・`android docs fetch` で照合する。

| ID | 導線と起点 | 確認する操作と期待結果 |
| --- | --- | --- |
| U1 | 初回設定・認証・ホーム・検索（`ThemeSetupScreen`、`HomeScreen`、`SearchViewModel`） | ゲスト開始、ログイン中断、絞り込み、空結果、追加読込失敗、外部リンクからの復帰。待機・空・失敗を区別でき、検索語・条件・一覧位置を意図せず失わない |
| U2 | 通常再生・全画面・小窓・ショート（`PlayerPredictiveBack`、`FloatingMiniPlayer`、`ShortsPagerScreen`） | 戻る操作の確定と中断、回転、キーボード表示、シークと縦スワイプ、画質変更、再生失敗。映像と音声の対象が一致し、閉じる操作や再試行に到達できる |
| U3 | PiP・通知・ウィジェット（`PipHelper`、`PipRemoteActions`、`HycoPlayerWidgetActions`） | 再生／停止と前後 10 秒の操作後、各表示が同じ動画・状態を示す。サービス再接続時やプロセス終了後に誤った再生表示が残らず、アプリへ戻れる |
| U4 | 連続再生（`MainShellPlaybackActions`、`UserDetailSheet`、`PlaybackQueueBuilder`、`PlayerPlaybackTransitions`） | シリーズ・公式マイリスト・あとで見る・ユーザー詳細の全入口で表示順と開始位置を照合。手動追加、単発への切替、再試行、単曲リピート中の終了タイマーを組み合わせ、次に何が起きるか説明できる |
| U5 | コメント・タグ・ライブラリ（`CommentInputSheet`、`VideoTagEditSheet`、`LibraryScreen`） | 未認証、送信失敗、連打、削除中断、並べ替えで結果が分かる。ローカルと公式の操作対象、削除範囲、確認・取消、失敗後の入力や選択の保持を確認 |
| U6 | 保存・復元・更新（`BatchDownloadSheet`、`DownloadViews`、`SettingsBackupSection`、`AppUpdateSheet`） | 圏外、容量不足、一部失敗、権限拒否、中断から復帰できる。成功件数と残件、再開・再試行の違い、既存データへの影響が明確である |

**横断条件**　全導線を両テーマで追い、明暗・AMOLED、文字拡大、TalkBack の読み上げ名と順序、色以外の状態表示、タップ領域、シートとシステム領域の重なりを確認する。狭い縦画面と横画面・大画面の 2 ペインを比較する。静的に判断できない見え方や操作感は実機確認に分ける。

**利用者向け確認票**　端末・OS・テーマ・初期状態・手順・期待結果・実測欄を用意する。優先する組み合わせは次の通り。用意できない環境は未確認として残す。

1. Android 17／HyperOS 4 で通常再生 → PiP で一時停止 → ウィジェットで再開 → 通常画面へ復帰。アイコン、音声、再生位置の一致を確認する。
2. Material You の横画面・文字拡大で検索 → 動画 → コメント入力 → 戻る。キーボード、シート、一覧が閉じる順序と入力欄の見切れを確認する。
3. 並べ替えた一覧の途中から再生 → 単曲リピートと「この動画の終了時」を設定 → 動画終端。次の動画にも次の周回にも進まず停止することを確認する。
4. 保存済み動画を圏外で開く → シーク → コメント表示 → 一覧へ戻る。オンラインのみの操作とオフライン再生を区別できるか確認する。

## 3. コード品質と保守性

| ID | 起点と責務 | 検証方法と判定基準 |
| --- | --- | --- |
| Q1 | `domain/`、`data/`、`player/`、`ui/`、`di/` | import と Koin の生成・解放経路を追い、依存方向、純粋 Kotlin、状態の所有者、共通部品と機能固有処理の分離を照合。Glance の境界、禁止 API、定数化、日本語規約、文書と契約のずれを確認 |
| Q2 | `PlayerViewModel`、`ShortsViewModel`、`WatchDataCache`、`HycoWidgetUpdater` | 連続選択・キャンセル・応答順逆転・再起動を時系列に並べる。旧結果の上書き、二重実行、キャンセルの握り潰し、購読や Job の残留がないか確認 |
| Q3 | `NicoPlaybackManager`、`PlaybackSnapshotStore`、`PlaybackCommandDispatcher`、`SleepTimerManager` | 操作 → Media3 イベント → 状態配信 → 各表示を追う。Surface の排他、終了時のタイマー → リピート → キュー → シリーズ → 停止の優先順位と自動再生設定を決定表にする |
| Q4 | `OfflineDownloadManager`、`OfflineDownloadOperations`、`DownloadDao`、`HycoDatabaseMigrations`、`HycoDatabaseBatchImporter` | 保存中の削除、再起動、移行・復元中断で DB と実ファイルが一致するかを追う。トランザクション、順序更新、後始末、メインスレッド上の入出力を点検 |
| Q5 | `DanmakuCanvas`、`DanmakuLayoutEngine`、`VideoPlayerSurface`、`HycoAsyncImage` | 密集・長い空白・複数行 CA・回転時の 16:9 座標、描画中の割り当て、走査範囲、再コンポジション、画像キャッシュ上限を確認。実測なしにフレーム落ちや ANR を断定しない |
| Q6 | `app/src/test/`、`app/src/androidTest/`、`app/lint.xml`、`app/proguard-rules.pro` | 仕様の分岐を既存テストのアサーションに対応付ける。正常・境界・中断・再試行の不足、Lint 抑止理由、R8 有効時の差を整理し、追加候補ごとに入力と期待値を示す |

特に `PlaybackQueueBuilderTest`、`PlayerPlaybackTransitionsTest`、`HycoWidgetUpdaterTest`、`PipHelperTest` が扱う範囲と、複数機能をまたぐ未検証の遷移を分ける。端末テストはコンパイルまでとし、実機での合格件数には含めない。

## 4. 判定・報告・完了条件

1. 観点ごとに「問題を確認・確認範囲で問題なし・要実機確認・未確認・対象外」を付ける。根拠はコード、既存テストの実行結果、仕様、利用者の観測に分ける。仮説には不足している証拠を記載する。
2. 指摘には一意の ID、関連する観点と旧 ID、対象コミット、ファイル・行・シンボル、前提と操作、期待結果と実際の挙動、影響範囲、回避策、修正案、副作用、回帰確認方法を記載する。同じ原因は 1 件にまとめ、複数観点から参照する。
3. 影響の大きさ、発生条件の広さ、復旧可能性から対応順を決め、根拠の確かさと修正規模は別欄に記す。仕様上の意図や既存の防御、反例を再確認してから確定する。

| 優先度 | 判断の目安 |
| --- | --- |
| P0 | 認証情報の意図しない開示、不可逆なデータ消失など、直ちに配布判断を要する重大な影響が裏付けられた |
| P1 | 主要な再生・保存・更新が継続できない、頻繁な誤操作で大きな影響があり回避が難しい |
| P2 | 条件が限定される不具合、回避できる操作上の支障、変更時の再発リスクが具体的な設計・テスト上の不足 |
| P3 | 軽微な表示差、局所的な可読性や文書の改善 |
