# 別エージェント引き継ぎ用プロンプトテンプレート & モデル使い分けガイド

本ドキュメントは、HycoHyco の開発・修正・監査を別エージェント（またはサブエージェント）へ引き継ぐ際の事故・手戻りを防ぐための運用ガイドおよびコピペ用テンプレートです。
過去の大量未コミット破損（M51 の教訓）を踏まえ、**「モデル選択」「スコープ分割」「禁止事項（Non-goals）」「機械的完了ゲート」** を標準化しています。

---

## 1. モデル選択ガイド（使い分け早見表）

コスパモデル（軽量モデル）を「独立した自律エンジニア」として広範囲の設計変更に使うと、前提見落としや過剰改修で破綻しやすくなります。**上位モデルがプランと採否を決め、確定したバッチをワーカーへ渡す**のが最も安全で高効率です。

| 作業タイプ | 推奨モデル | 理由・運用方針 |
| :--- | :--- | :--- |
| **設計・要件整理・マイルストーン計画** | **上位モデル** | `ROADMAP.md` / `doc/*.md` への落とし込み、影響範囲と Non-goals の境界設定が必須 |
| **監査レポートの精査・採否判定** | **上位モデル** | 誤検知（例: `minSdk=26` 維持時の `tools:overrideLibrary` 等）や副作用を見抜く必要がある |
| **認証・暗号化・永続化移行**<br>（Keystore / DataStore Migration / Room） | **上位モデル** | 1箇所の前提ミスがセッション消失やクラッシュに直結する |
| **スレッド・Service・PiP・ライフサイクル** | **上位モデル** | `Dispatchers.Main` 誤変更、IPC 連打、Lint 違反などの破壊的回帰を起こしやすい |
| **`ui/designsystem/` オーバーレイ改修** | **上位モデル** | HyperOS (`miuix`) と Material 3 の単一ウィンドウ整合・Stage 4 隔離規約が複雑 |
| **Gradle・SDK 依存関係・ProGuard** | **上位モデル** | ビルド前提（`compileSdk=37.1` / `minSdk=26` 制約や `AarMetadata` 検査）を知らずに壊すリスクが高い |
| **仕様確定済みの局所実装（1〜5ファイル）** | **コスパモデル OK** | 変更対象ファイル・実装手順・禁止事項・検証コマンドが明確なら高精度に完遂できる |
| **単体テスト追加・定型リファクタ** | **コスパモデル OK** | テスト実行と行数チェックという機械的ゲートで品質を即検証できる |
| **読み取り専用の調査・`doc/` / `EGM.md` 同期** | **コスパモデル / サブエージェント** | 破壊リスクがなく、メインセッションのトークン節約効果が大きい |

### HycoHyco で特に事故りやすい 4 大高リスク領域
以下の領域は**軽量モデルへ単独委譲せず**、上位モデルが設計・レビューを持つこと：
1. **認証・永続化**: `AuthPreferencesDataSource` / `AuthSessionCipher` / `AuthStoreMigration` / `backup_rules.xml`
2. **スレッド・Service・PiP**: `OfflineDownloadService` / `HycoPlaybackService` / `MainShellPlayerOverlays`
3. **デュアルテーマのオーバーレイ層**: `ui/designsystem/` / `HycoOverlayHost` / `HycoSheet` / `HycoDialog`
4. **Gradle・SDK 依存関係**: `app/build.gradle.kts`・`AndroidManifest.xml`（`tools:overrideLibrary`）・`libs.versions.toml`

---

## 2. 引き継ぎ前チェックリスト（依頼側がやること）

- [ ] **作業ブランチを切らせる前提にする**: `main` に大量の未コミット変更を積ませない（例: `git checkout -b wip/<task>`）。
- [ ] **「調査・監査」と「修正実装」を分離する**: 同じセッションで監査と一括修正を同時に走らせない。
- [ ] **1バッチ＝1論点・最大 5〜8 ファイル**に分割して渡す。
- [ ] **入口ファイルを 3〜5 個に絞って指定する**: `AGENTS.md`、`doc/FILE_GUIDE.md`、関連 `doc/*.md` / `EGM.md` のみを最初に読ませる。
- [ ] **「やらないこと（Non-goals）」を明記する**: 特に触ってはいけないファイル・仕様（下記テンプレート参照）を先頭に置く。

---

## 3. テンプレート A：実装・修正バッチ用プロンプト（コピペ用）

仕様・対象ファイルが確定したバッチを別エージェントに実行させる際に、`【...】` 部分を埋めてそのまま渡してください。

````markdown
あなたは HycoHyco（Android / Kotlin / Jetpack Compose）の実装担当エージェントです。
以下の制約・手順を厳守し、**指定された 1 バッチのみ**を完遂してください。

## 1. 最初に読むファイル（これ以外の過剰な探索は行わない）
- `AGENTS.md`
- `doc/FILE_GUIDE.md`
- 対象機能ドキュメント: 【例: `doc/67_xxx.md`】
- 対象ディレクトリの `EGM.md`: 【例: `app/src/main/java/com/github/stm7128/hycohyco/ui/player/EGM.md`】

## 2. ブランチ & コミット運用
- 作業開始前に `git status --short` を確認し、無関係なローカル差分（特に `AGENTS.md`）には**絶対に触れない・revert しない**こと。
- 新規ブランチ `git checkout -b 【例: wip/m52-batch1-xxx】` を切って作業すること（`main` に未コミット変更を溜めない）。
- 論理的な区切りごとに日本語 Conventional Commits 形式でコミットすること（例: `fix(player): ...`）。

## 3. 今回の目的・変更スコープ（1バッチ・最大 5〜8 ファイル）
- 目的: 【今回の目的を 1〜3 行で記述】
- 変更対象ファイル:
  - 【例: `app/src/main/java/.../Foo.kt`】
  - 【例: `app/src/test/java/.../FooTest.kt`】
- 実装仕様:
  1. 【具体的な変更内容 1】
  2. 【具体的な変更内容 2】
- 関連ドキュメント更新: 【更新すべき `doc/*.md` / `EGM.md` があれば指定、なければ「なし」】

## 4. 絶対禁止事項（Non-goals / 勝手な改変禁止）
1. **指定外ファイルを編集しない**: 特に `app/build.gradle.kts`、`AndroidManifest.xml` の `<uses-sdk tools:overrideLibrary>`、`ui/designsystem/`、既存 UI コンポーネントのサイズ/余白を勝手に変えない。
2. **既存の永続化・設定キーを破壊しない**: DataStore 名・キー名・Room スキーマ・Backup 除外設定の仕様変更は禁止。
3. **1ファイル 300 行以内を厳守**: `.kt` ファイルが 300 行を超える場合は責務ごとに分割すること。
4. **設計原則**: WebView 新規利用禁止（ログインフロー除く）、コメント・KDoc・ログ・コミット・報告はすべて**日本語**統一。
5. **実機操作の絶対禁止**: `adb shell input` 等で端末を勝手に操作しない（許可範囲はビルド確認まで。`adb install` および `:app:connectedDebugAndroidTest` も明示指示がある場合のみ。常時接続端末がないため通常時は `compileDebugAndroidTestKotlin` までとする）。
6. **スコープ外の指摘を見つけた場合**: 勝手に修正せず、完了報告の「発見事項・未解決事項」に記載して停止すること。

## 5. 必須完了ゲート（Windows PowerShell 5.1 / `&&` 使用不可）
最終編集後、以下の全コマンドを実行し、すべて通過してから報告してください。

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug compileDebugAndroidTestKotlin --console=plain
if ($LASTEXITCODE -ne 0) { throw "Gradle verification failed" }

python .github/scripts/check_designsystem_quarantine.py
if ($LASTEXITCODE -ne 0) { throw "DesignSystem quarantine check failed" }

Get-ChildItem -Path app\src -Recurse -Filter *.kt |
  ForEach-Object { $c = (Get-Content $_.FullName).Count; if ($c -gt 300) { "$($_.FullName): $c" } }
```

- 期待結果: `BUILD SUCCESSFUL` / `lintDebug` エラー 0 件 / テスト失敗 0 件 / `stage=4, violations=0` / 300 行超過ファイル 0 件。
- 2 回修正を試みても解決できないブロッカーが出た場合は、推測で強行せず停止して現状を報告すること。

## 6. 完了報告フォーマット（必須）
1. 作成・変更したファイル一覧と要約
2. 実行した検証コマンドと実際の結果（テスト数・失敗数・Lint エラー数・300行チェック）
3. コミットハッシュとメッセージ一覧
4. スコープ外の発見事項・残課題（あれば）
````

---

## 4. テンプレート B：調査・監査専用プロンプト（読み取り専用・コピペ用）

コード監査や影響調査を別エージェント／サブエージェントに委譲する際は、**一切のコード変更を禁止した読み取り専用プロンプト**を使います。採否判定は出力レポートを受け取った上位モデル／ユーザーが行います。

````markdown
あなたは HycoHyco の読み取り専用コード監査エージェントです。
コード修正や実装は一切行わず、事実確認とレポート作成のみを行ってください。

## 1. 最初に読むファイル
- `AGENTS.md`
- `doc/FILE_GUIDE.md`
- 対象領域のドキュメント: 【例: `doc/03_player_service.md`】

## 2. 調査・監査スコープ
- 対象ディレクトリ / 観点: 【例: `player/` および `ui/player/` のメモリリーク・ライフサイクル・例外処理】
- 重点確認項目:
  - 【観点 1】
  - 【観点 2】

## 3. 厳守事項
1. **ソースコード・設定ファイルを絶対に編集しない**（`git status` を汚さない）。レポートファイル出力が指示された場合のみ指定パスへ書き出すこと。
2. **推測や一般論で指摘しない**: 必ず実コードのファイルパス・行番号・シンボル名・再現条件を根拠として提示すること。
3. **既存制約を誤って違反扱いしない**:
   - `AndroidManifest.xml` の `tools:overrideLibrary="top.yukonga.miuix.kmp.blur"` は `minSdk=26` を維持しつつ API 33+ ガード下で `miuix-blur` を使うため意図的に入っている。
   - `AGENTS.md` 末尾の追記等は意図的なローカル状態である場合がある。
4. 修正案の採否（採用／保留／却下）は依頼元が判断するため、独断でリファクタ提案を広げないこと。

## 4. 出力フォーマット（日本語）
各指摘を重要度順（`P0` 重大不具合・セキュリティ / `P1` 仕様不整合・中リスク / `P2` 保守性・軽微）に整理し、以下の表＋詳細で報告してください。

| ID | 重要度 | 対象ファイル・行番号 | 問題の概要と根拠（実コード引用） | 推奨対応案と副作用リスク |
| :--- | :--- | :--- | :--- | :--- |
| P0-1 | P0 | `path/File.kt:123` | ... | ... |
````

---

## 5. 受け取り・マージ前チェックリスト（依頼側がやること）

別エージェントから完了報告を受け取ったら、`main` へマージする前に以下を確認します。

1. `git diff --stat main...wip/<task>` を確認し、指定外のファイル（`app/build.gradle.kts`、`ui/designsystem/`、`AGENTS.md` 等）が混入していないかを見る。
2. 変更ファイルが 300 行以内・日本語規約準拠・Stage 4 DesignSystem 隔離違反ゼロであるかを確認する。
3. セキュリティ・永続化・Service/PiP に触れている変更は、上位モデルで差分をレビューしてから取り込む。
