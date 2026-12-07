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
    <a href="#ダウンロード--インストール">インストール方法</a> ・
    <a href="#主な機能">主な機能</a> ・
    <a href="#技術スタック">技術スタック</a> ・
    <a href="#ビルド環境手順">自分でビルドする</a> ・
    <a href="#不具合報告機能要望">不具合報告・要望</a>
  </p>
</div>

---

## 概要

**HycoHyco** は、WebView 主体の動作の重さを排し、動画視聴からコメント弾幕・検索・マイリスト・オフライン保存までを **Jetpack Compose + Media3 (ExoPlayer) + Ktor** の完全ネイティブ実装で構築した非公式ニコニコ動画クライアントです（※アカウントログイン時の 2FA / reCAPTCHA 通過のみ一時的な WebView 認証を使用し、セッション取得後に即座に破棄します）。

**HyperOS（miuix）** と **Material You（Material 3 / Dynamic Color）** のデュアルデザインシステムを備え、設定画面からアプリ全体のデザインを即座に切り替えられます。

> **名前の由来**: **HyperOS + niconico** を組み合わせた造語です（いい名前が思いつかなかったため、ストレートに名付けました）。
>
> **開発スタイルについて**: 本プロジェクトは **AI エージェントを活用したバイブコーディング（AI 支援開発）** によって構築されています（要件・UX 方針の決定、実機での動作確認およびフィードバックは作者が行っています）。AI 生成コードが含まれることを明示したうえで公開していますので、その点をご理解のうえご利用・ご参照ください。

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
      <sub><b>ニコニコショート</b><br />9:16 縦型連続再生＆弾幕</sub>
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
      <img src="doc/assets/screenshots/settings_material_you.jpg" width="210" alt="設定画面 (Material You / M3 Expressive)" /><br />
      <sub><b>設定（Material You）</b><br />M3 Expressive × セグメントカード</sub>
    </td>
  </tr>
</table>

<p>
  <img src="doc/assets/screenshots/fullscreen_sidepanel.jpg" width="660" alt="全画面再生と右側サイドパネル（概要・親作品/子作品・コメント）" /><br />
  <sub><b>全画面プレイヤー ＋ サイドパネル</b>（CA/AA 弾幕再現 ＆「概要 / コメ / 関連」＋ 親作品・子作品表示）</sub>
</p>

</div>

---

## ダウンロード & インストール

ビルド環境を用意しなくても、GitHub Releases で配布している署名済み APK からそのままインストールできます。

### 動作要件
- **対応 OS**: Android 8.0（API 26）以上
- **ライブブラー効果**: Android 13（API 33）以上で自動有効化（Android 12 以下は半透明フォールバックで動作）

### インストール手順
1. [**GitHub Releases（最新版）**](https://github.com/stm7128/HycoHyco/releases/latest) を開きます。
2. `Assets` にある **`HycoHyco-v*.apk`** をタップして端末へダウンロードします。
3. ダウンロードした APK ファイルを開きます。
   - 「不明なアプリのインストール」を許可する確認が出た場合は、ブラウザまたはファイルアプリの許可を ON にして続行してください。
4. インストール後、アプリを起動して初期テーマ（**HyperOS** / **Material You**）を選択すればすぐに利用できます。
   - ログインなしでも動画再生・コメント表示・検索・ローカル視聴履歴／プレイリストが利用可能です。
   - 公式マイリスト・あとで見る・フォロー新着・コメント投稿・ニコる等を使う場合は、設定画面からニコニコアカウントでログインしてください。

> **アップデートのヒント**: Release 版同士であれば、新しい APK をダウンロードしてそのまま上書きインストールできます（ローカルビルドしたデバッグ版から切り替える場合のみ、事前にアンインストールが必要です）。

---

## 主な機能

- **デュアルデザインシステム & 大画面対応**
  - **HyperOS モード**（`compose-miuix-ui/miuix` 準拠：スクワークルカード、2 段階スナップシート、API 33+ クロームライブブラー＆端までスクロール、`#000000` ダーク基調）と **Material You モード**（M3 Expressive セグメントカード、Dynamic Color、AMOLED Pure Black 切替）をいつでも切り替え可能
  - 横画面・折りたたみ・タブレット向け **2ペインレイアウト**
  - Android 14+ 予測型「戻る」ジェスチャー（`PredictiveBackHandler`）による滑らかなプレイヤー縮小
- **高機能ネイティブプレイヤー & システム連携**
  - Media3 (ExoPlayer) による HLS ストリーミング再生・画質切替（Wi-Fi / モバイル通信別初期画質）・再生速度調整・スリープタイマー・音声共存再生
  - **縦画面 ⇔ 全画面スワイプ & 全画面サイドパネル**: 画面中央の上下スワイプで縦画面と全画面をスムーズに切り替え、全画面のまま右側から **「概要 / コメ / 関連」** パネルを展開可能
  - **バックグラウンド再生 & PiP（小窓再生）**: 無料会員でもバックグラウンド再生 / PiP 対応、ニコニコ大百科・外部リンク遷移時の自動 PiP 小窓化、Xiaomi HyperOS Super Island（Focus Notification）＆ Glance ホームウィジェット対応
  - **マルチタスク小窓（ミニプレイヤー）**: 下スワイプ縮小／ドラッグ移動可能なフローティング再生バー
  - **ジェスチャー操作**: 左右端上下スワイプによる輝度・音量調整、ダブルタップシーク（秒数カスタマイズ）、長押し 2.0x 倍速再生（上部コンパクトピル HUD）、画面スリープ防止（`keepScreenOn`）
  - **前回の続きから再生（レジューム再生）** の ON/OFF 切り替え（明示的な `?from=` タイムスタンプジャンプや視聴履歴記録は独立して維持）
- **120fps CA（コメントアート）対応 弾幕描画エンジン & コメントログ**
  - `16:9`（ショート時は `9:16`）仮想キャンバス座標系とゼロアロケーション Compose `Canvas` による滑らかな描画
  - 黒・暗色コメントの自動白縁取り、不透明度・サイズ・速度・表示領域カスタマイズ、ニコるヒートマップ波形、再生時間自動追従コメント一覧、過去ログ日時指定取得、コメント投稿 / 削除 / ニコる送信
  - 高度な NG フィルター（NG スコア閾値・正規表現・NG ワード・NG ユーザー ID・184 非表示）
- **ニコニコショート・コンテンツツリー・タグ連携**
  - `/shorts/ssXXXX` の縦型 `VerticalPager` 連続再生、縦型最適化弾幕、投稿者ページのショート一覧タブ（リスト表示）＆連続キュー再生
  - 動画概要欄での **親作品・子作品（コンテンツツリー）** プレビュー＆タブ付きページング一覧
  - タグ一覧表示、ロックアイコン・大百科「百」バッジ、タグ検索ジャンプ、タグ追加・削除
- **探索・操作メニュー・ライブラリ・完全オフライン保存・バックアップ**
  - **動画カード統一操作メニュー**: 全一覧の動画カードで長押しおよび右上の `⋮` メニューから「次に再生」「キューに追加」「プレイリスト追加」「オフライン保存」「共有」などを共通シートで操作可能
  - おすすめタブ・ランキング（期間切替）・フォロー新着タイムライン・検索（動画 / タグ / ユーザー無限スクロール・履歴・ピン留め）・Pull-to-Refresh・各種 Deep Link（動画 / ショート / ユーザー / マイリスト / シリーズ）
  - 動画（映像+音声）・音声のみ・弾幕コメント一式のローカル HLS 結合オフライン保存＆圏外再生
  - ログイン不要の無制限ローカルプレイリスト＆ローカル視聴履歴
  - ログイン時の公式マイリスト・あとで見る・フォロー新着・投稿者フォロー・各種クラウド履歴（視聴・いいね！・ニコられた・ニコった）対応
  - 設定・プレイリスト・視聴履歴・検索履歴・NG ルールの **JSON 一括エクスポート / インポート**
- **セキュリティ & プライバシー保護**
  - ログイン認証セッション（`user_session` 等）を **Android Keystore（AES-256-GCM）** で暗号化して専用 DataStore へ分離保存し、クラウドバックアップおよび端末間転送の対象から除外
  - 認証用 WebView のログ出力抑止・終了時キャッシュ/Cookie 破棄・許可スキーム制限、および外部リンク/Cookie 検証・MediaSession 接続制限を実装

---

## 技術スタック

| カテゴリ | 採用技術 |
| :--- | :--- |
| ビルドツール | AGP `9.5.3`（Built-in Kotlin） / Gradle `9.9.3` |
| 言語 / UI | Kotlin `2.5.0` / Jetpack Compose（BOM `2026.12.00`） |
| デザインシステム | `top.yukonga.miuix.kmp:miuix-*` `0.9.4` / Material 3 `1.5.0`（Expressive） |
| メディア再生 | AndroidX Media3 (ExoPlayer / HLS / MediaSession) `1.11.1` |
| 通信 / シリアライズ | Ktor Client `3.6.2` + `kotlinx.serialization` `1.13.0` |
| DI / ローカル保存 | Koin `4.2.2` / Jetpack DataStore `1.3.0` / SQLite |
| ウィジェット | Jetpack Compose Glance `1.2.0` |

---

## ビルド環境・手順

自分でソースコードからビルドしたい場合は以下の手順で行えます。

### 必要環境
- **JDK**: Java 17 以上（`JAVA_HOME` 環境変数を設定、またはユーザーの `~/.gradle/gradle.properties` で指定）
- **Android SDK**: `compileSdk = 37.1` / `minSdk = 26` / `targetSdk = 36`

### ビルド手順

1. リポジトリをクローンします。
   ```bash
   git clone https://github.com/stm7128/HycoHyco.git
   cd HycoHyco
   ```
2. Android SDK のパスを設定します（環境変数 `ANDROID_HOME` を設定するか、ルート直下に `local.properties` を作成）。
   ```properties
   sdk.dir=/path/to/Android/Sdk
   ```
3. デバッグ APK をビルドします。
   ```bash
   ./gradlew assembleDebug
   ```
   生成された APK は `app/build/outputs/apk/debug/app-debug.apk` に出力されます。

### 署名付き Release APK のビルド（R8 有効）
- [keystore.properties.example](keystore.properties.example) をルート直下に `keystore.properties` としてコピーし、署名キーストア（`.jks`）とパスワードを設定したうえで実行します（いずれも `.gitignore` 対象）。
  ```bash
  ./gradlew assembleRelease
  ```
- GitHub Actions で自動リリースする場合は、リポジトリの Secrets に `ANDROID_KEYSTORE_BASE64` / `ANDROID_KEYSTORE_PASSWORD` / `ANDROID_KEY_ALIAS` / `ANDROID_KEY_PASSWORD` を登録し、必要に応じて `doc/releases/<タグ名>.md` を配置したうえで `v*` タグ（例: `v1.3.0`）を Push すると [.github/workflows/release.yml](.github/workflows/release.yml) が起動します。

> **開発ガイドライン**: 1 ソースファイル 300 行以内・Clean Architecture（`data/`・`domain/`・`player/`・`ui/`）で設計されています。詳細は [AGENTS.md](AGENTS.md) および [doc/00_overview.md](doc/00_overview.md) を参照してください。

---

## ドキュメント

- [doc/00_overview.md](doc/00_overview.md): プロジェクト全体構成・アーキテクチャ概要
- [doc/FILE_GUIDE.md](doc/FILE_GUIDE.md): 全ソースファイル・モジュール解説リファレンス
- [doc/NICO_API_REFERENCE.md](doc/NICO_API_REFERENCE.md): ニコニコ動画 API 解析リファレンス

---

## 不具合報告・機能要望

バグ報告・表示崩れ・改善要望は GitHub Issues にて受け付けています。

- **アプリ内から報告する（推奨）**:
  - アプリの **「設定 ＞ サポート・フィードバック ＞ 不具合を報告」** を開くと、アプリバージョン・Android OS・機種名・デザインシステムが自動入力された状態で報告フォームを開けます。
  - 環境情報だけをコピーしたい場合は「報告用の環境情報をコピー」も利用できます。
- **ブラウザから直接作成する**:
  - [🐛 不具合報告フォーム（Bug Report）](https://github.com/stm7128/HycoHyco/issues/new?template=bug_report.yml)
  - [✨ 機能要望フォーム（Feature Request）](https://github.com/stm7128/HycoHyco/issues/new?template=feature_request.yml)
  - [🔍 既存の Issue 一覧・検索](https://github.com/stm7128/HycoHyco/issues)

> ※ 投稿時は `user_session` などの認証情報や個人情報を含めないようご注意ください。

---

## 免責事項

- 本ソフトウェアは **個人の趣味・技術検証として開発された非公式サードパーティ製クライアント** であり、株式会社ドワンゴおよび「ニコニコ動画」公式サービスとは一切関係ありません。
- 外部サービスの仕様変更等により一部または全部の機能が動作しなくなる場合があります。
- 本ソフトウェアの利用および再配布はすべて自己責任にて行ってください。

---

## ライセンス

[Apache License 2.0](LICENSE)
