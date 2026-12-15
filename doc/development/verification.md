# 環境と検証手順

[共通規約](../../AGENTS.md) に従い、変更した範囲に応じて確認する。リポジトリ直下で実行し、失敗した検査と原因を記録する。

## 開発環境

- ローカルの検証、Android CI、リリースでは Gradle の実行に Temurin JDK 27 を使う。`JAVA_HOME` または個人の Gradle 設定 `org.gradle.java.home` で指定し、`./gradlew --version` で実行環境を確認する。Java と Kotlin のコンパイルターゲットは 17 に揃える。
- Android SDK は Git 管理外の `local.properties` の `sdk.dir` または `ANDROID_HOME` で指定する。端末接続が必要な場合は SDK の `platform-tools` を PATH に置く。個人環境の絶対パス、署名鍵、Cookie はコミットしない。
- [依存バージョン](../../gradle/libs.versions.toml) と [アプリのビルド設定](../../app/build.gradle.kts) で導入版を確認する。Kotlin、Compose、Koin、Ktor、kotlinx.serialization、Media3 を使用。設定と認証は DataStore、ライブラリは [SQLiteOpenHelper](../../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/HycoDatabaseHelper.kt) で管理する。
- Android CLI がある場合は `android-cli` スキルも利用する。Media3・Compose・PiP・戻る操作などの仕様は `android docs search "検索語"` で調べ、結果の URI を `android docs fetch` に渡す。使用中の版のソースと照合する。構成や成果物には `android describe`、専門スキルの確認には `android skills list`、必要な追加には `android skills add <skill-id>` を使う。インストールには `android install` または `adb install` を使い、端末操作の制限を守る。

## 作業別の確認

| 変更内容 | 確認すること |
| --- | --- |
| 読み取り専用 | 指定範囲の差分と既存成果物を調査する。成果物の確認と再実行を区別する |
| 文書のみ | 差分、相対リンク、見出し、規約の移管先、説明と実装の一致を確認する。無視対象の計画は別途読み戻す |
| コード・ビルド設定・検査スクリプト | Gradle ビルドに加え、変更を通るテストと該当検査を実行する。失敗したら原因を直し、最終変更後に再確認する |
| AndroidTest・端末依存経路 | `:app:compileDebugAndroidTestKotlin`、必要に応じ `:app:assembleDebugAndroidTest`。コンパイル・組み立てと端末上の合格を区別する |
| 横断変更・公開前 | 下記の CI 相当の検査に加えて、影響に応じて `:app:lintRelease` や AndroidTest の組み立てを行う。実機確認は独立して記録する |

## 実行例

Windows PowerShell では各コマンドの終了値を確認する。PowerShell 5.1 では `&&` を使わない。以下は Android CI の主要タスクを手元でまとめて実行する例。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease :app:compileDebugAndroidTestKotlin
if ($LASTEXITCODE -ne 0) { throw "Gradle 検証に失敗しました" }
python -m unittest discover -s .github/scripts -p "test_*.py"
if ($LASTEXITCODE -ne 0) { throw "検査スクリプトのテストに失敗しました" }
python .github/scripts/check_designsystem_quarantine.py
if ($LASTEXITCODE -ne 0) { throw "デザインシステムの隔離違反があります" }
```

macOS・Linux では `./gradlew` と `python3` を使う。対象を限定するときは、例えば `./gradlew :app:assembleDebug :app:testDebugUnitTest --tests '*LibraryCloudReloadFollowUpTest'` で対象名と実行件数を確認する。

[Android CI](../../.github/workflows/android-ci.yml) の300行検査は `app/src/main/java` が対象。規約はテストも含むので、手元では下記を使う。空行・コメントも数える。

```powershell
$over = Get-ChildItem app/src -File -Recurse -Filter *.kt | ForEach-Object {
    $count = [System.IO.File]::ReadAllLines($_.FullName).Length
    if ($count -gt 300) { "$($_.FullName) $count 行" }
}
if ($over) { throw ($over -join [Environment]::NewLine) }
```

コミット前は `git diff --check` と `git diff --cached --check` で差分を確認し、未追跡の追加ファイルも含めて対象を照合する。リリース手順は [リリースノート運用](../releases/README.md) を参照。

## 文書を更新した時の確認

リポジトリ直下から `python -B .github/scripts/check_documentation.py` を実行する。新しい参照先は先に Git の追跡対象に含める。検査は現在のファイル内容を読み、追跡外のファイル、削除、パスの大小文字違い、Kotlin 索引の漏れ・重複・古い行を報告する。

- 対象は開発規約、README、EGM、概要、引き継ぎ、開発手順、機能仕様、ソース索引、API 資料。本文中の相対リンク・画像と HTML の `href`・`src` を確認する。外部 URL、見出しの存在、コード例、説明内容の正確性は検査しない。見出しを変えたら目次と他の文書からの遷移も確認する。
- [ソース索引](../FILE_GUIDE.md) の Kotlin 行は、表の先頭列にバッククォートで囲んだパスを書く。単一フォルダの節は見出しのフォルダから、複数または指定なしの節はパッケージルートから解決する。変更後は `python -B -m unittest discover -s .github/scripts -p "test_check_documentation.py"` で検査自体の回帰を確認できる。

## 変更内容と CI の対応

`main`・`master` への push と、それらを対象にしたプルリクエストで同じ条件を使う。複数の変更があるときは、該当する検査をすべて実行する。

| 変更対象 | [Android CI](../../.github/workflows/android-ci.yml) | [文書・規約 CI](../../.github/workflows/docs-ci.yml) |
| --- | --- | --- |
| `app/`（EGM を除く）、Gradle 関連、`android-ci.yml` | 実行 | 実行 |
| README、EGM、掲載画像、検査スクリプト、その他のワークフローなど | 省略 | 実行 |
| `doc/assets/social-preview.png`、`.github/ISSUE_TEMPLATE/`、`.gitignore`、`keystore.properties.example` のみ | 省略 | 省略 |

文書・規約 CI はリンク先の削除も検出するため、README の掲載画像だけを変更したときも実行する。検査スクリプトの回帰テスト、外部 Action と Gradle 配布物の固定確認、デザインシステム隔離検査もここで実行する。

ビルド入力を新しいディレクトリに追加したときや、除外対象を文書から参照するようになったときは起動条件も見直す。`v*` タグの push と手動実行による[リリース](../../.github/workflows/release.yml)は独立している。
