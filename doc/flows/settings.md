# 設定画面と設定内検索

[依頼別の案内](../00_overview.md) ｜ [担当モジュール](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/EGM.md)

設定画面は iOS / HyperOS 風の 2 階層構成（トップ画面 6 グループ一覧 → 戻る付きサブ画面）で各カテゴリ・設定項目を整理する（項目一覧は [SettingsCatalog](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsCatalog.kt) を参照）。トップ画面に検索入口・アカウント・視聴統計・6 グループ行（外観・ホーム / 再生・画質 / コメント・弾幕 / データ・同期・共有 / アップデート / このアプリについて）を常設し、「このアプリについて」は AGSL 動くグラデーション背景＋スクロール連動スティッキーヒーローで表示する。検索機能は元の設定行をアンマウントせず、検索シートからの選択時は所属グループへ自動遷移した上で該当行へスクロール＆約1.5秒間ハイライトする。設定変更や副作用は必ず元の行で利用者が明示操作する。

## 画面構成と所有者

1. [SettingsScreen](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsScreen.kt) が認証・再生・NG 設定の購読、保存用 scope、共有の `SettingsWatchHistorySyncViewModel` / `HomeTabEditorViewModel` / `SettingsCrashDiagnosticsViewModel` / `AppUpdateController` 参照、単一 `ON_RESUME` 監視、2 階層状態（`activeGroup: SettingsGroupId?` の `rememberSaveable` 保持）・[SettingsPredictiveBack](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsPredictiveBack.kt)（予測型戻る: `SettingsPredictiveBackState` / `SettingsPredictiveBackHandler` / `SettingsHierarchyContainer`、背面フォーカス／アクセシビリティ遮断・暗幕ポインタ消費・退出完了時 `snapReset()`・Reduced Motion 即時切替）・別タブ切替時トップ復帰、合成期間限定の [SettingsSearchStateHolder](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsSearchState.kt)、[SettingsAnchorRegistry](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsSearchAnchors.kt)、および常時マウントオーバーレイ（[SettingsScreenOverlays](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsScreenOverlays.kt)）を所有する。
2. [SettingsRootList](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsRootList.kt) がトップ画面（検索入口・アカウント・視聴統計・6 グループ行＋更新検知バッジ）を描画し、[SettingsSubPageHost](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsSubPageHost.kt) が各グループの戻る付きサブ画面を、[SettingsAboutPage](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsAboutPage.kt) が AGSL ヒーロー画面を描画する。サブ画面表示中は `onSubPageActiveChanged(true)` を `MainShellScreen` へ通知して外側のトップバーを隠す。互換コンテナ [SettingsSectionsColumn](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsSectionsColumn.kt) は `SettingsSearchNavigationTest` での全項目アンカー検証に維持される。
3. [SettingsSearchSheet](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsSearchSheet.kt) は `HycoModalBottomSheet` の常設 `visible` 契約を使用する。未入力時はカテゴリ一覧（自動フォーカスなし）、入力中は関連度順の一致項目と必要条件、0件時は消去ボタンを表示する。Miuix `OverlayBottomSheet` の `SideEffect` ポータル遅延で古い検索語が書き戻されて IME 変換・カーソル位置・BS 長押しが壊れるのを防ぐため、入力草稿はシート内の同期 `MutableState<String>` で保持・更新し、要求ID変化（再オープン・アカウント切替）や完全閉鎖時のみ状態ホルダーの値へリセット同期する（閉鎖アニメーション中は検索語を保持する）。

## 検索ロジックと条件解決

- 静的定義は [SettingsCatalog](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsCatalog.kt)（`SettingsCatalogCoreEntries.kt`・`SettingsCatalogSystemEntries.kt`）に一元化し、各セクションの静的見出し・項目名もここを参照する。個人データ・現在値・入力内容・ログ・検索語は索引にも永続化にも含めない。
- [SettingsSearchMatcher](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsSearchMatcher.kt) は NFKC → 小文字化 → カタカナからひらがな（長音「ー」は保持）→ 英数字間ハイフン除去 → 空白分割で AND 検索を行い、完全一致・前方一致・部分一致・別名・カテゴリ一致の順（同点は通常表示順）に並べる。
- [resolveSettingsAvailability](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsSearchAvailability.kt) がテーマ違い（`THEME_MODE` へ誘導・OS 条件より優先）、OS バージョン（API 31 / 33）、ライト固定時の AMOLED、ゲスト／準備中の視聴履歴同期（カテゴリ1件へ集約）、更新自動確認オフ時の間隔行を解決する。

## 状態遷移とスクロール競合の防止

| 時点 | 制御 |
| --- | --- |
| 検索結果タップ | 最初の選択のみ受理。フォーカス解除後に `pendingNavigation` を保持して `visible=false` にし、閉鎖アニメ中は検索語と結果を保持する。閉鎖中の再オープンは `reopenAfterDismiss` で直列化する |
| 閉鎖完了 | `onDismissFinished(expectedRequestId: Long)` を非null必須化し、閉鎖要求ごとに合成時生成する不変IDトークン（`ClosingDismissCallback`）で一度だけ消費する。古い通知・重複通知は無視し、移動直前に `resolveExecutableTarget` を再確認する |
| 座標待機・スクロール | `awaitStableSettingsAnchorSnapshot` が連続2フレーム安定で早期終了（上限20フレーム）。`canContinueSettingsSearchScroll` / `executeSettingsSearchScroll` により受付・待機終了・初回開始直前・初回完了後・補正開始直前・最終到着確定時の全6時点で要求ID・競合なし・表示条件・登録・`token`・`isAttached`・表示領域可視性を検証する |
| 中断・外部競合・切替 | `DragInteraction.Start`（手動ドラッグ）、`externalOverlayActive`（展開プレイヤー・ショート・詳細シート、`MINI` は除外）、`updateUiState.activeRelease != null`、`rememberHasOtherActiveOverlay(excludingTag)`（検索シート自身をタグ同一性で除外した他オーバーレイ）、画面離脱、`userSession.userId` または `sessionGeneration` の変化で破棄する。競合継続中に届いた新要求も保留せず破棄し、解消後に旧要求を再起動しない |
| 移動完了通知 | 対象行の Role・状態・文言を上書きしない `1.dp` の宣言的 `LiveRegionMode.Polite` 専用ノードをハイライト期間中（約1.5秒・非競合時のみ）保持し、`SettingsSearchAnnouncement(requestId, target, message)` で重複抑止と再検索時の再通知を両立する（失敗・取消・競合時は非表示） |

## 設定項目を追加するときの手順

M72 以降で設定項目やカテゴリを追加・変更する場合は、同じ変更で以下を更新する。

1. [SettingsSearchTarget.kt](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsSearchTarget.kt) に安定した `SettingId`（または `SettingsCategoryId`）と必要に応じた `SettingCondition` を追加する。
2. [SettingsCatalogCoreEntries.kt](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsCatalogCoreEntries.kt) または [SettingsCatalogSystemEntries.kt](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsCatalogSystemEntries.kt) に表示名・関連別名・条件を登録し、表示側の静的タイトルも同じ定義を参照させる。
3. 条件付き表示項目は [SettingsSearchAvailability.kt](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/SettingsSearchAvailability.kt) の解決処理と `resolveExecutableTarget` を更新する。
4. 対象コンポーザブルの先頭に `Modifier.settingsSearchAnchor(...)` を付与する。
5. `SettingsCatalogTest`・`SettingsSearchMatcherTest`・`SettingsSearchAvailabilityTest` と両テーマの UI テスト（`SettingsSearchSheetTest`・`SettingsSearchNavigationTest`）へ検証ケースを追加し、[ui/settings/EGM.md](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/EGM.md)・[ui/settings/search/EGM.md](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/search/EGM.md) を更新する。

## 検証先と実機未確認事項

- 単体テスト（JVM 実行確認対象）: `SettingsCatalogTest`、`SettingsSearchMatcherTest`、`SettingsSearchAvailabilityTest`、`SettingsSearchStateTest`、`SettingsSearchClosingCallbackTest`、`SettingsSearchCompetingOverlayTest`、`SettingsSearchSheetLayoutTest`、`SettingsSearchPositionTest`、`SettingsSearchScrollStabilityTest`、`SettingsSearchAnnouncementTest`、`SettingsGroupMappingTest`、`SettingsPredictiveBackStateTest`、`SettingsChangelogHelperTest`、`OverlayPresenceRegistryTest`、`HomeTabEditorViewModelTest`、`HomeTabDragStateTest`、`DanmakuPreviewBuilderTest`
- AndroidTest（コンパイル・APK 組み立てまで、端末未実行）:
  - `SettingsSearchSheetTest`（両テーマの表示・検索・消去・0件・閉鎖要求ID通知・通常閉鎖後の再表示、HyperOS での逐次連続入力・クリア・再オープン時のリセット）
  - `SettingsSearchNavigationTest`（本番 `SettingsSectionsColumn` 経由・全項目と全カテゴリの**アンカー登録確認**、HyperOS/Material You × ログイン/ゲストの4条件における代表項目［Shizuku・不具合・キャッシュ削除・復元・ホームタブ並べ替え］の検索〜移動確認、各副作用コールバック監視と陽性対照［バックアップ書き出し］、競合オーバーレイ継続中の移動抑止確認、`LiveRegionMode.Polite` Semantics 検証）
  - `SettingsSearchSideEffectGuardTest`（代表ケース［履歴削除・ログアウト・Monet の両テーマ誘導・ゲスト時の履歴同期カテゴリ集約・ホームタブ検索・操作ガイド検索］の検索〜移動と副作用非発生検証）
  - `HomeTabEditorSheetTest`（両テーマでの実ポインター操作によるドラッグ並べ替え・往復・非表示行またぎ・キャンセル・誤閉鎖防止・上下ボタン併用・最後の1件非表示無効・起動先変更予告・保存後再表示・TalkBack ラベル確認）
- ホームタブ編集シートは設定検索シートと同時表示せず、強制離脱時は編集下書きを破棄して次回保存済み値を読み直す。
- サポート・フィードバック内の「操作ガイド」（`SUPPORT_OPERATION_GUIDE`）は常設項目として設定検索に登録され、検索結果の選択では該当行への移動・強調のみ行い、行の明示タップで `OperationGuideSheet` を開く。検索シート・ホームタブ編集・更新案内・外部オーバーレイ・閉鎖アニメ中との競合を抑止する。
- アプリ情報内の「クラッシュ診断」（`APP_INFO_CRASH_DIAGNOSTICS`）は常設項目として設定検索に登録され、検索結果タップでは該当行へ移動・強調のみ行い、行の明示タップで `SettingsCrashDiagnosticsSheet` を開く。初期オフ・端末内（`noBackupFilesDir`）保存・外部送信なし・コピー先削除不可の注意表示・無効化/ログアウト/アカウント切替時の記録破棄を徹底し、削除失敗時は `delete_pending.flag` で旧記録を非表示隔離して種別別（削除／無効化／両方）の再試行導線を再表示後も維持する。セッション監視と削除はプロセス共有の `CrashDiagnosticsController` に一元化され、シート再表示の再読込で進行中の書込を中断しない。公開版にはクラッシュ誘発操作を持たない。
- 弾幕・コメント表示設定には「同時表示数の上限」（`DANMAKU_MAX_VISIBLE_COMMENTS`、無制限 / 40 / 80 / 120）、「固定コメント (上・下) を表示」（`DANMAKU_SHOW_FIXED_COMMENTS`、スイッチ）、「コメントフォント」（`DANMAKU_FONT`、`SettingsDanmakuFontSheet` を開く導線）、および「コメントアート・弾幕プレビュー」（`DANMAKU_PREVIEW`、通信なしで `SettingsDanmakuPreviewSheet` を開く導線）を含む。
- 更新履歴（M95: `SettingsChangelogSheetHost`）は `consumedReloadToken` と `loadMoreJob` キャンセル・`requestGeneration` 世代管理で再読込と次ページ取得の競合を抑止し、連続空ページの自動追従上限や型ベース `GitHubRateLimitException` 判定に対応する。
- SAF 定期自動バックアップ（M96: `SettingsAutoBackupBlock`）は永続 `OpenDocumentTree` 権限（切替時は旧 `treeUri` の権限解放）・実行間隔・保持世代数（3 / 5 / 10）・今すぐ実行を提供し、手動 JSON バックアップ対象外の端末ローカル設定として `WorkManagerAutoBackupScheduler`（`hyco_auto_backup_periodic`）でスケジュール管理する。
- 実機確認待ち（全項目の個別スクロール試験や TalkBack 実読み上げ・AndroidTest の端末合格は自動検証と区別する）：HyperOS / Material You での開閉・IME との重なり、TalkBack による実際の読み上げ、各別名からの移動位置とハイライト視認性、NG 大量登録・文字拡大・横画面・小画面・分割画面・ミニプレイヤー表示、アカウント切替・回転・タブ離脱・全画面/PiP 遷移時の破棄、副作用が自動実行されないこと。
