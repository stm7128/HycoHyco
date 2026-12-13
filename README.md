<div align="center">
  <img src="doc/assets/app_icon.svg" width="96" alt="HycoHyco App Icon" />
  <h1>HycoHyco（ハイコハイコ）</h1>
  <p><strong>HyperOS × Material You 対応・完全ネイティブ Jetpack Compose 製 ニコニコ動画 Android クライアント</strong></p>
  <p>
    <a href="https://github.com/stm7128/HycoHyco/releases/latest">
      <img alt="Latest Release" src="https://img.shields.io/github/v/release/stm7128/HycoHyco?label=Download%20APK&color=007AFF&logo=github" />
    </a>
    <img alt="Android" src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?logo=android&logoColor=white" />
    <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white" />
    <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Native-4285F4?logo=jetpackcompose&logoColor=white" />
    <img alt="License" src="https://img.shields.io/badge/License-Apache--2.0-blue.svg" />
  </p>
  <p>
    <strong>👉 <a href="https://github.com/stm7128/HycoHyco/releases/latest">最新版の APK をダウンロード（GitHub Releases）</a></strong>
  </p>
  <p>
    <a href="#スクリーンショット">スクリーンショット</a> ・
    <a href="#主な機能">主な機能</a> ・
    <a href="#インストール">インストール</a> ・
    <a href="#技術スタック">技術スタック</a> ・
    <a href="#ビルド">ビルド</a> ・
    <a href="#不具合報告">不具合報告</a>
  </p>
</div>

---

## 概要

**HycoHyco** は、WebView 主体の重さを排し、再生・コメント弾幕・検索・マイリスト・オフライン保存までを **Jetpack Compose + Media3 + Ktor** で構築した完全ネイティブの非公式ニコニコ動画クライアントです（※ログイン時の 2FA / reCAPTCHA 通過のみ一時的な WebView を使用し、セッション取得後に即破棄します）。

> **名前の由来**: **HyperOS + niconico** を組み合わせた造語です。
>
> **開発スタイル**: 本プロジェクトは AI エージェントを活用した開発（要件・UX 設計と実機検証は作者が担当）で構築されています。AI 生成コードを含む前提でご利用・ご参照ください。

---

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

---

## 主な機能

- **HyperOS × Material You デュアルデザイン**
  - **HyperOS**（`miuix` 準拠 / Android 13+ ライブブラー）と **Material You**（Dynamic Color / AMOLED Pure Black）を設定から即座に切り替え可能。タブレット・折りたたみ向けの 2 ペイン表示や Xiaomi Super Island / Glance ウィジェットにも対応。
- **高機能ネイティブプレイヤー**
  - 無料会員でも使える **バックグラウンド再生・自動 PiP（小窓再生）**・ドラッグ可能なミニプレイヤー・再生キュー編集。
  - 上下スワイプでの全画面切替、全画面時の右側サイドパネル（概要 / コメント / 関連）、左右スワイプの輝度・音量調整や長押し 2.0x 倍速などのジェスチャー操作。
- **職人 CA（コメントアート）対応弾幕 & コメント**
  - `ue` / `shita` 固定や複数行 AA のレイアウト再現、再生追従コメント一覧（検索・抽出・並び替え対応）、ニコるヒートマップ波形、過去ログ日時指定取得、コメント / ニコる投稿、詳細な NG フィルター。
- **検索・ニコニコショート & コンテンツツリー**
  - 投稿日時・動画時間・最低再生数による詳細絞り込み検索と、`nicovideo.jp` / `nico.ms` / `nicovideo.gay` などの外部リンク直開きに対応。
  - `/shorts` の縦型連続再生＆縦型最適化弾幕、概要欄からの親作品・子作品（コンテンツツリー）表示、タグ一覧（大百科連携・追加/削除/ロック・一括編集）。
- **オフライン保存 & ライブラリ管理**
  - 動画・音声・弾幕コメントの一括／個別ローカル保存、保存一覧絞り込み＆圏外再生、設定からのキャッシュ手動整理に対応。
  - ログインなしでも視聴履歴・ローカルプレイリスト（名前変更・並び替え）を利用でき、ログイン時は公式マイリストの作成・編集・削除・あとで見る・フォロー新着・各種クラウド履歴も利用可能（認証情報は Android Keystore で暗号化保護 / 設定・履歴等の JSON バックアップ対応）。
- **Google Play Integrity API を必須としない設計**
  - HycoHyco はアプリ独自の利用条件として Google Play Integrity API による端末の整合性判定を要求しません。Google Play 開発者サービスが導入されていない環境や、一部のカスタム ROM でも利用できる場合があります。
  - ※ すべての端末・OS 環境での動作を保証するものではありません。ログイン認証（WebView）・ニコニコ公式側の仕様・端末設定によって一部機能が利用できない場合があります。

---

## インストール

- **対応環境**: Android 8.0（API 26）以上（ライブブラー効果は Android 13 以上）
- [**GitHub Releases（最新版）**](https://github.com/stm7128/HycoHyco/releases/latest) から `HycoHyco-v*.apk` をダウンロードしてインストールしてください（Release 版同士は上書き更新に対応）。
- **v1.4.0 以降のアプリ内更新**: 「設定 ＞ アプリ情報」や更新案内シートから APK を直接ダウンロードし、**標準インストーラー / Shizuku / Shevery / InstallerX Revived** を選んで適用できます。

---

## 技術スタック

| カテゴリ | 採用技術 |
| :--- | :--- |
| 言語 / UI | Kotlin / Jetpack Compose（`miuix` & Material 3） / Glance |
| メディア / 通信 | AndroidX Media3 (ExoPlayer / HLS / MediaSession) / Ktor / `kotlinx.serialization` |
| DI / 保存 / セキュリティ | Koin / Jetpack DataStore / SQLite / Android Keystore (AES-256-GCM) |

---

## ビルド

- **必要環境**: Java 17 以上 / Android SDK（`compileSdk = 37.1` / `minSdk = 26` / `targetSdk = 36`）
- `ANDROID_HOME` 環境変数またはルート直下の `local.properties`（`sdk.dir=...`）を設定し、以下でビルドします。
  ```bash
  ./gradlew assembleDebug
  ```
- リリースビルド・開発規約・全体構成: [AGENTS.md](AGENTS.md) / [doc/00_overview.md](doc/00_overview.md) / [doc/FILE_GUIDE.md](doc/FILE_GUIDE.md) / [doc/NICO_API_REFERENCE.md](doc/NICO_API_REFERENCE.md)

---

## 不具合報告

- **アプリ内から報告（推奨）**: 「設定 ＞ サポート・フィードバック ＞ 不具合を報告」から環境情報（OS / 機種 / バージョン等）付きで GitHub Issue を開けます。
- **GitHub から作成**: [不具合報告](https://github.com/stm7128/HycoHyco/issues/new?template=bug_report.yml) / [機能要望](https://github.com/stm7128/HycoHyco/issues/new?template=feature_request.yml) / [Issues 一覧](https://github.com/stm7128/HycoHyco/issues)
  ※ `user_session` 等の認証情報や個人情報は含めないようご注意ください。

---

## 免責事項・ライセンス

本ソフトウェアは個人開発の非公式サードパーティ製クライアントであり、株式会社ドワンゴおよび「ニコニコ動画」公式サービスとは一切関係ありません。仕様変更等により一部または全部の機能が動作しなくなる場合があり、利用・再配布はすべて自己責任でお願いします。

ライセンス: [Apache License 2.0](LICENSE)
