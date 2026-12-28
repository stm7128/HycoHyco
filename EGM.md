# HycoHyco の責務分担と共通の副作用

作業の入口は [開発規約](AGENTS.md) と [依頼別の案内](doc/00_overview.md)。各ディレクトリの `EGM.md` は、その範囲の責務、ファイル単位の役割・公開インターフェース、他の処理への影響を記す。

## どこに責務を置くか

| 境界 | 担当すること |
| --- | --- |
| [アプリ起動](./app/src/main/java/com/github/stm7128/hycohyco/EGM.md)・[依存性注入](./app/src/main/java/com/github/stm7128/hycohyco/di/EGM.md) | `HycoHycoApp` が Koin を起動する。プロセスで共有するオブジェクトと画面ごとの ViewModel の寿命は DI 定義で確認する。 |
| [ドメイン](./app/src/main/java/com/github/stm7128/hycohyco/domain/EGM.md) | モデル、Repository 契約、セッション判定、オフライン再生の解決。画面や通信の実装に依存させない。 |
| [データ](./app/src/main/java/com/github/stm7128/hycohyco/data/EGM.md) | Repository の実装、HTTP、DTO、永続化、バックアップ、ダウンロードとアプリ更新。UI や Compose を持ち込まない。 |
| [プレイヤー](./app/src/main/java/com/github/stm7128/hycohyco/player/EGM.md) | 再生エンジン、セッション、通知、タイマー、弾幕、ジェスチャー。通知タップ先として `HycoPlaybackService` が `MainActivity` を参照する。 |
| [画面](./app/src/main/java/com/github/stm7128/hycohyco/ui/EGM.md) | ViewModel が状態とイベントを管理し、画面が状態を表示する。テーマ固有の部品はデザインシステムに集約し、ウィジェットには Glance を使う。 |
| [共通処理](./app/src/main/java/com/github/stm7128/hycohyco/util/EGM.md) | ネットワーク種別、ログ、ログイン用 WebView の Cookie 消去。 |

## 変更時に利用先まで確認すること

- **プロセス起動**でクラッシュ診断の初期化、ウィジェットの再生状態監視、中断ダウンロードの復旧、弾幕互換フォントの非同期初期化（`DanmakuFontRegistry.initializeAsync`）・一時ファイル清掃（`cleanupTempFiles`）、および SAF 自動バックアップのスケジュール整合（`WorkManagerAutoBackupScheduler.syncSchedule`）が始まる。画面を開く前にも処理が走る。
- **再生**では通常動画とショートが同じプレイヤーを使う。Surface の接続先、スリープタイマー、メディア通知、PiP、ウィジェット、終了時の再生位置保存を一緒に確認する。
- **ネットワークと認証**では HTTP クライアントや動画情報のキャッシュを共有する。ログイン用 WebView はセッション取得後に破棄し、アカウント切替時には送信前と応答の反映前に世代を確認する。
- **端末への保存**では設定と認証情報の DataStore、ライブラリの SQLite、ダウンロード本体、バックアップの範囲が異なる。削除、移行、復元時には DB とファイルの両方、画面キャッシュと変更通知を確認する。

## Subdirectories & System Boundaries

- `app`: [./app/EGM.md](./app/EGM.md) - Android アプリケーション Gradle モジュール（`:app`）。`main` / `debug` / `test` / `androidTest` ソースセット、ProGuard / R8 設定、およびビルド構成。
- `site`: [./site/EGM.md](./site/EGM.md) - GitHub Pages 向け静的紹介サイト（テーマ切替・ライトボックス・最新タグ軽量補完）。

## Global Invariants

- ソースファイル（テスト含む）は 1 ファイル 300 行以内とする（`check_kotlin_boundaries.py` で検査）。
- `domain` は `data` / `ui` / Android SDK に依存せず、`data` は `ui` / Compose に依存しない。`ui/designsystem/` 外での Miuix・Material 3・Material Icons の直接参照を禁止する（`check_designsystem_quarantine.py` で検査）。
- WebView は公式アカウントログインフロー（`https://account.nicovideo.jp/login`）限定で、セッション抽出後に即時破棄する。

## Global Side Effects

- 共有 Ktor / OkHttp クライアントによるニコニコ Web API・Domand HLS・GitHub Releases API 通信。
- Preferences DataStore（設定・認証情報・NG・テーマ）、SQLite DB（ライブラリ・視聴統計・同期状態・ダウンロード記録）、`noBackupFilesDir/crash_diagnostics/`、`cacheDir/updates/`、およびアプリ専用ストレージ上のオフラインメディアへの永続化。
- フォアグラウンド `HycoPlaybackService`、`OfflineDownloadService`、WorkManager 定期同期ジョブ（`hyco_watch_history_periodic_sync`）、WorkManager 定期自動バックアップジョブ（`hyco_auto_backup_periodic`・SAF 保存先への JSON 書き出し）、および Glance ウィジェット状態の更新。

## System Verification

- Run: `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`
- Run: `python .github/scripts/check_designsystem_quarantine.py`
- Run: `python .github/scripts/check_kotlin_boundaries.py`
- Run: `python .github/scripts/check_documentation.py`
