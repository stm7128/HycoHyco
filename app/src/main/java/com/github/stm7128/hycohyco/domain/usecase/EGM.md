# domain.usecase

## 役割
保存済み動画の再生に必要なデータをリポジトリとファイルから取得する。

## 公開する型と処理
- `[OfflinePlaybackResolver.kt:OfflinePlaybackData]` は映像・音声・再生リストのパス、再生時間、コメント、音声専用かどうかとコメント復元の成否を保持する。
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver]` の `resolve(videoId: String)` は再生可能なときに `OfflinePlaybackData` を返す。

## 判定条件と副作用
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver.resolve]` は `DownloadRepository` のレコードが `COMPLETED` で、保存先の親ディレクトリに空でない `video.mp4`、`audio.m4a`、`master.m3u8` のいずれかがあることを確認する。条件を満たさなければ `null` を返す。
- 音声専用の保存、または映像ファイルが存在しないか空の場合は `isAudioOnly=true` とする。
- DB 照会、ファイル確認、コメント解析は `Dispatchers.IO` で行う。コメントの復元に失敗してもメディアは再生でき、`commentsAvailable=false` で呼び出し元へ伝える。

## 検証
- `OfflinePlaybackResolverTest` と `LocalCommentsLoadResultTest` で再生可否とコメントの復元結果を確認する。
