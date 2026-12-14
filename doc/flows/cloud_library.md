# クラウド一覧の更新

[依頼別の案内](../00_overview.md) ｜ [担当モジュール](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/EGM.md)

「追加できたのに一覧にない」「削除後に件数が戻る」ときは、送信結果と、どの一覧が再取得を必要としているかを分けて確認する。画面の状態は [LibraryUiState](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryUiState.kt)、アカウントの境界は [AccountSessionTracker](../../app/src/main/java/com/github/stm7128/hycohyco/domain/session/AccountSessionTracker.kt) が管理する。

## 別画面での追加

1. 通常再生・共通メニューは [PlayerPlaylistOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerPlaylistOperations.kt)、ショートは [ShortsPlaylistOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsPlaylistOperations.kt) から同じ [CloudLibraryRepository](../../app/src/main/java/com/github/stm7128/hycohyco/domain/repository/CloudLibraryRepository.kt) に依頼する。共通メニューの入口は [MainShellVideoActionHost](../../app/src/main/java/com/github/stm7128/hycohyco/ui/main/MainShellVideoActionHost.kt)。
2. [CloudLibraryRepositoryImpl](../../app/src/main/java/com/github/stm7128/hycohyco/data/repository/CloudLibraryRepositoryImpl.kt) の `addWatchLater` と `addMylistItem` は成功時だけ `cloudMutations` へ対象、マイリスト ID、セッション世代を通知する。通知は再配信されない。購読前に起きた変更は初回取得で反映する。
3. [LibraryCloudReloadOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudReloadOperations.kt) の `handleCloudMutationEvent` は未ログインや既知の旧世代の通知を無視する。あとで見るは `WATCH_LATER`、マイリストは親一覧と ID が一致する開いた詳細を更新対象にする。
4. 排他操作中も更新要求は保持する。すぐに取得できるかはライブラリ内の選択タブ、詳細 ID、エラー、抑止状態で判定する。メイン画面全体の表示判定とは別である。

## 削除・解除の識別子

| 対象 | 確定時に照合するもの |
| --- | --- |
| あとで見る・公式マイリスト内の項目 | 正の `cloudItemId`。マイリストでは親 ID も必要。動画 ID に置き換えない |
| クラウド視聴履歴・いいね履歴 | 動画 ID。視聴履歴の全消去は独立した確認操作 |
| ニコった履歴 | `deletableNicoruId`。受信側のニコられた履歴は対象外 |

[LibraryCloudSingleActions](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudSingleActions.kt) は表示時に捕捉した世代を送信前に照合する。マイリスト項目の単体削除では親の件数も更新し、成功時に親一覧を更新対象にする。[LibraryCloudBatchActions](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudBatchActions.kt) は確認トークンを消費し、[LibraryCloudBatchDeleteOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudBatchDeleteOperations.kt) が各送信前にセッションを確認する。途中キャンセルで成功分を反映できるのは同じセッションに限る。

## 一覧が最新になるまで

- 一括操作で再取得が必要なら、表示中でも取得前に `dirtyCloudScopes` を設定する。排他解除後は `reconcileCloudReloadAfterMutation` が移動先の未取得一覧も確認し、取得済みの対象への二重要求を避ける。
- [LibraryCloudMylistOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudMylistOperations.kt) で詳細を閉じると親一覧の `dirtyCloudMylists` を確認する。取得開始時やタブ移動によるキャンセル時に要求を消さない。成功時に解除する。
- [LibraryCloudHistoryOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudHistoryOperations.kt) と [LibraryCloudNicoruHistoryOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudNicoruHistoryOperations.kt) の対象履歴は先頭からの取得成功で更新要求と抑止を解除する。追加ページの取得成功だけでは解除しない。
- 401・403・通信障害は自動再取得と自動ページ送りを抑止する。手動で先頭から更新する。429 は待機期限で判定し、期限後の次の判定で許可できる。時間経過だけで通信が始まる保証はない。
- **あとで見る・マイリスト詳細の 429 待機**: 履歴タブとは異なり、あとで見る・マイリスト詳細では 429 クールダウン期間中の手動再試行および並び順変更でも通信を迂回・実行させず、残り時間等を案内して直前の確定一覧・並び名を維持する。
- **更新要求の世代保護**: 長時間ページング取得中に別画面通知や一括削除が発生した場合、古い取得の完了が `dirtyCloudScopes` や `dirtyCloudMylists` を上書き解除しないよう、更新世代（`cloudScopeDirtyVersion` / `dirtyCloudMylistsVersion`）が一致するときのみ dirty を解除する。
- **一括保存の照合**: クラウド由来の一括保存では、`LibraryScreen` でスナップショット（由来・対象 ID・`sessionGeneration`・表示順一覧）を保持し、対象変更・セッション交代・通知許可待ち完了時に不整合があればシートを閉じて予約を中止する。さらに `LibraryBatchDownloadOperations` から `OfflineDownloadManager` / `OfflineBatchEnqueueHelper` へ照合済みの所有者キーとセッション世代（`BatchEnqueueAccountBinding`）を渡し、IO 切替後・復旧後・ロック取得後・各 DB 書込直前まで有効性を検証して、世代不一致時は残りを未試行として中止し新世代へ旧処理の結果を通知しない。
- **マイリスト項目の削除**: 単体削除・一括削除のいずれでも、詳細の最新化とは別に親マイリスト一覧の `dirtyCloudMylists` と項目数を同期する。

[通信仕様](../NICO_API_REFERENCE.md) の第5・10節も参照する。

## 確認

- [LibraryCloudSortAndBatchDownloadTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudSortAndBatchDownloadTest.kt) でサーバー並び替え、429 待機中の抑止、変更世代保護、`dirtyCloudMylists` 同期、および一括保存スナップショット照合を確認する。
- [LibraryCloudReloadFollowUpTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudReloadFollowUpTest.kt) で排他中の追加、取得中のタブ移動、親の件数を確認する。
- [LibraryCloudReloadEdgeTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudReloadEdgeTest.kt) で追加通知とページ送りの抑止、[LibraryCloudSessionConfirmationTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudSessionConfirmationTest.kt) で旧世代の送信拒否を確認する。
- 実機ではプレイヤーとショートから追加し、一覧へ戻ったときの表示、確認シートを開いたまま再認証したときの閉じ方を確認する。
