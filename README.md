<div align="center">
  <img src="doc/assets/app_icon.svg" width="80" alt="" />
  <h1>HycoHyco（ハイコハイコ）</h1>
  <p><strong>Android 向けの非公式ニコニコ動画クライアント</strong></p>
  <p>動画をコメントごと保存して圏外で見たり、PC で見ていた動画の続きをスマホで再生したりできます。</p>
  <p>
    <a href="https://github.com/stm7128/HycoHyco/releases/latest"><img alt="最新リリースを開く" src="https://img.shields.io/github/v/release/stm7128/HycoHyco?label=APK&amp;color=007AFF&amp;logo=github" /></a>
    <img alt="Android 8.0 以上" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" />
    <a href="LICENSE"><img alt="Apache License 2.0" src="https://img.shields.io/badge/License-Apache--2.0-blue.svg" /></a>
  </p>
  <p><strong><a href="https://github.com/stm7128/HycoHyco/releases/latest">最新版の APK を入手</a></strong>　·　<a href="https://github.com/stm7128/HycoHyco/releases">更新履歴</a>　·　<a href="#不具合報告">不具合報告・機能要望</a></p>
</div>

**初めての方へ**　[最新リリース](https://github.com/stm7128/HycoHyco/releases/latest)の下部にある **Assets** で、末尾が **`.apk`** のファイルを選びます。`Source code` は開発用です。

[使い方ガイド](doc/guide.md) ・ [インストールと更新](#インストール) ・ [主な機能](#主な機能) ・ [よくある質問](#よくある質問) ・ [開発者向け](#開発者向け)

## スクリーンショット

<div align="center">

<table>
  <tr>
    <td align="center">
      <img src="doc/assets/screenshots/home_hyperos.jpg" width="210" alt="ホーム・ランキング (HyperOS)" /><br />
      <sub><b>ホーム・ランキング</b><br />HyperOS × ライブブラー</sub>
    </td>
    <td align="center">
      <img src="doc/assets/screenshots/player_portrait.jpg" width="210" alt="動画再生・コメントログ" /><br />
      <sub><b>縦画面プレイヤー</b><br />CA 弾幕・タグ大百科・追従コメント</sub>
    </td>
    <td align="center">
      <img src="doc/assets/screenshots/shorts_vertical.jpg" width="210" alt="ニコニコショート縦型再生" /><br />
      <sub><b>ニコニコショート</b><br />縦型連続再生＆弾幕</sub>
    </td>
  </tr>
</table>

</div>

<details>
<summary>全画面再生・投稿者プロフィール・Material You の設定画面を見る</summary>

<div align="center">


<table>
  <tr>
    <td align="center">
      <img src="doc/assets/screenshots/user_sheet_m3.jpg" width="210" alt="投稿者詳細シート (Material You)" /><br />
      <sub><b>ユーザー詳細シート</b><br />動画・ショート・シリーズ・並び替え</sub>
    </td>
    <td align="center">
      <img src="doc/assets/screenshots/settings_material_you.jpg" width="210" alt="設定画面 (Material You)" /><br />
      <sub><b>設定（Material You）</b><br />Dynamic Color × セグメントカード</sub>
    </td>
  </tr>
</table>

<p>
  <img src="doc/assets/screenshots/fullscreen_sidepanel.jpg" width="660" alt="全画面再生と右側サイドパネル（概要・親作品/子作品・コメント）" /><br />
  <sub><b>全画面プレイヤー ＋ サイドパネル</b>（CA/AA 弾幕再現 ＆「概要 / コメ / 関連」＋ 親作品・子作品表示）</sub>
</p>

</div>
</details>

## インストール

1. **Android 8.0 以上**の端末で[最新リリース](https://github.com/stm7128/HycoHyco/releases/latest)を開きます。
2. **Assets** から `HycoHyco-v` で始まる APK（例：`HycoHyco-v1.9.0.apk`）をダウンロードします。
3. ダウンロードした APK を開き、端末の案内に従ってインストールします。

**すでに使っている方**　v1.4.0 以降は「設定 ＞ サポート・フィードバック ＞ アップデートを確認」から更新できます。GitHub で配布しているリリース版同士なら、最新の APK を開いて上書き更新もできます。

## 主な機能

| やりたいこと | できること |
| --- | --- |
| 動画を探す | 投稿日・長さ・再生数で検索を絞り込み、投稿者のプロフィールから動画やシリーズをたどれます。親作品・子作品やタグの大百科も開けます。 |
| 続けて見る | 再生キューを編集したり、ニコニコショートを縦にスワイプして連続再生したりできます。 |
| 別のアプリを使いながら見る | バックグラウンド再生と小窓再生（PiP）に対応。アプリ内ではミニプレイヤーを移動できます。 |
| コメントを楽しむ | 固定コメントや複数行のコメントアートを表示。再生に合わせて流れる一覧から検索でき、過去ログ、NG 設定、コメント投稿、ニコるにも対応しています。 |
| 圏外で見る | 動画・音声・コメントを個別またはまとめて保存し、ダウンロード済みの動画に絞って探せます。 |
| 前に見た動画を探す | 端末履歴をタイトル・投稿者名・動画 ID で検索し、視聴日時や再生の進み具合で並べ替えられます。 |
| 見た目を変える | 設定で HyperOS と Material You を切り替えられます。タブレットや折りたたみ端末では 2 ペイン表示にも対応しています。 |

<details>
<summary>再生操作や表示のカスタマイズを詳しく見る</summary>

- **全画面再生**　上下スワイプで全画面表示を切り替え、右側のパネルで概要・コメント・関連動画を確認できます。輝度や音量の調整、長押しでの 2 倍速再生にも対応しています。
- **コメント**　ニコるの多い場面をヒートマップで確認したり、日時を指定して過去ログを取得したりできます。
- **端末との連携**　ホーム画面のウィジェットや Xiaomi Super Island に対応しています。HyperOS スタイルのライブブラーは Android 13 以上で利用できます。

</details>

## よくある質問

[コメント付きで保存する](doc/guide.md#オフライン保存) ・ [履歴の削除範囲を確認する](doc/guide.md#履歴の削除)

### ログインは必要ですか？

端末の視聴履歴やローカルプレイリストはログインなしで使えます。ニコニコにログインすると、公式マイリスト、あとで見る、フォロー新着、クラウド視聴履歴も利用できます。

### PC で見た動画の続きから再生するには？

ログイン後、「ライブラリ ＞ 履歴 ＞ 端末履歴」で「取り込み」を押します。履歴が空なら「クラウドから取り込む」を選びます。クラウドに再生位置が残っていれば、続きから再生できます。

「設定 ＞ 視聴履歴の同期」で起動時または定期的な自動取り込みを選べます。初期設定はオフです。取り込んだ履歴はアカウントごとに保存され、端末で直接見た履歴はアカウント間で共通です。

### 更新に特別なアプリは必要ですか？

標準インストーラーを使えます。「設定 ＞ サポート・フィードバック ＞ アップデート適用方式」では Shizuku、Shevery、InstallerX Revived も選べます。

### Google Play 開発者サービスがない端末でも使えますか？

HycoHyco は Google Play Integrity API による端末の整合性判定を要求しません。カスタム ROM を含め、端末環境やログイン時の WebView、ニコニコ側の仕様によっては一部の機能が利用できない場合があります。

## 不具合報告

認証情報の漏えいなど、セキュリティ上の問題は[非公開で報告してください](SECURITY.md)。

[既存の報告を探す](https://github.com/stm7128/HycoHyco/issues?q=is%3Aissue) ・ [不具合を報告する](https://github.com/stm7128/HycoHyco/issues/new?template=bug_report.yml) ・ [機能を提案する](https://github.com/stm7128/HycoHyco/issues/new?template=feature_request.yml)

アプリを開ける場合は「設定 ＞ サポート・フィードバック ＞ 不具合を報告」が便利です。アプリのバージョン、Android バージョン、機種名、デザイン設定がフォームに入ります。どの画面で何をしたときに起きたかを書き添えてください。

> [!IMPORTANT]
> Issue は公開されます。本文や添付画像に、アカウント情報、Cookie（`user_session` など）、個人情報が写り込んでいないか確認してください。

## 開発者向け

[開発規約](AGENTS.md) ・ [機能別の案内](doc/00_overview.md) ・ [環境と検証手順](doc/development/verification.md)

HycoHyco は HyperOS と niconico を組み合わせた名前です。作者が要件・UX 設計と実機検証を担当し、コードの実装には AI エージェントを使用しています。AI 生成コードを含む前提でご利用・ご参照ください。

### 技術スタック

| カテゴリ | 採用技術 |
| :--- | :--- |
| 言語 / UI | Kotlin / Jetpack Compose（`miuix` & Material 3） / Glance |
| メディア / 通信 | AndroidX Media3 (ExoPlayer / HLS / MediaSession) / Ktor / `kotlinx.serialization` |
| DI / 保存 / セキュリティ | Koin / Jetpack DataStore / SQLite / Android Keystore (AES-256-GCM) |

通常の画面と通信には Compose と Ktor を使い、ニコニコ公式のログイン時だけ一時的に WebView を使用します。

### ビルド

Temurin JDK 27 と Android SDK（`compileSdk = 37.1` / `minSdk = 26` / `targetSdk = 37`）を用意し、`ANDROID_HOME` またはルートの `local.properties` にある `sdk.dir` を設定します。Java のコンパイルターゲットは 17 です。

リポジトリ直下で次のコマンドを実行します。

- Linux・macOS　`./gradlew assembleDebug`
- Windows（PowerShell）　`.\gradlew.bat assembleDebug`

## 免責事項・ライセンス

本ソフトウェアは個人開発の非公式サードパーティ製クライアントであり、株式会社ドワンゴおよび「ニコニコ動画」公式サービスとは一切関係ありません。仕様変更等により一部または全部の機能が動作しなくなる場合があり、利用・再配布はすべて自己責任でお願いします。

ライセンス: [Apache License 2.0](LICENSE)
