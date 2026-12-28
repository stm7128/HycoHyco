<div align="center">
  <img src="doc/assets/app_icon.svg" width="84" alt="" />
  <h1>HycoHyco（ハイコハイコ）</h1>
  <p><strong>Android 向けの非公式ニコニコ動画クライアント</strong></p>
  <p>120fps 弾幕再生・オフライン保存・視聴履歴同期・視聴統計まで、スマホでのニコニコ視聴を快適に。</p>
  <p>
    <a href="https://github.com/stm7128/HycoHyco/releases/latest"><img alt="最新リリースを開く" src="https://img.shields.io/github/v/release/stm7128/HycoHyco?label=APK&amp;color=007AFF&amp;logo=github" /></a>
    <a href="https://github.com/stm7128/HycoHyco/releases"><img alt="累計ダウンロード数" src="https://img.shields.io/github/downloads/stm7128/HycoHyco/total?label=Downloads&amp;color=34C759&amp;logo=github" /></a>
    <img alt="Android 8.0 以上" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" />
    <a href="LICENSE"><img alt="Apache License 2.0" src="https://img.shields.io/badge/License-Apache--2.0-blue.svg" /></a>
  </p>
  <p>
    <a href="https://github.com/stm7128/HycoHyco/releases/latest"><img alt="最新版の APK をダウンロード" src="https://img.shields.io/badge/%E6%9C%80%E6%96%B0%E7%89%88_APK_%E3%82%92%E3%83%80%E3%82%A6%E3%83%B3%E3%83%AD%E3%83%BC%E3%83%89-007AFF?style=for-the-badge&amp;logo=android&amp;logoColor=white" /></a>
    &nbsp;
    <a href="#obtainium-で更新を管理する"><img alt="Obtainium で入手" src="https://img.shields.io/badge/Obtainium_%E3%81%A7%E7%AE%A1%E7%90%86-6750A4?style=for-the-badge" /></a>
  </p>
  <p><a href="https://stm7128.github.io/HycoHyco/">紹介サイト</a>　·　<a href="https://github.com/stm7128/HycoHyco/releases">更新履歴</a>　·　<a href="doc/guide.md">使い方ガイド</a>　·　<a href="#インストール">インストール手順</a>　·　<a href="#不具合報告">不具合報告・機能要望</a></p>
</div>

> [!TIP]
> **初めての方へ**　[最新リリース](https://github.com/stm7128/HycoHyco/releases/latest)の下部にある **Assets** から `HycoHyco-v` で始まる **`.apk`** ファイルを選んでください（`Source code` は開発用です）。

> [!NOTE]
> **開発体制について（AI エージェント利用）**　HycoHyco は作者が要件・UX 設計・実機検証を担当し、**コードの実装は AI エージェントを用いて開発**しています。AI 生成コードを含むソフトウェアである点をご理解のうえご利用ください。

[スクリーンショット](#スクリーンショット) ・ [インストールと更新](#インストール) ・ [主な機能](#主な機能) ・ [よくある質問](#よくある質問) ・ [開発者向け](#開発者向け)

## スクリーンショット

<div align="center">
  <a href="doc/assets/screenshots/home_hyperos.jpg"><img src="doc/assets/screenshots/home_hyperos.jpg" width="30%" alt="VOCALOIDの週間ランキング" /></a>
  <a href="doc/assets/screenshots/player_portrait.jpg"><img src="doc/assets/screenshots/player_portrait.jpg" width="30%" alt="再生位置に合わせてコメントが流れる縦画面プレイヤー" /></a>
  <a href="doc/assets/screenshots/shorts_vertical.jpg"><img src="doc/assets/screenshots/shorts_vertical.jpg" width="30%" alt="縦長の動画に弾幕を重ねたニコニコショート" /></a>
  <br />
  <sub>ランキング　・　コメント付き再生　・　ニコニコショート</sub>
</div>

<details>
<summary>視聴統計・振り返り（ダッシュボード・時間帯／ジャンル分析）</summary>

<div align="center">
  <a href="doc/assets/screenshots/stats_dashboard.jpg"><img src="doc/assets/screenshots/stats_dashboard.jpg" width="36%" alt="期間別の合計視聴時間・連続視聴日数・日別アクティビティを表示した視聴統計ダッシュボード" /></a>
  &nbsp;
  <a href="doc/assets/screenshots/stats_rhythm_genre.jpg"><img src="doc/assets/screenshots/stats_rhythm_genre.jpg" width="36%" alt="時間帯別の視聴リズム、通常動画とショートの比率、ジャンル内訳ドーナツグラフ" /></a>
  <br />
  <sub>視聴統計ダッシュボード　・　時間帯リズム・ジャンル分析（サンプルデータ）</sub>
</div>

</details>

<details>
<summary>全画面再生・ミニプレイヤー・投稿者プロフィール</summary>

<div align="center">
  <a href="doc/assets/screenshots/fullscreen_sidepanel.jpg"><img src="doc/assets/screenshots/fullscreen_sidepanel.jpg" width="92%" alt="横画面で動画の右側にコメント一覧を表示し、再生中のコメントを強調している様子" /></a>
  <br />
  <sub>全画面のまま、右側のパネルで概要・コメント・関連動画を切り替えられます。</sub>
</div>

<div align="center">
  <a href="doc/assets/screenshots/mini_player.jpg"><img src="doc/assets/screenshots/mini_player.jpg" width="30%" alt="ランキングの右下に表示したミニプレイヤー" /></a>
  <a href="doc/assets/screenshots/creator_hyperos.jpg"><img src="doc/assets/screenshots/creator_hyperos.jpg" width="30%" alt="HyperOSで投稿者の動画を新しい順に表示した画面" /></a>
  <a href="doc/assets/screenshots/user_sheet_m3.jpg"><img src="doc/assets/screenshots/user_sheet_m3.jpg" width="30%" alt="Material Youで同じ投稿者のプロフィールと投稿動画を表示した画面" /></a>
  <br />
  <sub>ミニプレイヤー　・　投稿者プロフィール（HyperOS / Material You）</sub>
</div>

</details>

<details>
<summary>オフライン保存・ライブラリ・視聴履歴の同期</summary>

<div align="center">
  <a href="doc/assets/screenshots/offline_save.jpg"><img src="doc/assets/screenshots/offline_save.jpg" width="30%" alt="再生設定で弾幕と一緒に動画か音声を保存するメニュー" /></a>
  <a href="doc/assets/screenshots/library_downloads.jpg"><img src="doc/assets/screenshots/library_downloads.jpg" width="30%" alt="ライブラリのダウンロード一覧に表示される保存手順" /></a>
  <a href="doc/assets/screenshots/settings_history_sync.jpg"><img src="doc/assets/screenshots/settings_history_sync.jpg" width="30%" alt="視聴履歴を同期するタイミングとWi-Fi接続時のみの設定" /></a>
  <br />
  <sub>オフライン保存　・　ダウンロード一覧　・　履歴の同期</sub>
</div>

[動画を保存する手順](doc/guide.md#オフライン保存) ・ [ほかの端末の視聴履歴を取り込む手順](doc/guide.md#視聴履歴)

</details>

<details>
<summary>HyperOS と Material You の比較・弾幕の設定</summary>

<div align="center">
  <a href="doc/assets/screenshots/settings_hyperos.jpg"><img src="doc/assets/screenshots/settings_hyperos.jpg" width="30%" alt="HyperOSの外観とホーム画面の設定" /></a>
  <a href="doc/assets/screenshots/settings_material_you.jpg"><img src="doc/assets/screenshots/settings_material_you.jpg" width="30%" alt="Material Youの配色とダークモードの設定" /></a>
  <a href="doc/assets/screenshots/settings_danmaku.jpg"><img src="doc/assets/screenshots/settings_danmaku.jpg" width="30%" alt="弾幕の不透明度・文字サイズ・速度とNGフィルターの設定" /></a>
  <br />
  <sub>HyperOS　・　Material You　・　弾幕とNG設定</sub>
</div>

</details>

<details>
<summary>アプリ内更新・インストーラーの選択</summary>

<div align="center">
  <a href="doc/assets/screenshots/settings_updates.jpg"><img src="doc/assets/screenshots/settings_updates.jpg" width="30%" alt="HyperOSで表示したアップデートの確認間隔と適用方式" /></a>
  <a href="doc/assets/screenshots/installer_options.jpg"><img src="doc/assets/screenshots/installer_options.jpg" width="30%" alt="Material Youで標準インストーラー、Shizuku、Shevery、InstallerX Revivedから選ぶ画面" /></a>
  <a href="doc/assets/screenshots/update_sheet.jpg"><img src="doc/assets/screenshots/update_sheet.jpg" width="30%" alt="新機能と更新ボタンを表示したアップデート案内" /></a>
  <br />
  <sub>更新設定　・　適用方式の選択　・　更新案内</sub>
</div>

[更新手順を見る](doc/guide.md#更新するとき)

</details>

## インストール

1. **Android 8.0 以上**の端末で[最新リリース](https://github.com/stm7128/HycoHyco/releases/latest)を開きます。
2. **Assets** から `HycoHyco-v` で始まる APK（例：`HycoHyco-vX.Y.Z.apk`）をダウンロードします。
3. ダウンロードした APK を開き、端末の案内に従ってインストールします。

**すでに使っている方**　「設定 ＞ アップデート ＞ アップデートを確認」から直接更新でき、「設定 ＞ アップデート ＞ 更新履歴を見る」から直近の変更内容も確認できます。GitHub で配布しているリリース版同士なら、最新の APK を開いて上書き更新もできます。

### Obtainium で更新を管理する

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fadd%2Fhttps%3A%2F%2Fgithub.com%2Fstm7128%2FHycoHyco"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Obtainium で入手" height="54" /></a>

- **ワンクリック追加**　Obtainium をインストール済みの端末で上のバッジをタップすると、追加画面が開きます。
- **手動登録**　Obtainium の「アプリを追加」にリポジトリ URL `https://github.com/stm7128/HycoHyco` を入力して登録します。各リリースの単一 APK（`HycoHyco-vX.Y.Z.apk`）をそのまま取得できます。

## 主な機能

| やりたいこと | できること |
| --- | --- |
| 動画を探す | 投稿日・長さ・再生数で検索を絞り込み、お気に入りタグを巡回できる「タグウォッチ」、投稿者プロフィールからの動画・シリーズ閲覧、親作品・子作品や大百科リンクに対応しています。 |
| 続けて見る | 再生キューの編集、シークバーのサムネイルプレビュー、カスタム分数・延長・フェードアウト対応のスリープタイマー、ニコニコショートの縦スワイプ連続再生に対応しています。 |
| 別のアプリを使いながら見る | バックグラウンド再生と小窓再生（PiP）に対応。アプリ内ではミニプレイヤーを移動できます。 |
| コメントを楽しむ | 公式 Web プレイヤー準拠の描画で通常動画・ショートとも快適に再生。盛り上がり区間へのジャンプ、投稿者コメント・自コメの絞り込み、同時表示数上限・固定コメント切替、コメントフォント（Noto 互換パック・カスタム読み込み）、過去ログ、NG 設定、コメント投稿、ニコる、設定内の弾幕プレビューに対応しています。 |
| 視聴傾向を振り返る | 「設定」先頭の「視聴統計・振り返り」から、週・月・年・全期間の視聴時間グラフ、時間帯・曜日ヒートマップ、ジャンル・タグ分析、個人ランキング、全画面振り返りストーリーを確認できます。 |
| 圏外で見る | 動画・音声・コメントを個別またはまとめて保存し、ダウンロード済みの動画に絞って探せます。 |
| 前に見た動画を探す | 端末履歴をタイトル・投稿者名・動画 ID で検索し、視聴日時や再生の進み具合で並べ替えられます。 |
| 見た目と操作を整える | HyperOS と Material You の切替、ホーム上部タブの並び替え・表示切替、設定内検索、アニメーション付き操作ガイド、タブレット・折りたたみ端末向け 2 ペイン表示に対応しています。 |

<details>
<summary>再生操作や端末連携を詳しく見る</summary>

- **全画面再生**　上下スワイプで全画面表示を切り替え、右側のパネルで概要・コメント・関連動画を確認できます。輝度や音量の調整、長押しでの 2 倍速再生にも対応しています。
- **コメント**　コメントが集中する盛り上がり場面をシークバーのヒートマップで確認してジャンプしたり、日時を指定して過去ログを取得したりできます。
- **端末との連携**　ホーム画面のウィジェットや Xiaomi Super Island に対応しています。HyperOS スタイルのライブブラーは Android 13 以上で利用できます。

</details>

## よくある質問

[コメント付きで保存する](doc/guide.md#オフライン保存) ・ [履歴の削除範囲を確認する](doc/guide.md#履歴の削除) ・ [ホーム画面をカスタマイズする](doc/guide.md#ホーム画面のカスタマイズ)

### ログインは必要ですか？

端末の視聴履歴、ローカルプレイリスト、視聴統計はログインなしで使えます。ニコニコにログインすると、公式マイリスト、あとで見る、フォロー新着、クラウド視聴履歴も利用できます。

### PC で見た動画の続きから再生するには？

ログイン後、「ライブラリ ＞ 履歴 ＞ 端末履歴」で「取り込み」を押します。履歴が空なら「クラウドから取り込む」を選びます。クラウドに再生位置が残っていれば、続きから再生できます。

「設定 ＞ 視聴履歴の同期」で起動時または定期的な自動取り込みを選べます。初期設定はオフです。取り込んだ履歴はアカウントごとに保存され、端末で直接見た履歴はアカウント間で共通です。

### 更新に特別なアプリは必要ですか？

標準インストーラーを使えます。「設定 ＞ アップデート ＞ アップデート適用方式」では Shizuku、Shevery、InstallerX Revived も選べます。

### Google Play 開発者サービスがない端末でも使えますか？

HycoHyco は Google Play Integrity API による端末の整合性判定を要求しません。カスタム ROM を含め、端末環境やログイン時の WebView、ニコニコ側の仕様によっては一部の機能が利用できない場合があります。

## 不具合報告

認証情報の漏えいなど、セキュリティ上の問題は[非公開で報告してください](SECURITY.md)。

[既存の報告を探す](https://github.com/stm7128/HycoHyco/issues?q=is%3Aissue) ・ [不具合を報告する](https://github.com/stm7128/HycoHyco/issues/new?template=bug_report.yml) ・ [機能を提案する](https://github.com/stm7128/HycoHyco/issues/new?template=feature_request.yml)

アプリを開ける場合は「設定 ＞ サポート・フィードバック ＞ 不具合を報告」が便利です。アプリのバージョン、Android バージョン、機種名、デザイン設定がフォームに入ります。どの画面で何をしたときに起きたかを書き添えてください。任意の「設定 ＞ アプリ情報 ＞ クラッシュ診断」（初期オフ・端末内保存のみ・外部送信なし）を有効にしておくと、直近のエラー位置を確認・コピーできます。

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

### クレジット・帰属表記

- **動的背景シェーダー（このアプリについて画面）**: `HycoHeroEffectShaderApi33.kt` / `HycoHeroEffectBackground.kt` は、[compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix) 公式デモの動的背景シェーダー（`OS3_BG_FRAG` / `BgEffectConfig` / `BgEffectPainter`、[Apache License 2.0](LICENSE)）を引用・改変（デュアルテーマフォールバック、AMOLED 下部フェード、ライフサイクル／表示状態連動停止、`RuntimeShader` 例外保護を追加）して利用しています。

ライセンス: [Apache License 2.0](LICENSE)
