# リリースノートの書き方

[テンプレート](TEMPLATE.md) を `doc/releases/<tag>.md` にコピーする。タグは先頭の `v` を含める。過去のリリースノートはそのまま残す。

## 変更を拾う

1. 前回公開したタグと今回の対象コミットを確認する。`git log --oneline <前回タグ>..<対象コミット>` で期間内の全コミットを確認し、`git diff <前回タグ> <対象コミット>` で最終的な挙動と照合する。
2. 同じ操作に関する変更はまとめる。途中で取り消した変更や、公開前に直した新機能の不具合は別件に数えない。
3. 利用者がどこで何をできるか、何に注意するかを書く。内部の整理、テスト追加、開発文書だけの変更は省く。マイルストーン番号やクラス名は本文に持ち込まない。

## 独立した見出しにする基準

| 掲載方法 | 判断の目安 | 書く内容 |
| --- | --- | --- |
| 本文先頭の注意枠 | 更新前に知る必要があるデータ移行、互換性の変更、データ消失の恐れ、重要なセキュリティ対応 | 対象者、影響、必要な操作とタイミング |
| 独立見出し `###` | 新しい画面や一連の操作を追加した。画面構成や操作手順が変わり、利用者に案内が必要 | 機能名、できること、操作の起点、対象や制約 |
| 独立見出し `###` | 起動不能、再生不能、保存内容の消失など影響の大きい不具合を修正した | 症状、発生条件、修正内容、必要なら復旧手順や復旧できない範囲 |
| 箇条書き | 既存画面の絞り込み追加、表示調整、軽微な修正など、一文で使い方や影響が伝わる | **画面名や機能名** と具体的な変更点 |

迷ったら、利用者がその一文だけで操作できるか、影響範囲を判断できるかで決める。変更ファイル数や実装の難しさは基準にしない。

たとえば [v1.7.0](v1.7.0.md) の一括削除は、選択範囲とアカウントへの影響を説明するために見出しを立てる。絞り込みは一文で伝わるので、箇条書きにする。

```markdown
## ✨ 新機能

### ライブラリの一括削除

- 「あとで見る」や視聴履歴から、複数の動画を選んでまとめて削除できる機能を追加しました。
  - **選択範囲**　絞り込み中に「全選択」を押すと、条件に一致した項目だけが選ばれます。
  - **削除先**　「あとで見る」やクラウド視聴履歴からの削除は、ニコニコのアカウントにも反映されます。

## 🎨 操作・表示の改善

- **ダウンロード一覧**　「ダウンロード済み」を選ぶと、保存が完了した動画だけを検索できます。
```

## 本文の整え方

- キャッチコピーや宣伝文句は入れず、最初の変更点から書き始める。本文は「です・ます」調にする。
- `##` に絵文字と分類名、`###` に機能名や症状を置く。太字は操作名や箇条書きの先頭に絞り、画面上の文言は「」で囲む。操作経路は **「設定 ＞ サポート・フィードバック」** のように書く。
- 空の分類、不要な説明や小見出しは削る。軽微な修正だけの回は `## 🐛 不具合修正` の直下に箇条書きだけでよい。
- 画面の配置や操作が大きく変わり、画像が理解の助けになるときだけ、該当箇所に説明付きのスクリーンショットを添える。アカウント情報や個人の履歴が写っていないことを確認する。
- 更新前の注意が必要な場合だけ、次の枠を本文先頭に置く。特定の操作に限る注意は、その操作の説明に添える。

```markdown
> [!IMPORTANT]
> 【対象のバージョンや利用者】は、【更新による影響】があります。
> 【いつ、何をする必要があるか。自動移行ならその旨】
```

## アプリ内の更新案内

ファイル末尾の `hyco-update` コメントは1つだけ残し、JSON を1行で書く。アプリは本文よりこの値を優先する。本文と同じ変更を、Markdown 装飾を使わずに短く書く。

| キー | 値と表示先 |
| --- | --- |
| `important` | 通常は `false`。更新を特に推奨する理由がある場合だけ `true` にし、「推奨更新」バッジを表示する |
| `notice` | 冒頭の注意枠の要点を案内カードに表示する。対象者と必要な操作を残す。案内がなければ `""` |
| `features` | 「新機能」に表示する文字列の配列 |
| `fixes` | 「修正」に表示する文字列の配列 |
| `improvements` | 「最適化・改善」に表示する文字列の配列 |

配列は変更1件につき1要素とし、該当しない分類は `[]` にする。アプリは要素数を件数として表示する。
`notice` と全配列が空の場合は、`important` だけを指定しても本文の自動分類に戻る。JSON の読み取りに失敗した場合も同様。

過去の例として、`v1.3.x` では `v1.2.x` 以前の利用者に Android Keystore への自動移行と再ログイン不要の旨を案内し、更新を推奨した。この継続告知は `v1.4.0` で終了した。

## 公開前チェック

- [ ] 対象タグとファイル名が一致し、タグを付けるコミットにノートが含まれている。
- [ ] 前回公開版との差分と照合し、機能名、操作手順、対象端末、注意事項を確認した。
- [ ] `【…】` の仮文や空の見出しが残っていない。Markdown のプレビューで見出し、注意枠、画像を確認した。
- [ ] 末尾の JSON を解析でき、本文と案内の内容・件数・注意事項が一致する。
- [ ] [公開ワークフロー](../../.github/workflows/release.yml) が付けるリリース名、自動生成ノート、APK の入手方法、[使い方ガイド](../guide.md)、通常・非公開の報告先を重複させていない。
- [ ] **Obtainium 互換の APK 命名規則**: 公開 Release に添付する配布物は単一 APK とし、ファイル名 `HycoHyco-vX.Y.Z.apk` を維持する（Obtainium やアプリ内更新がタグと配布物を安定して解決するため）。
- [ ] リリースビルド（上限 60 分・再試行なし・Gradle キャッシュ読み取り専用）と公開ジョブ（上限 15 分・タグ別直列化・自動取消なし）が成功し、失敗要約成果物（`release-failure-summary-*`、7 日保持）と公開用成果物（`signed-release-*`）が分離されていることを確認する。
- [ ] **R8 `mapping.txt` 非公開保管**: ビルドと同一の `mapping.txt` が gzip 圧縮・`mapping-manifest-*.json` 生成・専用 Private リポジトリ `hycohyco-mappings` の同一タグ Release への非上書き保管・再取得照合まで成功し、公開 Release・Actions 成果物・ログに平文や対応表が含まれていないことを確認する。

## R8 `mapping.txt` の非公開保管と復元

[release.yml](../../.github/workflows/release.yml) の `build` ジョブは、正式版・プレリリースのいずれでも [r8_mapping_archive.py](../../.github/scripts/r8_mapping_archive.py) と [upload_r8_mapping.py](../../.github/scripts/upload_r8_mapping.py) を使い、署名済み APK と同じビルドの `app/build/outputs/mapping/release/mapping.txt` を決定的 gzip（`mtime=0`）で圧縮し、照合用マニフェスト（`mapping-manifest-<tag>-<apkSha256先頭12桁>.json`）と組にして専用 Private リポジトリ `hycohyco-mappings` の同一タグ Release に無期限保管する。暗号化ツール（`age` 等）や外部オブジェクトストレージは使わず、リポジトリの閲覧権限で保護する。

- 添付ファイルは `mapping-<tag>-<apkSha256先頭12桁>.txt.gz` と `mapping-manifest-<tag>-<apkSha256先頭12桁>.json` の組で管理し、既存の組は上書きしない。
- `mapping-manifest` には `tag`・`commit`・`versionName`・`versionCode`・`apkSha256`・`pgMapId`・`mappingSha256`・`r8Version` と整合性確認用の `mappingGzipSha256` 等を保存する（現在時刻は含めない）。
- `MAPPINGS_GITHUB_TOKEN` は保管ステップ（`mapping_archive`）だけに渡し、送信前に宛先形式・非公開設定（`private: true` かつ `visibility: "private"`）・ソースリポジトリとの分離・アーカイブ未済を確認する。
- 保管または送信後の再取得・展開照合が失敗すると `build` ジョブが失敗し、`publish` ジョブは実行されない。
- 平文 `mapping.txt`、`.txt.gz`、`mapping-manifest-*.json` は公開 Release、`signed-release-*`、`release-failure-summary-*`、CI ログ、Issue には絶対に含めない。

### 初期設定（利用者側で 1 回実施）

1. 同じオーナー配下に **Private** リポジトリ `hycohyco-mappings`（例: `stm7128/hycohyco-mappings`）を作成し、**Add a README** を選んで初期コミットを作成する。初回のタグ作成には既定ブランチのコミットが必要。公開（Public）や社内（Internal）にはしない。閲覧・共同編集できるメンバーは最小限に絞る。
2. GitHub の **Settings ＞ Developer settings ＞ Fine-grained tokens** で専用トークンを作成する。
   - **Repository access**: `Only select repositories` → `hycohyco-mappings` のみ。
   - **Repository permissions**: `Contents` を `Read and write`（`Metadata: Read-only` は自動付与）。その他の権限は付けない。
   - **Expiration**: 運用方針に沿った有効期限（例: 90 日〜1 年）を設定する。
3. 公開リポジトリ `HycoHyco` の **Settings ＞ Secrets and variables ＞ Actions** に次を登録する。
   - **Repository secret** `MAPPINGS_GITHUB_TOKEN`: 手順 2 の Fine-grained PAT。
   - **Repository variable** `MAPPINGS_REPOSITORY`: `<owner>/hycohyco-mappings`（例: `stm7128/hycohyco-mappings`）。
4. 必要に応じてプレリリースタグ等で `release.yml` を実行し、`hycohyco-mappings` の同一タグ Release に `.txt.gz` と `.json` の 2 ファイルが保管され、公開側には混入していないことを確認する。

### PAT の更新（ローテーション）

1. 有効期限が切れる前に、上記と同じ最小権限（`hycohyco-mappings` のみ、`Contents: Read and write`）で新しい Fine-grained PAT を発行する。
2. `HycoHyco` の `MAPPINGS_GITHUB_TOKEN` を新しい PAT に差し替える。
3. 次回のリリースビルドで `mapping_archive` ステップが成功したことを確認してから、旧 PAT を失効させる。

### 復元・照合・`retrace` 手順

1. 対象リリースの公開 APK の SHA-256 を確認し、`hycohyco-mappings` の同一タグ Release から先頭 12 桁が一致する 2 ファイル（`mapping-<tag>-<apk12>.txt.gz` と `mapping-manifest-<tag>-<apk12>.json`）をリポジトリルートの `.diagnostics/` 配下へ取得する（Git 除外対象）。
2. 展開と整合性照合を実行する。

```powershell
python -B .github/scripts/r8_mapping_archive.py verify `
  --mapping-gz .diagnostics/mapping-<tag>-<apk12>.txt.gz `
  --manifest .diagnostics/mapping-manifest-<tag>-<apk12>.json `
  --apk HycoHyco-<tag>.apk `
  --extract-to .diagnostics/mapping-restored.txt
```

3. 照合が成功したら、クラッシュ診断のテキストを `.diagnostics/trace.txt` に保存して `retrace` を実行する（別ビルドの対応表は使わない）。Android SDK に `cmdline-tools` がない場合は `build-tools\<ver>\lib\d8.jar` の `Retrace` も利用できる。

```powershell
java -cp "$env:ANDROID_HOME\build-tools\37.0.0\lib\d8.jar" `
  com.android.tools.r8.retrace.Retrace .diagnostics/mapping-restored.txt .diagnostics/trace.txt
```

4. 調査が終わったら、ローカルの `.diagnostics/`（ルート直下に置いた場合は `mapping-restored.txt` と `trace.txt`）を削除する。

### 失敗時の再試行と切り分け

- **設定不足・宛先誤指定**（`MAPPINGS_GITHUB_TOKEN` / `MAPPINGS_REPOSITORY` 未設定、形式不一致、ソースリポジトリ同一、オーナー不一致）: Secret または Variable を修正してから同じタグのワークフローを再実行する。
- **非公開設定・アーカイブ違反**: `hycohyco-mappings` が `Private` かつ非アーカイブであることを確認する。誤って作成した公開リポジトリには送信されない。
- **認証・権限失敗（HTTP 401 / 403）**: PAT の有効期限、対象リポジトリ選択、`Contents: Read and write` 権限を確認・更新して再実行する。
- **未完了アセット（HTTP 502 等）**: 同じタグの送信がすべて終了したことを確認する。専用 Private Release でエラーに示された名前と一致し、状態が `starter` かつ 0 バイトのものだけを手動削除して再実行する。状態が不明な場合や保管済みのファイルは削除しない。
- **一時通信障害・片方だけ保管済み**: 同じビルドであれば既存アセットを SHA-256 で照合して再利用し、未保管側のみを追加送信するため、そのまま再実行できる。
- **同名・別内容の衝突エラー**: 既存の組は上書きしない仕様のため中止される。`hycohyco-mappings` 側の既存マニフェストと手元の APK SHA-256 を比較し、別ビルドなら新しいパッチまたはプレリリースタグを発行してやり直す。

末尾の案内を変更する場合、最初の見出しに「不具合報告・機能要望」を残す。アプリが本文から変更点を抽出するときに、この文字列で読み取りを終える。

表示仕様を変更するときは [ReleaseNotesParser](../../app/src/main/java/com/github/stm7128/hycohyco/domain/model/AppUpdateInfo.kt)、[解析テスト](../../app/src/test/java/com/github/stm7128/hycohyco/domain/model/AppUpdateInfoTest.kt)、[更新案内シート](../../app/src/main/java/com/github/stm7128/hycohyco/ui/main/AppUpdateSheet.kt) を確認する。
