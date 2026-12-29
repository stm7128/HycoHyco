# ui/library

関連する処理と回帰テストは [クラウド一覧の更新](../../../../../../../../../../doc/flows/cloud_library.md) を参照。

## Overview
HycoHyco のライブラリ機能を実装するパッケージ。端末ローカル視聴履歴、ローカルプレイリスト、オフラインダウンロード、および認証済みニコニコアカウントのクラウド資源（視聴履歴・いいね！履歴・ニコられた/ニコった履歴・あとで見る・公式マイリスト一覧/詳細およびディープリンク用マイリストシート）を統合管理する。

## Interface
- `[LibraryUiState.kt:LibrarySubTab]` - 大分類タブ列挙型（`HISTORY`, `MYLIST`, `DOWNLOADS`）。
- `[LibraryUiState.kt:HistorySubTab]` - 履歴サブタブ列挙型（`LOCAL`, `CLOUD_WATCH`, `CLOUD_LIKE`, `CLOUD_NICORU_PASSIVE`, `CLOUD_NICORU_ACTIVE`）。
- `[LibraryUiState.kt:MylistSubTab]` - マイリストサブタブ列挙型（`LOCAL`, `WATCH_LATER`, `CLOUD_MYLIST`）。
- `[LibraryUiState.kt:LibraryUiState]` - ローカル/クラウド履歴、プレイリスト、マイリスト、ダウンロード一覧、あとで見る／マイリスト詳細の現在並び順・除外件数（`watchLaterSort`, `cloudWatchLaterExcludedCount`, `cloudMylistDetailSort`, `cloudMylistExcludedCount`）、共通選択状態 `[LibrarySelectionState.kt:LibrarySelectionState]`、ページング情報・追加取得エラー（`*LoadMoreError`）、クラウド一覧/詳細の読込済み・エラー状態（`watchLaterHasLoaded`, `cloudMylistsHasLoaded`, `watchLaterError`, `cloudMylistsError`, `cloudMylistDetailError`）、スコープ別 429 クールダウン（`cloudRateLimitUntilMs`）、自動取得抑止集合（`suppressedAutoReloadScopes`）、タブ復帰時再読込フラグと世代（`dirtyCloudScopes`, `cloudScopeDirtyVersion`, `dirtyCloudMylists`, `dirtyCloudMylistsVersion`）、一時通知メッセージ（`actionMessage`）を保持する不変 UI 状態。
- `[LibrarySelectionState.kt:LibrarySelectionScope]`, `[LibrarySelectionState.kt:LibrarySelectionState]` - ライブラリ共通選択状態（常に `selectedKeys ⊆ visibleKeys` を維持し、不可視化・空集合で自動終了。`isCloudSelectionScope()` でセッション切替時強制解除対象を識別）。
- `[LibrarySelectionBar.kt:LibrarySelectionBar]`, `[LibrarySelectionBar.kt:LibraryBatchActionConfirmDialog]` - ライブラリ共通の選択操作バーおよび破壊的確認ダイアログ。
- `[LibraryBatchDeleteOperations.kt]` - `enterSelectionMode`, `toggleSelectionKey`, `toggleSelectAllOrClear`, `pruneSelection`, `exitSelectionMode`, `deleteSingleDownload`, `buildSingleDownloadDeleteMessage`, `deleteSelectedDownloads`, `buildBatchDownloadDeleteMessage` および自動更新/自動ページング共通判定 `isCloudScopeAutoLoadAllowed` 拡張。
- `[LibraryBatchConfirmController.kt]` - `BatchConfirmSnapshot`, `BatchConfirmResolution`, `resolveBatchConfirmAction`, `LibraryVerifiedBatchConfirmDialog`（各一覧画面共通の確定時再照合・`isBusy` 伝達・空一覧時自動閉じる）および `resolveLibraryBackDecision`（段階的 BackHandler 優先順位）。
- `[LibrarySessionOperations.kt]` - `AccountSessionTracker` によるセッション切替監視・`switchLibrarySubTab()`・進行中クラウド Job 全キャンセル・クラウド状態リセット・`currentSessionGuard()` / `isSessionCurrent()` 拡張。
- `[LibraryViewModel.kt:LibraryViewModel]` - ローカル/オフライン状態・メタデータ補完・タブ遷移およびクラウド変更通知購読を統括する ViewModel（`selectSubTab`, `deleteDownload(target: DownloadDeleteTarget)`, `deleteHistoryItem`, `clearAllHistory`, `openPlaylistDetail`, `closePlaylistDetail`, `createPlaylist`, `renamePlaylist`, `deletePlaylist`, `removeVideoFromPlaylist`）。すべてのコルーチン起動を注入可能 `scope` へ統一済み。詳細由来の `renamePlaylist`（`expectedActivePlaylistId` 指定時）・`removeVideoFromPlaylist`・`removeSelectedPlaylistVideos` は開始前および `playlistEdits` 待機後に対象一致を再照合し、不一致時は書き込まず（一括削除は所有者一致時のみ `isBusy` を解消）、遅延完了で新一覧の選択・補完処理を壊さない。ローカル詳細の選択開始には表示中の ID との一致が必要。一括削除の失敗・取消時は、同じ詳細なら選択を保って再試行可能にし、切替・終了後なら元の操作が保持する選択だけを破棄する。
- `[LibraryCloudHistoryOperations.kt]` - クラウド視聴履歴・いいね！履歴操作拡張（同期キャンセル・Loading 解除の `cancelCloudHistoryRequests`、世代照合・失敗抑止付きの `launchCloudHistoryRequest`、`selectHistorySubTab`, `refreshSelectedHistoryIfCloud`, `loadHistoryTabIfNeeded`, `loadCloudWatchHistory`, `loadCloudLikeHistory`）。
- `[LibraryCloudNicoruHistoryOperations.kt]` - ニコられた/ニコった履歴読込・投稿者フィルタ拡張（`toggleNicoruByVideoOwner`, `loadNicoruPassiveHistory`, `loadNicoruActiveHistory`）。
- `[LibraryCloudMylistOperations.kt]` / `[LibraryCloudMylistRetryOperations.kt]` - あとで見る・公式マイリスト一覧/詳細の取得と遷移・通常更新・失敗要求の再試行・サーバー並び替え拡張（`selectMylistSubTab`, `refreshCloudData`, `retryWatchLater`, `retryCloudMylistDetail`, `changeWatchLaterSort`, `changeCloudMylistSort`, `openCloudMylist`, `closeCloudMylist`, `clearActionMessage`）。親一覧含む 429 待機期間中は手動更新・再試行・並び変更でも通信を抑止し、別マイリスト初回表示（`sortOrder = null`）を含め失敗した要求の記録を保持する（同一対象・同一世代の既存失敗記録は上書きしない）。
- `[LibraryBatchDownloadOperations.kt]` - 一括保存スナップショット（`BatchDownloadSnapshot`, `BatchDownloadOrigin`, `isBatchDownloadTargetCurrent`）と対象・セッション世代照合付きの `enqueueBatchDownloads`。
- `[LibraryCloudSingleActions.kt]` - 必須 `expectedSessionGeneration: Long` を受け取り `CloudBatchCoordinator.mutationMutex` + `CoroutineStart.UNDISPATCHED` 上で実行するクラウド単体変更・CRUD 拡張（`launchCloudSingleMutation`, `createCloudMylist`, `updateCloudMylist`, `deleteCloudMylist`, `deleteWatchLaterItem`, `deleteCloudMylistItem`, `deleteCloudWatchHistoryItem`, `clearAllCloudWatchHistory`, `unlikeHistoryVideo`, `deleteNicoruSendHistory`）。
- `[LibraryCloudReloadOperations.kt]` - 変更後・タブ復帰後の自動再取得判断・401/403/IOException 抑止・429 時限クールダウン・他画面追加変更通知購読（`observeCloudMutations`, `handleCloudMutationEvent`, `reconcileCloudReloadAfterMutation`, `loadMylistTabIfNeeded`, `isViewingCloudScope`, `withCloudFailureSuppression`, `isRateLimit429CloudError`, `isAutoReloadSuppressedCloudError`）。
- `[LibraryScreen.kt:LibraryScreen]` - 詳細画面と大分類サブタブを切り替えるトップレベル Composable。描画時の `activePlaylist` / `activeCloudMylist` / 動画一覧 / `sessionGeneration` をローカル変数に固定し、非 null 断言（`!!`）を使わずコールバックへ渡す。
- `[LibraryTabContainers.kt:HistoryContainer]` / `[LibraryTabContainers.kt:MylistContainer]` - クラウドタブのログイン判定を強制し、`isCloudScopeAutoLoadAllowed` を `EndlessScrollEffect` へ連携する内部コンテナ。
- `[WatchHistoryViews.kt:HistoryListView]` / `[WatchHistoryViews.kt:toVideoSummary]` - 全削除ダイアログとドメイン変換を備える端末視聴履歴リスト。
- `[CloudHistoryViews.kt:CloudWatchHistoryView]` / `[CloudHistoryViews.kt:CloudLikeHistoryView]` - ページング対応クラウド視聴履歴／いいね！履歴ビュー。
- `[CloudNicoruHistoryViews.kt:CloudNicoruHistoryView]` / `[CloudNicoruHistoryCard.kt:NicoruHistoryCard]` - ページング対応ニコられた／ニコった履歴ビューおよび内部カード部品。
- `[CloudHistoryPagingComponents.kt]` - 共通 `CloudHistoryStateScaffold`, `pagingFooterItem`（手動「再試行」表示）, `CloudEmptyErrorState`, `CloudInlineErrorBanner`（末尾自動追加読込 `shouldAutoLoadMore` / `EndlessScrollEffect` は `ui/common/EndlessScrollEffect.kt` を使用）。
- `[PlaylistViews.kt:PlaylistListView]` / `[PlaylistDetailView.kt:PlaylistDetailView]` / `[PlaylistDetailView.kt:toVideoSummary]` / `[PlaylistDetailView.kt:resolveDisplayedPlaylistVideoIds]` - ローカルプレイリスト管理・並び替え・表示順連続/シャッフル再生ビュー。`isRenaming` と `pendingBatch` は `playlistId` ごとに管理し、詳細切替（`A -> B`）時に引き継がない。
- `[PlaylistViews.kt:PlaylistRenameDialog]` を一覧と詳細で共用する。`[LocalPlaylistReorderHelper.kt:movePlaylistItem]` で位置と連番を更新し、`[LibraryViewModel.kt:LibraryViewModel.movePlaylistVideo]` が順序を即時表示して保存し、失敗時は保存済み順へ戻す。
- `[MylistEditorDialog.kt:MylistEditorDialog]` が公式マイリストの名前・説明・公開設定を編集する。`[LibraryCloudMylistOperations.kt]` は操作成功時に一覧・詳細を更新して再取得し、削除した一覧を表示中なら詳細を閉じる。
- `[BatchDownloadSheet.kt:BatchDownloadSheet]` はローカルプレイリスト・あとで見る・公式マイリストで共用する。対象件数・スキップ件数を表示し、選択した保存種別で一括予約して結果を通知する。
- `[DownloadListFilter.kt:filterDownloadedVideos]` はタイトル・投稿者・動画 ID で検索し、「ダウンロード済み」(`COMPLETED`)・保存種別または進行・失敗（`PAUSED` は既存互換のため `ALL` および種別フィルタのみ表示）で絞り込む。`[DownloadViews.kt:DownloadListView]` は空結果から条件を解除でき、ヘッダー「選択」／カード長押しから選択一括削除（解放容量表示・確定時最新対象再検証付き）を提供する。
- `[CloudLibraryViews.kt:CloudMylistListView]` / `[WatchLaterListView.kt:WatchLaterListView]` / `[CloudMylistDetailView.kt:CloudMylistDetailView]` / `[DeletedCollectionItemCard.kt:DeletedCollectionItemCard]` - サーバー並び替え状態・選択中 `VideoSortBar(enabled = ...)` 無効化・除外件数表示・自分用一覧での削除済み行管理（再生・保存除外）・`isPublic == true` 限定の URL 共有・表示順コレクション連続再生（`onVideoClickWithQueue`）を備えるあとで見る／公式マイリスト一覧・詳細ビュー。
- `[MylistDetailSheet.kt:MylistDetailSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約・Koin で `CloudLibraryRepository` 注入・内部 `HycoUrlShareSheet` 常駐）による単体マイリスト表示シート。
- `[DownloadViews.kt:DownloadListView]` / `[DownloadItemCard.kt:DownloadItemCard]` - 合計容量・`HycoLinearProgressIndicator`・`HycoCard(contentPadding)` を用いるオフライン保存一覧／カード。
- サブディレクトリ: なし。

## Invariants
- 履歴全削除・いいね解除・ニコる解除の確認ダイアログ（`[WatchHistoryViews.kt]`・`[CloudHistoryViews.kt]`・`[CloudNicoruHistoryViews.kt]`）は `HycoAlertDialog`／`HycoAnimatedOverlaySlot` で常駐管理し、`[MylistDetailSheet.kt:MylistDetailSheet]` は共通 `rememberCollectionDetailState` により表示時のみ読込を開始し、非表示・対象切替・セッション交代時に進行中リクエストをキャンセルする。
- `[WatchHistoryViews.kt]`・`[CloudHistoryViews.kt]`・`[CloudLibraryViews.kt]`・`[CloudMylistDetailView.kt]`・`[PlaylistDetailView.kt]` の各動画カードにおける個別削除・いいね解除操作は `VideoItemCard(contextActions = ...)`（および「あとで見る」一覧の `hideWatchLaterAction = true`）経由で右上 `⋮`／長押し共通アクションシートへ統合する。
- `[LibraryViewModel.kt:LibraryViewModel.selectSubTab]` / `[LibrarySessionOperations.kt:switchLibrarySubTab]` / `[LibraryCloudHistoryOperations.kt:selectHistorySubTab]` / `[LibraryCloudMylistOperations.kt:selectMylistSubTab]` / `[LibraryCloudMylistOperations.kt:closeCloudMylist]` は進行中 `cloudHistoryJob` / `cloudMylistJob` をキャンセルし、要求世代（`cloudHistoryRequestId` / `cloudMylistRequestId`）を進めて Loading フラグを同期リセットし、詳細切替（`A -> B`）時は古い詳細結果をクリアし、閉鎖時に未解決の `dirtyCloudMylists` 等があれば `loadMylistTabIfNeeded` で再取得する。
- `[LibraryScreen.kt:LibraryScreen]` は `resolveLibraryBackDecision()` を用いた `BackHandler` により、一括 DL シート > 内部ダイアログ > 選択モード（`isBusy` 中は解除せずイベント消費）> プレイリスト並び替え > プレイリスト/マイリスト詳細 > 通常戻るの優先順位を守り、`DisposableEffect` 後片付けと `isPlaylistReorderMode` を接続する。
- `[LibraryTabContainers.kt:HistoryContainer]` / `[LibraryTabContainers.kt:MylistContainer]` は未ログイン時（`!uiState.isUserLoggedIn`）にクラウド領域へ操作可能な `LoginPromptBox`（`LocalLoginLauncher`）を表示し、`LOCAL` タブはオフライン維持する。
- `[LibraryCloudHistoryOperations.kt]` / `[LibraryCloudNicoruHistoryOperations.kt]` / `[LibraryCloudMylistOperations.kt]` は並列読込防止・要求世代／`SessionRequestGuard` 一致時のみ状態反映を行い、追加ページング失敗時は既存一覧とカーソルを保持して `*LoadMoreError` を公開し、並び替え／更新失敗時は直前の確定一覧と並び名を維持し、`dirtyCloudScopes` / `dirtyCloudMylists` の解除は要求開始時の更新世代一致かつ初回/リセット取得成功時（`onSuccess`）のみ行う。マージ時は `itemId` / `contentId` / `id` で重複排除する。
- `[LibraryViewModel.kt:LibraryViewModel.enrichHistoryItems]` / `[LibraryViewModel.kt:LibraryViewModel.enrichPlaylistVideos]` は `videoSummaryCache`（`[BoundedSummaryCache.kt:BoundedSummaryCache]`、LRU 上限 500 件、`deleteHistoryItem` / `clearAllHistory` / `removeVideoFromPlaylist` で無効化）未登録かつ `viewCounter <= 0` の項目のみ補完取得し、`ID:` 以外の投稿者名を保持する。
- `[LibraryViewModel.kt:LibraryViewModel]` は保存完了項目のメディアとコメントのバイト数を `allDownloads` の受信一覧から集計し、一覧と合計を同じ状態更新で反映する。
- `[WatchLaterListView.kt]`・`[CloudMylistDetailView.kt]`・`[MylistDetailSheet.kt]` は動画タップ時に表示済み（ソート後）一覧を `onVideoClickWithQueue` 経由でコレクション再生キューへ渡す。ローカルプレイリスト (`[PlaylistDetailView.kt:PlaylistDetailView]`) も「全曲再生」・個別動画タップの双方で画面表示中のソート順（`sortedSummaries`）を基準に連続再生し、手動並べ替えで保存された `orderIndex` は破壊しない。
- `[MylistDetailSheet.kt:MylistDetailSheet]` は `CollectionDetailState` と `repo.getVideoCollection(VideoCollectionTarget.Mylist(mylistId, CloudMylistAccessScope.UNKNOWN_OWNER), sortOrder, expectedSession)` を用いてサーバー並び替え付き全件を取得し、二重取得フォールバックは行わない（並び替え失敗時は直前の確定一覧・並び順を保持）。共有ボタン・共有シートは `isPublicKnown && isPublic` が真の場合のみ表示する。

## Side Effects
- `[LibrarySessionOperations.kt:observeAccountSession]` - セッション交代時は進行中のクラウド履歴／マイリスト／編集 Job をキャンセルし、公式マイリスト・詳細・あとで見る・4種クラウド履歴および読込済みフラグ・`cloudRateLimitUntilMs`・`dirtyCloudScopes`・`suppressedAutoReloadScopes`・クラウド側選択状態（`isBusy == true` 含む）を即座に初期化する（端末ローカル履歴・ローカルプレイリスト・オフライン保存とローカル側 `isBusy` 選択は維持）。遅延クラウド応答も `SessionRequestGuard` 一致時のみ反映する。
- `[LibraryViewModel.kt:LibraryViewModel]` - `scope` 上で `libraryRepository.getWatchHistory`、`libraryRepository.getPlaylists`、`offlineDownloadManager?.allDownloads`、`sessionTracker.state`、`cloudLibraryRepository?.cloudMutations` を購読し、ローカル履歴・プレイリスト変更（`deleteWatchHistory`, `clearAllWatchHistory`, `createPlaylist`, `deletePlaylist`, `removeVideoFromPlaylist`）および `offlineDownloadManager?.deleteDownload` を実行する。
- `[LibraryCloudSingleActions.kt]` / `[LibraryCloudBatchActions.kt]` / `[LibraryCloudReloadOperations.kt]` - `CloudBatchCoordinator.mutationMutex` + `CoroutineStart.UNDISPATCHED` + `operationId` 所有権と必須 `expectedSessionGeneration` / 使い捨て確認トークン検証下で楽観削除・CRUD を実行する（マイリスト単体・一括削除時は親一覧 `itemsCount` 更新と単体成功時 `dirtyCloudMylists = true` を反映し、一括再取得要時は完了後に先に対象を `dirtyCloudScopes` へ記録して途中キャンセル時も更新要求を失わない）。429 は `cloudRateLimitUntilMs` による時限クールダウン、401/403/通信障害は `suppressedAutoReloadScopes` による手動更新までの永続抑止として記録し、どちらも `EndlessScrollEffect`（`isCloudScopeAutoLoadAllowed`）まで一貫して自動取得を抑止する。同一セッション内キャンセル時のみ `succeededKeys` の楽観除去反映＋`dirtyCloudScopes` 記録を行い、別画面からの「あとで見る」「マイリスト」追加イベント（`CloudLibraryMutationEvent`）受信時は排他実行中も含めて同一セッション分を必ず dirty 化・非排他かつ可視中なら即時 1 回再読込する。
- `[LibraryScreen.kt:LibraryScreen]` - `uiState.actionMessage` から Android `Toast` を表示し、`clearActionMessage()` で消去する。
- `[MylistDetailSheet.kt:MylistDetailSheet]` - `CloudLibraryRepository` 経由で公式マイリスト詳細／動画一覧を直接取得する。

## Verification
- 実行コマンド: `.\gradlew.bat :app:assembleDebug`

統合履歴はセッションごとに購読する。切替時は元一覧と絞り込み結果を同時に空にし、旧購読・補完・絞り込みを破棄する。投稿者名の補完後も現在の検索条件で表示を再計算する。同期中止には表示中の実行 ID を渡す。
