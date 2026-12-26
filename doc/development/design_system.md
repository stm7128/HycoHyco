# テーマ切替とデザインシステムの境界

[共通規約](../../AGENTS.md) と [デザインシステムの責務](../../app/src/main/java/com/github/stm7128/hycohyco/ui/designsystem/EGM.md) を確認する。HyperOS と Material You は同じ機能を提供し、設定変更時にアプリ全体が即座に切り替わるようにする。

## 設計・修正前に読む公式資料

[バージョンカタログ](../../gradle/libs.versions.toml) で導入版を確認する。テーマの実装やラッパーを触る前に対象の資料を読み、色、既定値、API、非推奨の移行先を確認する。両テーマに関係する部品では両方を照合する。

- HyperOS は `docs/miuix/` の `components/*.md`、`guide/*.md`、`demo/`。未配置なら `compose-miuix-ui/miuix` の導入版タグの `docs/` を取得し、対応する位置に置く。
- Material You は `docs/material3/` の `index.md`、`guide/*.md`、`components/*.md` と `android docs search`・`android docs fetch` を併用する。未配置なら Google Maven の導入版 `material3`・`material3-android` のソース JAR と Android CLI の公式資料からローカル参照資料を作成する。
- いずれもローカル限定。`.git/info/exclude` に `docs/miuix/` と `docs/material3/` を重複なく追記して除外し、資料をコミットしない。リポジトリの開発文書は単数形の `doc/` に置く。

## どこに置くか

| 変更対象 | 配置と境界 |
| --- | --- |
| テーマと汎用部品 | `ui/designsystem/` で `AppThemeMode.HYPER_OS` と `MATERIAL_YOU` を切り替える。既存の [共通部品](../../app/src/main/java/com/github/stm7128/hycohyco/ui/designsystem/components/EGM.md) を先に探す |
| 動画や通信に依存する部品 | `ui/common/` または `ui/common/video/`。デザインシステムからデータ層・機能パッケージを参照しない。テーマ設定以外の業務モデルを汎用部品に渡さない |
| 各画面と `player/gesture/` | `Hyco*`、`HycoIcons`、`HycoTheme.colors` を使う。シートとダイアログは既存のオーバーレイに接続し、戻る操作・表示中のテーマ切替も確認する |
| `ui/widget/` | Glance 専用。アプリ画面用のテーマ部品を持ち込まない |

## HyperOS のタブと選択背景

`HycoTabRow` は件数を含む最長の見出しからタブ幅を決める。Miuix 0.9.4 の `TabRow` と `TabRowWithContour` は初回の幅をスクロール量の計算に使い続けるため、幅の設定、表示領域の幅、画面密度、タブ数、枠の有無が変わったらタブ行を作り直す。選択位置へのスクロールは Miuix に任せる。選択の変更だけでは作り直さない。

幅の計算は `HycoTabsWidthTest`、ユーザー詳細で件数取得後に「フォロー中」の文字と選択背景の中心が揃うことは `HycoTabsAlignmentTest` で確認する。

## HyperOS ボトムシート内の入力欄（IME 競合の再発防止）

HyperOS の Miuix `OverlayBottomSheet`（`HycoModalBottomSheet`）はポータル描画の性質上、`onValueChange` から親 ViewModel の `StateFlow` 更新が戻ってくるまでの 1 フレーム遅延中に古い `value` が書き戻され、IME 変換・連続入力・カーソル位置が壊れることがある。

- `HycoModalBottomSheet` 内の `HycoTextField` には親 `StateFlow` の文字列を直接 `value` へ渡さず、シート内の同期 `MutableState<String>` で入力草稿を保持・更新する。
- `onValueChange` ではシート内の `MutableState<String>` を即座に更新した上で親のコールバックへ通知する。
- 親状態からの再同期は、シート再表示・対象切替・送信完了やクリア等の明示的タイミングのみに限定する（参考事例: `SettingsSearchSheet`・`CommentInputSheet`）。

## Stage 4 の確認

`ui/designsystem/` 外からの `top.yukonga.miuix.*`、`androidx.compose.material3.*`、`androidx.compose.material.icons.*` の直接利用を禁止する。完全修飾名も対象。直接の `androidx.compose.ui.window.Dialog`、`MaterialTheme.colorScheme`、固定青色 `0xFF0095FF`・`0xFF00C8FF` も禁止する。共通部品と色トークンを使う。

[隔離検査](../../.github/scripts/check_designsystem_quarantine.py) の禁止対象と代替候補を参照し、[検証手順](verification.md) に沿って既定の Stage 4 で検査する。UI の実機確認は利用者が行う。検査結果からテーマ間の見た目や操作感の一致を推定しない。
