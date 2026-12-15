# 視聴履歴の取り込み・同期・検索

[依頼別の案内](../00_overview.md) ｜ [通信仕様](../NICO_API_REFERENCE.md#10-アカウント各種クラウド履歴-api-視聴いいねニコられたニコった)

クラウド視聴履歴（`GET /v2/users/me/watch/history`）を端末へ一方向に取り込み、既存の端末共通履歴と統合して検索・並び替え・絞り込み・再生再開に利用するための仕様と境界をまとめる。

## 1. クラウド視聴履歴 API 仕様（M70-0 確定事項）

対象エンドポイント: `GET https://nvapi.nicovideo.jp/v2/users/me/watch/history?limit={limit}&cursor={cursor}`

| 項目 | 現行コード観測・確認済み仕様 | 未確認事項・安全側の前提 |
| --- | --- | --- |
| `limit` | クライアント既定値は `30`。クエリパラメータで任意指定可能。 | サーバー側の上限値は実測未確認。同期時は安全側の固定上限（ページサイズ `50`、最大ページ数・最大件数・実行時間上限）を設定し、極端な値に依存しない。 |
| `nextCursor` | `data.nextCursor`（文字列、終端時は `null` または空文字）。次回リクエストの `cursor` にそのまま渡す。 | カーソル文字列の内部形式は不透明（opaque）とみなす。再訪検出（循環カーソル）を実装し、次回同期の開始点として保存・流用しない。 |
| `viewedAt` | ISO-8601 日時文字列（例: `2026-12-15T10:00:00+09:00`, `Z`）。`OffsetDateTime.parse` でタイムゾーンを解釈し epoch ミリ秒へ変換する。 | 秒未満の精度有無やタイムゾーン表記の揺れに備え、`OffsetDateTime` で解釈できない場合は「現在時刻」で代用せず `viewedAtEpochMs = null` として同期対象から除外（保留）する。 |
| 同一動画の再視聴 | 1 ページまたは複数ページ内に同一 `video.id` が複数回現れ得る（`itemId` は履歴アイテム単位）。 | `itemId` を動画主キーにせず `video.id` を動画キーとする。同期時は新しい `viewedAtEpochMs` の有効行へ統合する。 |
| 通常動画・ショート | `video.contentType`（`"long"` / `"short"`）または `video.id` の接頭辞 `ss` から判定する。 | `contentType` が欠落し `sm` 等の場合は `isContentTypeExplicit = false` として識別し、取り込み元の推測値に過度に依存しない。 |
| 削除済み・欠損 | `video == null` または `video.id.isBlank()` の要素が含まれ得る。 | `MISSING_VIDEO` / `BLANK_VIDEO_ID` として除外理由と変換前件数 `rawItemCount` を記録し、正常な空配列 `items: []` と `data`/`items` 欠損（エラー）を明確に区別する。 |
| 再生位置 | `item.playbackPosition` または `video.playbackPosition`（秒単位の `Double?`）。 | `null`・非有限値・負値・桁あふれは `hasPlaybackPosition = false` とし、`0.0` 秒と区別する。`0.0` 秒の扱いも既存の有効再生位置を上書き消去しない規則に従う。 |
| 並び順と保持期間 | 概ね新しい視聴順で返る想定だが、公式の厳密な順序保証・保持期間上限は未確認。 | 初回・明示再取り込みは終端まで走査する。差分同期でも順序の厳密保証に依存しない安全設計（境界重複または全ページ走査）を採る。 |

## 2. 保存構造と統合・削除規則（DB v8）

- **端末共通履歴 (`watch_history`)**: 従来どおり端末全体で共有し、ログイン前後で過去の端末履歴を特定アカウントへ帰属させない。`content_type` 列を追加し、旧履歴は `UNKNOWN` として保持する。
- **アカウント別取り込み履歴 (`imported_watch_history`)**: `(account_id, video_id)` を主キーとし、現在ログイン中のアカウント分だけを `WatchHistoryMerger` で端末共通履歴と統合して表示・再開位置解決に使う。
- **統合規則**: 同一 `video_id` は 1 行に統合し、視聴日時が新しい側を優先する（同時刻は端末優先）。クラウド側が新しい場合は有効な正の再生位置を採用（巻き戻し含む）し、位置欠損や曖昧な 0 秒で既存の有効位置を消さない。差分判定は欠損補完マージ後の全永続化フィールド（`imported_at` 等の管理情報を除く）で行い、同一内容の再適用時は更新 0 件として通知を抑止する。再開用の統合位置は共有 `watch_history` に転記しない。
- **削除と再取り込み防止 (`watch_history_tombstones` / `clear_cutoff_at`)**: 端末履歴からの単体・選択削除・全消去は確認時点で `WatchHistoryDeleteScope`（対象アカウント・ゲスト区別とセッション世代、非秘密）を固定し、DB 書き込み直前に `AccountSessionTracker` と照合する。`WatchHistorySyncStateDao` / `WatchHistorySyncDao` は API 26 以降の旧 SQLite 互換のため `INSERT OR IGNORE` + `account_id` 条件付き `UPDATE` で設定・結果・`clear_cutoff_at` を独立更新する。同時刻以下の履歴は再同期で復活せず、再視聴された新しい行のみ復活する。ニコニコ側のクラウド履歴は変更しない。

## 3. 検索・絞り込み・定期同期・バックアップ境界

- **検索・並び替え・絞り込み**: 端末履歴タブ内で `WatchHistoryQueryEngine` が NFKC + `Locale.ROOT` 正規化の複数語 AND 検索（タイトル・投稿者名・動画 ID）、5 軸絞り込み（種類・95% 境界の進捗・完了済みメディア DL・端末暦の期間・採用由来）、10 種の並び替えを実行する。検索中は無条件の全消去を隠し、一括削除は表示中かつ絞り込み後の対象に限定し、確認中に世代・対象・由来・日時が変われば無効化する。
- **起動時・定期同期・設定画面**: `WatchHistoryAutoSyncCoordinator`（`WatchHistorySyncSettingsController` 実装）と `WorkManagerWatchHistorySyncScheduler` / `WatchHistorySyncWorker` がアカウント別設定（初期 OFF、Wi-Fi 限定初期 ON）を管理する。予約データには非秘密の `account_id` のみを保存し、各 GET と再送の前に取消・セッション・自動設定版・Wi-Fi 条件を検証し、DB 確定直前にもセッションと自動設定版を照合する。Worker は一時障害のみ 1 周期最大 3 試行まで `retry` し、古い予約は `cancelPeriodic()` を呼ばず終了する。設定画面は `SettingsWatchHistorySyncViewModel` 経由で `StateFlow` とドメイン契約を利用し、操作結果と保存済み最終成功日時を区別して表示する。
- **バックアップ・復元**: `BackupManager` は端末共通履歴（`watch_history`）のみを読み書きし、アカウント別の取り込み履歴・削除記録・同期設定は含めない。復元時も同期設定や既存アカウント別取り込み履歴を破壊・有効化しない。

## アカウント切替と同期中止

- ライブラリは切替時に統合済み一覧と検索結果を破棄し、新しいセッションで SQLite の履歴を再購読する。端末共通の保存行は残る。投稿者名の補完後にも検索を再実行する。
- 同期は実行 ID・セッション・起動理由・ジョブをまとめて管理する。画面からは表示中の実行 ID、セッション交代時は旧世代を指定して停止する。進捗の識別子はプロセス内だけで扱う。
- Worker の初期化待ち、セッション待ち、Wi-Fi 待ちにも同じ上限を適用する。初回を含む3試行後は次の周期に委ね、取り込み成功として記録しない。
- 回帰検証は LibraryLocalBatchDeleteTest と WatchHistorySyncRetryAndCancelTest を参照する。
