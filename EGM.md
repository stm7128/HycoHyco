# HycoHyco の責務分担と共通の副作用

作業の入口は [開発規約](AGENTS.md) と [依頼別の案内](doc/00_overview.md)。各ディレクトリの `EGM.md` は、その範囲の責務、公開する機能、他の処理への影響を記す。ファイル単位の役割は [ソース索引](doc/FILE_GUIDE.md) で確認できる。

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

- **プロセス起動**でウィジェットの再生状態の監視と中断ダウンロードの復旧が始まる。画面を開く前にも処理が走る。
- **再生**では通常動画とショートが同じプレイヤーを使う。Surface の接続先、スリープタイマー、メディア通知、PiP、ウィジェット、終了時の再生位置保存を一緒に確認する。
- **ネットワークと認証**では HTTP クライアントや動画情報のキャッシュを共有する。ログイン用 WebView はセッション取得後に破棄し、アカウント切替時には送信前と応答の反映前に世代を確認する。
- **端末への保存**では設定と認証情報の DataStore、ライブラリの SQLite、ダウンロード本体、バックアップの範囲が異なる。削除、移行、復元時には DB とファイルの両方、画面キャッシュと変更通知を確認する。
