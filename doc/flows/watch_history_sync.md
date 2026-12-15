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
