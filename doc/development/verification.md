# 環境と検証手順

[共通規約](../../AGENTS.md) に従い、変更した範囲に応じて確認する。リポジトリ直下で実行し、失敗した検査と原因を記録する。

## 開発環境

- ローカルの検証、Android CI、リリースでは Gradle の実行に Temurin JDK 27 を使う。`JAVA_HOME` または個人の Gradle 設定 `org.gradle.java.home` で指定し、`./gradlew --version` で実行環境を確認する。Java と Kotlin のコンパイルターゲットは 17 に揃える。
- Android SDK は Git 管理外の `local.properties` の `sdk.dir` または `ANDROID_HOME` で指定する。端末接続が必要な場合は SDK の `platform-tools` を PATH に置く。個人環境の絶対パス、署名鍵、Cookie はコミットしない。
- [依存バージョン](../../gradle/libs.versions.toml) と [アプリのビルド設定](../../app/build.gradle.kts) で導入版を確認する。Kotlin、Compose、Koin、Ktor、kotlinx.serialization、Media3 を使用。設定と認証は DataStore、ライブラリは [SQLiteOpenHelper](../../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabaseHelper.kt) で管理する。
- 端末操作は [開発規約](../../AGENTS.md) の範囲に限定する。調査・レビューだけの依頼では端末に接続しない。

## Android CLI と専門スキル

Android 作業では `android-cli` を利用し、次の表で該当する専門スキルの `SKILL.md` を着手前に読む。エージェントの一覧に出ない場合も、リポジトリ直下の `.agents/skills/<ID>/SKILL.md` を直接確認する。必要な手順を既存構成に合わせ、無関係な基盤の導入や権限拡大は行わない。

| 作業 | 優先するスキルと確認内容 |
| --- | --- |
| 性能計測・メモリ調査 | `android-profiler` で取得条件と解析方法を選ぶ。トレースとメモリ計測を区別し、専用依存が必要な機能は構成を確認する |
| Compose の描画遅延 | `jetpack-compose-performance` で状態の読み取り位置・再コンポジション・描画を確認し、実測には `android-profiler` を併用 |
| 応答停止 | `anr-audit-and-fix` でメインスレッドの待機とロック経路を確認 |
| テスト設計・実機自動化 | `testing-setup` で既存テストと不足部分を調査。Koin・JUnit4・コルーチンテスト・Compose AndroidTest を活用し、実機操作と保存結果を照合 |

### プロジェクト限定の導入

リポジトリ直下で実行する。次は Codex・Gemini・Antigravity を対象にする PowerShell の例。必要な対象だけを選び、既存分は上書きしない。

```powershell
android skills list --agent=codex,gemini,antigravity --project=.
foreach ($id in 'android-profiler','jetpack-compose-performance','anr-audit-and-fix','testing-setup') {
    if (-not (Test-Path -LiteralPath ".agents/skills/$id/SKILL.md")) {
        android skills add $id --agent=codex,gemini,antigravity --project=.
    }
}
android skills list --agent=codex,gemini,antigravity --project=.
```

追加・更新・削除は必ず `--project=.` と `--agent` を指定する。対象指定に対応しない版ではユーザー全体へ導入しない。配布物はローカル管理とし直接改変しない。CLI の一覧と実際の読み込みは別に確認する。新規セッションで該当作業のスキル名と参照先を確認し、モデル名から対応を推測しない。未導入の候補は `android skills find` で調べる。R8 は `r8-analyzer`、Glance は `glance-appwidget-updates-and-memory`、Intent・権限は `android-intent-security`・`android-permissions-security` が候補。

### 操作の選び方

| 目的 | 最初に使う手段 |
| --- | --- |
| Android 仕様・構成 | `android docs search` → `android docs fetch` で Media3・Compose・PiP 等の公式資料を調べ、利用版のソースと照合。`android info`・`android describe` で環境・構成を確認 |
| ビルド・テスト | 既存 Gradle Wrapper。通常は Debug コンパイルと対象 JVM テストを行う。AndroidTest の実行前に下記の隔離条件を確認する |
| インストール・起動 | `android install`・`android run`。既に起動中なら再配置不要 |
| UI 操作 | `android layout --flat` → `android input` → 再度レイアウトを取得。視覚確認が必要なら `android screen` |
| 描画・成果物・性能 | 対応する関数がある場合に `android preview list`・`android preview render`。APK 等は `android analyze`、実測は `android profiler` |

端末指定は `--device`、adb は `-s` を使う。Debug のパッケージは `com.github.stm7128.hycohyco.debug`。ウィンドウと操作対象を絞り、同名要素があれば一覧順と `--match=first` の順序が同じと仮定しない。操作結果と遷移先を確認し、対象が曖昧なまま座標入力や再実行をしない。

### 利用者の実機での操作

- デバッグ接続された実機の Debug 版で、起動・終了、画面操作、検索・再生、PiP、検証用ダウンロード、復元できるアプリ内設定の変更、必要な撮影・ログ・統計 DB 読み取り・性能計測を行える。通信や履歴送信が発生する試験は先に伝える。通常版・他アプリ・認証画面に移ったら入力と収集を止める。
- 探索前に必要な対象数と操作の上限を決める。指定がなければ候補探索は各試験で最大 5 件または 5 スワイプの早い方までとし、見つからなければ未確認として報告する。反応がない操作を繰り返さない。自分が作成したと識別できる試験データだけを片付け、変更したアプリ内設定を復元する。
- アカウント操作、投稿・いいね・フォロー、クラウド一覧の変更、既存の履歴やダウンロードの削除は対象と範囲を指定した個別許可が必要。端末設定は戻せる場合も事前許可を得る。`cmd window user-rotation` や `settings put` 等で回転を固定する場合も同様。許可された設定は元の値を記録し、復元結果を確認する。
- **実機で禁止**　`adb uninstall`、`pm uninstall`、`pm clear`、`uninstallDebug`、`uninstallAll`、アプリ領域の直接消去・上書き、同等の UI 操作。テスト本体だけでなく、Gradle・IDE・スクリプトの準備、失敗時処理、終了後の後片付けも確認する。個別の履歴削除許可をアプリ全体の初期化に流用しない。
- インストールは既存データを保持できる場合だけ行う。署名不一致・ダウングレード・`INSTALL_FAILED_USER_RESTRICTED` 等では削除や設定変更で回避せず、失敗内容を報告する。予期しないアプリ消失・データ消去・外部変更があれば即時停止し、影響範囲、確認済みの事実、未確認事項、復旧用コピーの有無を報告する。再インストールや復元を独断で行わず、既にある復旧候補は上書き・破棄・外部送信しない。

### AndroidTest の隔離確認

1. AndroidTest のコンパイル・APK 組み立て・端末実行は別々に判定する。実機上では `connectedDebugAndroidTest`、`connectedAndroidTest`、`connectedCheck`、`am instrument`、これらを呼ぶラッパーや IDE 実行を禁止する。クラス単体に絞っても、準備や後処理でアプリが削除され得る。
2. 端末実行には、個人アカウントや既存データのない使い捨て AVD を使う。DB 移行や初期化は試験用データで行う。手動 AndroidTest CI のように専用環境で走らせる場合も同じ条件とする。
3. 実行直前に Gradle と同じ環境で `adb devices -l` を確認し、意図した検証用エミュレータ 1 台だけが見えている場合に限り `:app:connectedDebugAndroidTest` を実行する。実機の USB・無線接続、別の AVD、未認証・オフライン・不明な端末があれば実行しない。別コマンドの `-s`、`--device` や環境変数だけで隔離済みと判断しない。利用者の接続は勝手に切らず、隔離できなければ端末実行を未実施と記録する。

### adb の例外と結果の扱い

端末列挙・無線接続、`run-as`、`logcat` 等、手元の Android CLI に必要な機能がない場合や、具体的なエラーで利用できない場合のみ adb に切り替える。速度・慣れだけを理由に `android input` や `android screen` を省略しない。切替前に対象と操作済みの状態を再確認し、重複操作や権限制限の回避を防ぐ。

DB は [再生の確認手順](../flows/playback.md) を参照し、実行中のコピーは WAL を含めて整合を確認する。画像・DB・ヒープ等は必要最小限を Git 管理外の一時領域に置き、事故時の復旧候補を除いて検証後に破棄する。結果には使ったスキル、実測値、adb の理由、未検証事項を簡潔に残す。

## 作業別の確認

| 変更内容 | 確認すること |
| --- | --- |
| 読み取り専用 | 指定範囲の差分と既存成果物を調査する。成果物の確認と再実行を区別する |
| 文書のみ | 差分、相対リンク、見出し、規約の移管先、説明と実装の一致を確認する。無視対象の計画は別途読み戻す |
| 検査スクリプトのみ | 変更した検査と対応する回帰テストを実行する |
| コード・ビルド設定 | 以下の段階に応じて検証する。失敗時は原因を調べ、修正後に影響する検査を再実行する |

### コード変更の検証段階

| 段階 | 必須 | 必要時のみ |
| --- | --- | --- |
| 通常実装 | コード監査・差分確認、Debug コンパイル、対象 JVM テスト、該当する静的・規約検査 | 下記の例外に応じた追加検証 |
| push 前 | 通常実装の検査を含め、全 JVM テスト、`:app:lintDebug`、`:app:compileDebugAndroidTestKotlin` | AndroidTest APK 組み立て、専用 AVD での AndroidTest、Release ビルド、実機確認 |
| Release 前 | push 前の検査に加え、`:app:assembleDebugAndroidTest`、専用 AVD での AndroidTest、`:app:assembleRelease`、実機動作確認 | 性能計測、影響に応じた `:app:lintRelease` |

通常実装では AndroidTest のコンパイル・APK 組み立て・端末実行を毎回行わない。DB 移行、Android 固有 API の挙動変更、UI・ジェスチャーの大幅変更、実機限定の不具合、性能調査では、対象に必要な検証だけを追加する。AndroidTest 自体を編集した場合は対象をコンパイルする。隔離できず Release 前の端末試験を省略した場合は未完了と明記する。実機確認は開発規約の許可範囲で行う。

同一コミットで対象ファイル（未コミット差分を含む）・依存関係・検証環境・実行条件が変わらず、成功を確認できる検査は再利用する。対象コミットと検査範囲を記録し、不足分だけを実行する。対象 JVM テストの成功を全件合格に、APK 組み立ての成功を端末試験の合格に読み替えない。CI の自動実行条件は変更しない。

## 実行例

Windows PowerShell では各コマンドの終了値を確認する。PowerShell 5.1 では `&&` を使わない。通常実装では次の例のテスト名を変更対象に合わせ、実行件数を確認する。該当する静的検査を併用する。

```powershell
.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --tests '*LibraryCloudReloadFollowUpTest' --console=plain
```

push 前に追加する Gradle 検査の例。直前に同じ条件で合格したタスクは省略できる。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:compileDebugAndroidTestKotlin --console=plain
```

以下は Release 前にビルドと検査をまとめて行う例。専用 AVD での AndroidTest と実機確認は別途行う。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease --console=plain
if ($LASTEXITCODE -ne 0) { throw "Gradle 検証に失敗しました" }
python -B -m unittest discover -s .github/scripts -p "test_*.py"
if ($LASTEXITCODE -ne 0) { throw "検査スクリプトのテストに失敗しました" }
python -B .github/scripts/check_documentation.py
if ($LASTEXITCODE -ne 0) { throw "文書検査に失敗しました" }
python -B .github/scripts/check_designsystem_quarantine.py
if ($LASTEXITCODE -ne 0) { throw "デザインシステムの隔離違反があります" }
python -B .github/scripts/check_kotlin_boundaries.py
if ($LASTEXITCODE -ne 0) { throw "Kotlin の行数制限またはレイヤー境界違反があります" }
```

macOS・Linux では `./gradlew` と `python3` を使う。

300 行制限・レイヤー境界検査は [check_kotlin_boundaries.py](../../.github/scripts/check_kotlin_boundaries.py) が Git 追跡対象の `app/src` 配下 `.kt` 全件（`main`・`debug`・`release`・`test`・`androidTest` 等）を検査する。空ファイル・LF/CRLF・末尾改行有無・日本語・コメント/文字列除外・別名 import・ワイルドカード import・完全修飾参照に対応し、パッケージ部分一致の誤検出を避ける。`data → ui / Compose`、`domain → data / ui / android.* / androidx.*`、`ui/designsystem → 機能側 UI` を禁止する（Python 字句除去＋正規表現ベースのため、別ファイル `typealias`・ワイルドカード後のシンボル解決・リフレクション・推移依存は検出対象外）。

### Debug 単体テストのカバレッジ計測

通常ビルド・テストの負荷と Release APK への影響を避けるため、計測は `-PenableCoverage=true` を付けたときだけ有効化する（AGP 9.5.3 + JaCoCo `0.8.16`）。

```powershell
.\gradlew.bat :app:createDebugUnitTestCoverageReport -PenableCoverage=true --console=plain
if ($LASTEXITCODE -ne 0) { throw "カバレッジ計測に失敗しました" }
python -B .github/scripts/summarize_coverage.py
```

[summarize_coverage.py](../../.github/scripts/summarize_coverage.py) は `$Companion` 等の一律除外およびクラス単位合算による重複計上を廃し、JaCoCo 標準の `<sourcefile>` `LINE` カウンター（欠落時は `<line>` 要素または `<package>` `LINE` カウンター）でソース本文を含まないパッケージ別・主要領域別の集計値（covered / missed / total / 率）と `<report>` ルート値との差分を出力する（除外対象なし、`ComposableSingletons$` 等の実ソース行も標準値と整合するため除外しない）。

M74 第3段階完了後（JaCoCo ルートと差分 0）は全体 **15,630 / 46,822 行（未カバー 31,192 行、33.4%、第2段階比 +541 行 / +0.5 pt）**。

| 領域 | カバー / 合計（未カバー） | 率 | 第2段階終了時 (`98a6bce`) |
| --- | --- | --- | --- |
| `domain` | 1,669 / 1,995（326） | 83.7% | 1,666 / 1,992（83.6%） |
| `util` | 50 / 80（30） | 62.5% | 50 / 80（62.5%） |
| `di` | 149 / 259（110） | 57.5% | 143 / 252（56.7%） |
| `data` | 4,750 / 9,827（5,077） | 48.3% | 4,406 / 9,354（47.1%） |
| `ui` | 195 / 413（218） | 47.2% | 195 / 413（47.2%） |
| `player` | 956 / 2,043（1,087） | 46.8% | 956 / 2,043（46.8%） |
| `ui/library` | 1,902 / 5,602（3,700） | 34.0% | 1,902 / 5,602（34.0%） |
| `ui/shorts` | 666 / 1,961（1,295） | 34.0% | 666 / 1,961（34.0%） |
| `ui/settings` | 1,513 / 4,639（3,126） | 32.6% | 1,325 / 4,222（31.4%） |
| `ui/home` | 328 / 1,011（683） | 32.4% | 328 / 1,011（32.4%） |
| `ui/guide` | 553 / 1,838（1,285） | 30.1% | 553 / 1,838（30.1%） |
| `ui/player` | 1,812 / 7,550（5,738） | 24.0% | 1,812 / 7,550（24.0%） |
| `ui/widget` | 77 / 359（282） | 21.4% | 77 / 359（21.4%） |
| `ui/user` | 262 / 1,329（1,067） | 19.7% | 262 / 1,329（19.7%） |
| `ui/search` | 149 / 793（644） | 18.8% | 149 / 793（18.8%） |
| `ui/common` | 259 / 1,994（1,735） | 13.0% | 259 / 1,994（13.0%） |
| `ui/designsystem` | 332 / 3,316（2,984） | 10.0% | 332 / 3,316（10.0%） |
| `ui/main` | 8 / 1,260（1,252） | 0.6% | 8 / 1,260（0.6%） |
| `(root)` / `ui/series` / `ui/setup` | 0 / 18・0 / 134・0 / 401 | 0.0% | 0 / 12・0 / 134・0 / 401 |

※M74 第2段階（704 件時点）は 15,089 / 45,916 行（32.9%）、M74-F1c（680 件時点）は 14,689 / 45,905 行（32.0%）、旧参考値（クラス合算＋`$Companion` 等除外の旧方式、668 件時点）は 14,666 / 45,884 行（32.0%）。

### JVM テスト補強・Koin 依存解決検証の責務と限界

- **ホーム**: `HomeFeedAndSessionTest`（遅延応答破棄・ログアウト初期化・フォロー補完キャッシュ隔離・更新失敗時の維持とランキング復旧・設定再試行中の手動選択維持）。
- **ショート・通常切替**: `ShortsPageRaceAndCacheTest`（A→B→C 遷移の遅延応答/失敗耐性・重複通知抑止・先読み重複抑止/キャッシュ再利用/切替汚染防止・履歴保存失敗継続）、`SharedEnginePlaybackSwitchTest`（共有 `PlaybackEngine` 上での速度・リピート退避復帰・離脱後遅延応答の保護・外部停止）。
- **視聴履歴同期・オフライン再生**: `WatchHistorySyncEdgeCasesTest`（複数頁重複統合・停滞中断・途中取消後の再開）、`OfflinePlaybackResolverEdgeCasesTest`（未完了/欠損/0 byte/audio-only/コメント破損と空正常の区別）。`SyncWatchHistoryUseCase` は純粋委譲であり実ロジックは Repository 層にある。`OfflinePlaybackResolver` は端末共通データを扱う。
- **クラッシュ診断**: `CrashDiagnosticCodecTest`（許可項目・R8 難読化記号・機密値/パス除外・32 フレーム/16 KiB 上限・破損/旧形式拒否）、`CrashDiagnosticsStoreAndHandlerTest`（初期オフ・破損フラグ・原子上書き・再起動維持・無効化削除・削除保留マーカー隔離と再起動保護・無効化フラグ失敗区別・破損マーカーフェイルクローズ・新記録置換解除・OOM/書込失敗時委譲・再入/並行抑止・世代競合）、`CrashDiagnosticsControllerTest`（ViewModel 未生成時の切替/削除失敗・初回読込維持・初回収集前の明示的遷移による旧記録の削除・重複監視抑止・再読込と書込の非干渉・進行中サンプル/読込と切替競合・初期化失敗時の `UnavailableCrashDiagnosticsStore` 固定返却・取消再送出）、`SettingsCrashDiagnosticsViewModelTest`（状態購読・削除失敗後の再表示と再試行・無効化フラグ失敗区別・コピー保護・無効化中のシート再表示・共有コントローラ経由の 1 回破棄）、`SettingsCrashDiagnosticsSearchTest`（両テーマ設定検索ヒット）。`SettingsCrashDiagnosticsSheetTest`（両テーマでの小画面スクロール・32 フレーム長文プレビュー・削除確認ダイアログ表示・キャンセル非削除・確定 1 回削除・保留失敗別再試行ボタン）は APK 組み立てまで確認済み（端末未実行）。
- **Koin 4.2.2 検証**: テスト専用に `koin-test-junit4:4.2.2`（`testImplementation` のみ、本番 APK 影響なし）を追加。本番モジュールはラムダ DSL のため `verify()` の静的検査はラムダ内部の `get()` 漏れを検出できない。そのため [KoinModulesVerificationTest](../../app/src/test/java/com/github/stm7128/hycohyco/di/KoinModulesVerificationTest.kt) で `playbackModule.verify()`・全 4 モジュールの定義/寿命（`Singleton` vs `Factory`）/副バインド検査（`CrashDiagnosticsStore`・`CrashDiagnosticsController`・`SettingsCrashDiagnosticsViewModel` 含む）・独立コンテナでの純 Kotlin ラムダ実解決（共有同一性・`ViewModelStore` 解放・欠落時の負のテスト）を行い、Android Context 必須依存（SQLite・ExoPlayer・WorkManager・全 11 ViewModel）は [KoinGraphAndroidTest](../../app/src/androidTest/java/com/github/stm7128/hycohyco/di/KoinGraphAndroidTest.kt) へ委ねる。なお同一の `val module` オブジェクトを同時に 2 コンテナへ読むと `SingleInstanceFactory` が共有されるため、再作成検証は前コンテナを閉じてから行う。

コミット前は `git diff --check` と `git diff --cached --check` で差分を確認し、未追跡の追加ファイルも含めて対象を照合する。リリース手順は [リリースノート運用](../releases/README.md) を参照。

## 文書を更新した時の確認

リポジトリ直下から `python -B .github/scripts/check_documentation.py` を実行する。新しい参照先や新規 `EGM.md` は先に Git の追跡対象に含める。検査は現在のファイル内容を読み、追跡外のファイル、削除、パスの大小文字違い、および本体 Kotlin パッケージにおける `EGM.md` の欠落を報告する。

- 対象は開発規約、README、EGM、概要、引き継ぎ、開発手順、機能仕様、API 資料。本文中の相対リンク・画像と HTML の `href`・`src` を確認する。外部 URL、見出しの存在、コード例、説明内容の正確性は検査しない。見出しを変えたら目次と他の文書からの遷移も確認する。
- `app/src/main/java/com/github/stm7128/hycohyco/` 配下で `.kt` ファイルを持つ各パッケージには `EGM.md` を配置する。変更後は `python -B -m unittest discover -s .github/scripts -p "test_check_documentation.py"` で検査自体の回帰を確認できる。

## 変更内容と CI の対応

`main`・`master` への push と、それらを対象にしたプルリクエストで同じ条件を使う。複数の変更があるときは、該当する検査をすべて実行する。

| 変更対象 | [Android CI](../../.github/workflows/android-ci.yml) | [文書・規約 CI](../../.github/workflows/docs-ci.yml) |
| --- | --- | --- |
| `app/`（EGM を除く）、Gradle 関連、`android-ci.yml` | 実行 | 実行 |
| README、EGM、掲載画像、検査スクリプト、その他のワークフローなど | 省略 | 実行 |
| `doc/assets/social-preview.png`、`.github/ISSUE_TEMPLATE/`、`.gitignore`、`keystore.properties.example` のみ | 省略 | 省略 |

### 各ワークフローの運用方針

| ワークフロー | 時間上限 | 同時実行制御 | 再試行 | 権限 | 失敗要約成果物（7 日保持） |
| --- | --- | --- | --- | --- | --- |
| [android-ci.yml](../../.github/workflows/android-ci.yml) | 45 分 | `workflow + PR/ref` で旧実行取消 | なし（即失敗） | `contents: read` | `ci-failure-summary-*` |
| [android-instrumentation.yml](../../.github/workflows/android-instrumentation.yml) | 30 分 | `workflow + ref`（`cancel-in-progress: false`） | なし（即失敗） | `contents: read` | `android-instrumentation-summary-*` |
| [docs-ci.yml](../../.github/workflows/docs-ci.yml) | 10 分 | `workflow + PR/ref` で旧実行取消 | なし（即失敗） | `contents: read` | `docs-ci-failure-summary-*` |
| [release.yml](../../.github/workflows/release.yml)（build / publish） | 60 分 / 15 分 | build なし / publish はタグ別 `cancel-in-progress: false` | なし（即失敗） | `contents: read`（`MAPPINGS_GITHUB_TOKEN` は保管ステップ限定） / publish のみ `write` | `release-failure-summary-*`（公開 APK `signed-release-*`・非公開 `mapping.txt` と分離） |

- **手動 AndroidTest CI（構築済み・GitHub 上未実行）**: [android-instrumentation.yml](../../.github/workflows/android-instrumentation.yml) は `workflow_dispatch` 限定（入力パラメータなし・Secrets 非使用・外部 Action 追加なし）。`ubuntu-latest` 上で KVM を確認し、`assembleDebug` / `assembleDebugAndroidTest` を先に実行してから、公式 SDK ツール（`sdkmanager` / `avdmanager` / `emulator` / `adb`）で API 34（`platforms;android-34` + `system-images;android-34;google_apis;x86_64`）の AVD を 1 台 headless 起動する（API 34 選定理由: `minSdk=26` / `targetSdk=37` に対して FGS 種別制約が有効かつ標準 2-core ランナーで安定実績がある単一イメージとして開始）。初期対象は外部通信・実アカウント不要の 4 クラス固定（`HycoDatabaseMigrationsAndroidTest`・`AuthSessionCipherAndroidTest`・`HycoPlaybackServiceMediaControllerAndroidTest`・`KoinGraphAndroidTest`）。実ログイン/UI 視覚依存試験は除外。SDK 準備は最大10分。ライセンス確認で入力側の `yes` がパイプ切断で終了（141）しても `sdkmanager` の成功を必須とする。起動ステップは最大7分、準備待ちは300秒、起動中の各 adb 呼び出しは10秒を上限とする。終了時は `adb emu kill`・プロセス停止・AVD 削除を行う。
- **AndroidTest 結果検証と費用**: [summarize_instrumentation_results.py](../../.github/scripts/summarize_instrumentation_results.py) が JUnit XML を検査し、Gradle 正常終了後の `completed` だけを完了とする。中断時も取得済み件数を残し、suite の宣言件数と実数の不一致・結果ディレクトリ欠損・XML 0 件・破損・テスト 0 件・全件スキップ・必須クラス未実行・失敗/エラー・途中段階停止をすべて非ゼロ終了にする。保存物は `summary.json` / `summary.md`（件数・クラス別・サニタイズ済み失敗名・段階・所要時間・API/イメージ）のみで 7 日保持（logcat・画面・XML 全文・APK・秘密情報は保存しない）。通常 [android-ci.yml](../../.github/workflows/android-ci.yml) は `:app:assembleDebugAndroidTest` まで検証しエミュレータは起動しない。公開リポジトリの標準 `ubuntu-latest` は無料枠（非公開リポジトリでは 2-core Linux の標準単価が課金対象）。手動起動手順: GitHub の Actions タブ → `手動 AndroidTest 検証` → `Run workflow`。GitHub Actions 実実行・エミュレータ合否・3 回分の実測時間と費用評価・定期実行の採否は未確認。

- **失敗要約レポート**: [generate_ci_failure_report.py](../../.github/scripts/generate_ci_failure_report.py)（CLI・出力）、[ci_report_sanitizer.py](../../.github/scripts/ci_report_sanitizer.py)（安全な文字列処理）、[ci_report_collector.py](../../.github/scripts/ci_report_collector.py)（JUnit・Lint 集計）の 3 モジュール（各 300 行以内）で構成する。許可メタデータのみを出力し、通常の日本語テスト名（ひらがな・カタカナ・漢字・限定記号）は識別可能な形で保持しつつ、制御文字・方向制御文字・Markdown/HTML/シェル危険文字・URL・絶対パス・機密らしい語を含む名前は SHA-256 由来の安定識別子 `redacted-test-<12桁>` へ縮退する（パラメータ化テストは実行時引数部分を伏せて安定ハッシュ化）。生ログ・例外本文・絶対パス・認証情報・APK・`mapping.txt` は含めない。`release.yml` は `GITHUB_WORKFLOW_SHA` から 3 ファイルを `$RUNNER_TEMP/ci_report/` へ取得して `python3 -I` で実行する。生成・保存ステップには `if: failure()` と `continue-on-error: true` を付け、元の検査失敗を成功扱いしない。
- **R8 `mapping.txt` 非公開保管**: [release.yml](../../.github/workflows/release.yml) は `GITHUB_WORKFLOW_SHA` から [r8_mapping_archive.py](../../.github/scripts/r8_mapping_archive.py) と [upload_r8_mapping.py](../../.github/scripts/upload_r8_mapping.py) を `$RUNNER_TEMP/r8_mapping/` へ取得し、`python3 -I` で実行する。署名済み APK と同じビルドの `mapping.txt` を決定的 gzip で圧縮し、`mapping-manifest-*.json` と組で専用 Private リポジトリ `hycohyco-mappings` の同一タグ Release に非上書き保管する。保管失敗や送信後の再取得照合失敗時は `build` が失敗して `publish` を停止する。単体・誤送信防止・リダイレクト時認証剥離・合成スタックトレース `retrace` は `test_r8_mapping_archive.py` / `test_upload_r8_mapping.py` / `test_ci_policy.py` で検証し、運用・初期設定・復元手順は [リリースノート運用](../releases/README.md) に集約する。
- **Dependabot とサプライチェーン**: [.github/dependabot.yml](../../.github/dependabot.yml) で `gradle` と `github-actions` をルート対象・週次・各上限 2 件・自動マージなしで構成。関連ライブラリの minor/patch のみ狭くグループ化し、`kotlin-toolchain`（`org.jetbrains.kotlin:*` / `org.jetbrains.kotlin.plugin.*`）に `exclude-patterns: ["org.jetbrains.kotlinx:*"]` を設定して `kotlinx` グループとの重複を解消している。メジャー更新・AGP・Shevery・Gradle Wrapper は個別確認とする。全外部 Action は 40 桁 SHA と `# vX.Y.Z` コメントを必須とし、`test_supply_chain_pinning.py` で検査する。
- **Python 検査依存**: `test_ci_policy.py` と `test_supply_chain_pinning.py` が使用する `PyYAML` は [.github/scripts/requirements-ci.txt](../../.github/scripts/requirements-ci.txt) に `PyYAML==6.0.5`（Python 3.12〜3.15 でバイナリ wheel 提供を確認）として明示固定する。`docs-ci.yml` と `release.yml` は `$RUNNER_TEMP/ci-venv` へ明示導入してから `unittest` を実行し、導入失敗時は検査をスキップせず失敗させる。ローカルでクリーン環境を確認する場合も `python -m venv .venv; .venv\Scripts\python.exe -m pip install -r .github/scripts/requirements-ci.txt`（Linux/macOS は `python3 -m venv .venv && .venv/bin/python -m pip install -r .github/scripts/requirements-ci.txt`）で導入できる。
- **Gradle キャッシュ**: ローカルは [gradle.properties](../../gradle.properties) で Build Cache と Configuration Cache を有効化している（実測例: `:app:testDebugUnitTest --tests '*PlaybackQueueBridgeTest'` で初回保存 186.68s → CC 再利用 3.03s / `--no-configuration-cache` 4.37s）。CI は `setup-gradle` で PR を `cache-read-only: ${{ github.event_name == 'pull_request' }}`、リリースを `cache-read-only: true` に制限し、署名鍵や個人設定を共有キャッシュへ書かない。CI 実行時の `--no-configuration-cache` は GitHub Actions 上の再現性・安全性未検証のため当面維持する。
- **静的解析**: 現行の `lintDebug`（0 error / 12 warning / 1 hint）と Python 検査群を継続する。Detekt は Kotlin 2.5・JDK 27 との重複・保守負荷のため現時点では見送る。

文書・規約 CI はリンク先の削除も検出するため、README の掲載画像だけを変更したときも実行する。検査スクリプトの回帰テスト、外部 Action と Gradle 配布物の固定確認、デザインシステム隔離検査、Kotlin 300 行制限・レイヤー境界検査もここで実行する。

ビルド入力を新しいディレクトリに追加したときや、除外対象を文書から参照するようになったときは起動条件も見直す。`v*` タグの push と手動実行による[リリース](../../.github/workflows/release.yml)は独立している。
