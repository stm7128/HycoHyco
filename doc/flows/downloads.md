# ダウンロード予約と復旧

[依頼別の案内](../00_overview.md) ｜ [担当モジュール](../../app/src/main/java/com/github/stm7128/hycohyco/data/download/EGM.md)

同じ動画を削除して再予約すると、古い処理と新しい処理の動画 ID は一致する。予約の照合には `DownloadReservationKey(videoId, reservationId)` を使う。同期要求の `syncRequestId` は応答先を識別する別の値である。

## 予約からサービスまで

1. [OfflineDownloadManager](../../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadManager.kt) が予約を作り、[DownloadDao](../../app/src/main/java/com/github/stm7128/hycohyco/data/local/db/DownloadDao.kt) が状態を永続化する。一括では [OfflineBatchEnqueueHelper](../../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineBatchEnqueueHelper.kt) が候補と予約結果を集計する。
2. 単体開始は動画 ID と予約 ID を Intent で渡す。[OfflineDownloadQueueSync](../../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadQueueSync.kt) は単体要求の解析、DB の待機タスクの読み出し、予約単位の重複排除、同期応答の受け渡しを担う。
3. [OfflineDownloadService](../../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadService.kt) の `executeDownload` と `recordFailure` は同じタスクを扱う。[OfflineDownloadOperations](../../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadOperations.kt) の動画単位の排他と、進捗・完了・失敗を書き込む際の予約一致条件の両方を確認する。

## 同期と集計

[OfflineDownloadSyncCoordinator](../../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadSyncCoordinator.kt) の `confirmExpectedReservations` は通知と現在の DB を照合する。同期成功とファイル保存完了は別の状態である。

| 状態 | 扱い |
| --- | --- |
| 行がない、予約が差し替わった | `obsoleteIds`。削除・差し替えとして分け、新予約に失敗を書かない |
| 同じ予約が実行中・完了、または待機中で同期確認済み | `confirmedIds`。一括結果の受付件数に含める |
| 同じ予約が失敗・一時停止 | `failedIds`。予約時の失敗と合わせて集計する |
| 同じ予約が待機中で未確認 | 条件付きで失敗に遷移させる。更新できなければ再照合し、競合した新予約を巻き込まない |

スキップ数は予約前後の集計から別に保持する。問い合わせ時は、受付・スキップ・失敗・削除または差し替えの内訳を比較する。

## 再起動・削除

- [HycoHycoApp](../../app/src/main/java/com/github/stm7128/hycohyco/HycoHycoApp.kt) から復旧を開始する。[OfflineDownloadRecovery](../../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadRecovery.kt) は処理中の動画を除外し、同一アカウントの待機予約を再開候補にする。旧形式の空 ID は再開前に採番して保存する。
- 中断した実行中・一時停止や予約元が異なる待機項目は、元の状態と予約を確認して失敗処理と部分ファイルの後始末を行う。完了・失敗済みは再開しない。
- [OfflineDownloadBatchDelete](../../app/src/main/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadBatchDelete.kt) は選択時の `DownloadDeleteTarget` を照合する。DB 行の削除結果と保存ファイルへの影響を確認する。再生側は [OfflinePlaybackResolver](../../app/src/main/java/com/github/stm7128/hycohyco/domain/usecase/OfflinePlaybackResolver.kt) を参照する。

## 確認

`OfflinePlaybackResolver.resolve` は suspend API として DB・ファイル確認・コメント JSON 読み込みを IO dispatcher 上で行う。呼び出し側は待機後に再生要求世代を照合する。コメント読込失敗時は再生可能なメディアを返し、`commentsAvailable=false` をプレイヤーで通知する。保存時のコメント取得失敗も動画保存自体は完了扱いとし、完了通知に「コメント未保存」を付ける。

HLS セグメント取得は 4xx を除く IOException に限り 400 ms 後に一度だけ再試行する。保存先ディレクトリを作成できない場合は通信開始前に失敗する。暗号化・復号セグメントを同時にメモリ保持するため、64 MiB 上限のセグメントでは一時メモリ使用量が大きい。ストリーミング復号は別途検討する。

[OfflineDownloadReservationExecTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadReservationExecTest.kt)、[OfflineDownloadQueueSyncTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadQueueSyncTest.kt)、[OfflineDownloadRecoveryTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadRecoveryTest.kt)、[OfflineDownloadBatchDeleteTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/download/OfflineDownloadBatchDeleteTest.kt)、[OfflinePlaybackResolverEdgeCasesTest](../../app/src/test/java/com/github/stm7128/hycohyco/domain/usecase/OfflinePlaybackResolverEdgeCasesTest.kt) で旧予約の応答、同期、復旧、削除、ファイル欠損やコメント破損時の解決境界を追う。実機では保存中断後の起動、削除直後の再予約、通知と実際のオフライン再生を確認する。

`OfflineDownloadHttp` は失敗した HTTP 応答のステータスを `OfflineHttpStatusException` に保持する。`OfflineSegmentFetcherTest` で 4xx の即時失敗、一時障害からの復帰、再試行の待機中止を検証する。再生側の `NicoHlsHttpRouteTest` は子プレイリスト・セグメント・鍵の送信先、Cookie、リダイレクト設定を確認する。
