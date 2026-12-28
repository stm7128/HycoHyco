# ui/settings

## Overview
ニコニコアカウント認証（一時 WebView ログイン／Cookie 手動入力）、デュアルテーマ・ダーク・AMOLED 設定、プレイヤー／ホーム／共有の基本挙動、弾幕表示、NG フィルター、回線別既定画質、JSON バックアップ／復元、アプリ情報を管理する設定画面 UI。

## Interface
- `[SettingsScreen.kt:SettingsScreen]` - `AuthRepository`・`PlayerPreferencesDataSource`・`NgPreferencesDataSource` の購読、共有 `SettingsWatchHistorySyncViewModel`・`HomeTabEditorViewModel`・`AppUpdateController` 参照、検索状態ホルダー、アンカー基準コンテナとアカウント／画質／ホームタブ編集／操作ガイドオーバーレイを排他配線する設定ルート画面。
- `[SettingsSectionsColumn.kt:SettingsSectionsColumn]` - 14カテゴリの設定セクションを縦一列に並べ、検索スクロール用の非スクロール基準座標と `HomeTabEditorOverlay` 接続を提供するコンテナ。
- `[SettingsAccountSection.kt:SettingsAccountSection]`, `[SettingsAccountSection.kt:SettingsAccountOverlays]` - ニコニコアカウント見出し・`NicoAccountCard` と常駐 `LoginSheet`・`HycoAnimatedOverlaySlot` 経由の `UserDetailSheet` 配線。
- `[SettingsQualitySection.kt:SettingsQualitySection]`, `[SettingsQualitySection.kt:SettingsQualitySheetOverlay]` - Wi-Fi／モバイル回線別デフォルト画質セクションと `HycoAnimatedOverlaySlot` 経由の `QualitySelectorSheet` 配線。
- `[NicoAccountCard.kt:NicoAccountCard]` - ゲストログイン導線またはプロフィール／プレミアムバッジ・ログアウトを表示するアカウントカード（`wrapInCard` でグループカード内カスタムスロット切替対応）。
- `[LoginSheet.kt:LoginSheet]` / `[LoginSheetAttemptController.kt:LoginSheetAttemptController]` - `HycoModalBottomSheet`（`visible: Boolean` 常駐契約）で `NicoWebLoginView`（WebView 認証）および `user_session` Cookie 手動貼付（既定マスク・表示切替・予測変換無効）を切り替えるログインシート。表示中のみ `HycoSecureWindowEffect` で撮影保護し、離脱・非表示・再認証時に進行中の認証試行をキャンセル／無効化して遅延応答の上書きを防ぎ、例外本文を露出せず固定文言 (`resolveLoginErrorMessage`) でエラー表示する。
- `[NicoWebLoginView.kt:NicoWebLoginView]` - 残留 Cookie の消去完了待機（`awaitClearWebLoginCookies`）後に `user_session` Cookie を自動または手動トリガーで抽出する一時 WebView ラッパー。消去開始失敗・残留時は WebView の生成と読み込みを停止し、固定エラー文言（`resolveCookieClearFailureMessage`）と再試行ボタンを表示する。
- `[NicoWebLoginNavigation.kt:isNicoLoginNavigationAllowed]` - ログイン WebView のトップレベル遷移とリソース読み込み、Cookie 抽出先の各規則を提供する。
- `[QualitySelectorSheet.kt:QualitySelectorSheet]` - `HycoModalBottomSheet`（`visible: Boolean` 常駐契約）で Wi-Fi / モバイル回線ごとの `QualityPreference` を選択するシート。
- `[SettingsThemeSection.kt:SettingsThemeSection]` - `HycoPreferenceSection`・`HycoSwitchPreference`・`HycoDropdownPreference` による `AppThemeMode` / Dynamic Color / `DarkThemeConfig` / AMOLED / クロームブラー (Blur) 設定セクション。
- `[SettingsGeneralSection.kt:SettingsHomeSection]`, `[SettingsGeneralSection.kt:SettingsPlayerSection]`, `[SettingsGeneralSection.kt:SettingsShareSection]` - ホームのタブ編集入口・表示中候補のみを出す初期ホームタブ・ショートタブ、プレイヤー操作・再生挙動、`nicovideo.gay` 共有設定の各セクション。
- `[HomeTabEditorViewModel.kt:HomeTabEditorViewModel]`, `[HomeTabDragMath.kt:resolveDropTargetIndex]`, `[HomeTabDragState.kt:HomeTabDragState]`, `[HomeTabDragGesture.kt:homeTabDragContainer]`, `[HomeTabDragOverlay.kt:HomeTabDraggedOverlayCard]`, `[HomeTabEditorRow.kt:HomeTabEditorRow]`, `[HomeTabEditorControls.kt:HomeTabDragHandle]`, `[HomeTabEditorSheet.kt:HomeTabEditorSheet]` - ホーム上部タブの編集シート群（親コンテナ `PointerEventPass.Initial` 所有ドラッグ・DOWN 座標基準の掴み位置と初回移動量保持・4座標分離（指/自動スクロール/描画クランプ/非クランプ挿入判定）・比較対象一時ゼロ時の順序維持・UP 最終座標反映・セッショントークン終了処理・独立オーバーレイ描画・経過時間ベース端自動スクロール・復帰時ハンドル座標再登録・任意 `modifier`/`listState` ホイスティング・上へ/下へボタン・表示切替・起動先変更予告・初期リセット・競合検出保存）。
- `[SettingsDanmakuSection.kt:SettingsDanmakuSection]` - `HycoSwitchPreference`・`HycoSliderPreference`・`HycoDropdownPreference`・`HycoArrowPreference` による弾幕設定セクション（同時表示数の上限・固定コメント表示切替・互換フォント設定シート導線・プレビューシート導線を含む）。
- `[SettingsDanmakuFontViewModel.kt:SettingsDanmakuFontViewModel]`, `[SettingsDanmakuFontSheet.kt:SettingsDanmakuFontSheet]`, `[SettingsDanmakuFontCards.kt:NotoFontPackCard]`, `[SettingsDanmakuFontCards.kt:CustomFontSlotsCard]` - AOSP 標準端末向け親切案内・3 モード切替（端末標準 / Noto 互換パック / カスタム）・Noto 進捗/キャンセル/再取得/削除・SAF カスタム 3 スロット取込/クリア・SIL OFL 1.1 ライセンス表記を提供する互換フォント設定シート群（両テーマ共通部品のみ使用）。
- `[DanmakuPreviewModels.kt:DanmakuPreviewEntry]`, `[DanmakuPreviewModels.kt:DanmakuPreviewBuilder]`, `[DanmakuPreviewModels.kt:DanmakuPreviewPresets]` - コメントアート・弾幕プレビュー用の純粋 Kotlin モデル、`CommentCommandParser` 経由の `CommentItem` 変換・タイムライン総尺算出ロジック、および 4 種の標準プリセット定義。
- `[SettingsDanmakuPreviewSheet.kt:SettingsDanmakuPreviewSheet]`, `[SettingsDanmakuPreviewEditor.kt:SettingsDanmakuPreviewEditor]` - 常駐 `HycoModalBottomSheet` 内に通常再生と同じ `DanmakuRenderPipeline.buildFromFiltered` と `DanmakuCanvas` を配置したプレビューシート（16:9/9:16 切替・背景色 3 種・現在設定/標準設定比較・`withFrameNanos` ループ再生・プリセット切替）と、複数行本文・コマンド・開始時刻入力／一覧削除・全消去エディタ（両テーマ共通部品のみ使用）。
- `[SettingsNgFilterSection.kt:SettingsNgFilterSection]`, `[SettingsNgTagEditorBlock.kt:NgTagEditorBlock]` - `HycoSwitchPreference`・`HycoDropdownPreference`・`HycoPreferenceDivider`・分離済み `NgTagEditorBlock` カスタムスロットによる NG フィルター管理セクション。
- `[SettingsBackupSection.kt:SettingsBackupSection]`, `[SettingsAutoBackupBlock.kt:SettingsAutoBackupBlock]`, `[SettingsBackupConfirmDialog.kt:SettingsBackupConfirmDialog]` - `HycoPreferenceSection(trailingAction)` と `HycoArrowPreference` による SAF JSON バックアップ入出力セクション、自動バックアップ設定ブロック（`OpenDocumentTree`＋永続権限・間隔・保持世代数・最終結果・今すぐ実行）、および共有 `buildBackupImportConfirmRows` / `HycoCheckbox` 項目選択付きインポート確認ダイアログ。
- `[SettingsStorageSection.kt:SettingsStorageSection]` - 一時ファイル、サムネイルメモリ、オフライン保存の使用量を表示し、確認後に一時キャッシュだけを削除して再計測する。適用中や再試行待ちの更新 APK は保持する。
- `[SettingsWatchHistorySyncSection.kt:SettingsWatchHistorySyncSection]`, `[SettingsWatchHistorySyncViewModel.kt:SettingsWatchHistorySyncViewModel]`, `[SettingsWatchHistorySyncUiState.kt:SettingsWatchHistorySyncUiState]` - `SyncWatchHistoryUseCase`・`WatchHistorySyncSettingsController`・`WatchHistoryLocalProgressStore`・`AccountSessionTracker` を介して手動同期、自動同期設定、取り込み済みクラウド履歴削除、今回の操作結果と保存済み最終成功日時の区別表示を行う。
- `[SettingsAppInfoSection.kt:SettingsAppInfoSection]`, `[SettingsUpdateSection.kt:SettingsUpdateSectionContent]`, `[SettingsChangelogSheet.kt:SettingsChangelogSheet]`, `[SettingsChangelogModels.kt:SettingsChangelogUiState]`, `[SettingsChangelogTimeline.kt:ChangelogTimelineNode]`, `[SettingsChangelogCategoryCard.kt:ChangelogCategoryCard]` - `AppUpdateController` の可用性監視（初回および `ON_RESUME` の単一監視）、`SettingsCrashDiagnosticsViewModel` 連携、診断情報収集を統括し、アプリ情報（クラッシュ診断入口含む）・アップデート（更新履歴シート入口含む）・サポート＆フィードバック（GitHub リポジトリ導線含む）の各見出しを描画するセクション（Debug 時は `FLAG_DEBUGGABLE` ガード付きサンプル表示含む）。更新履歴シートは両テーマ共通部品のみで `LazyColumn` 末尾自動追加読込・タグ重複排除・部分失敗時インライン再試行・レート制限案内・M91 統一の縦タイムライン（現在/重要バッジ・カテゴリ折りたたみ）を提供する。
- `[SettingsCrashDiagnosticsUiState.kt:SettingsCrashDiagnosticsUiState]`, `[SettingsCrashDiagnosticsViewModel.kt:SettingsCrashDiagnosticsViewModel]`, `[SettingsCrashDiagnosticsSheet.kt:SettingsCrashDiagnosticsSheet]`, `[SettingsCrashDiagnosticsRecordCard.kt:CrashDiagnosticsRecordCard]` - 初期オフ・端末内限定・外部送信なしのクラッシュ診断設定・確認シート（`CrashDiagnosticsController` の共有 `StateFlow` 購読、再読込と書込の分離、永続的な無効化/削除失敗と一時エラーの分離表示、失敗種別別の再試行導線、削除待ち旧記録の非表示/コピー保護、両テーマ共通部品対応、Debug 専用合成サンプル生成）。
- `[SettingsPlaybackStatsEntry.kt:SettingsPlaybackStatsEntry]`, `[SettingsPlaybackStatsEntry.kt:SettingsPlaybackStatsEntryContent]` - アカウントカード直下に配置する視聴統計入口カード（今月合計・視聴本数・直近 14 日静止ミニ棒グラフ）および AndroidTest 向けの Koin 非依存ステートレス本体。
- [./search/EGM.md](./search/EGM.md) - 設定画面の静的検索サブシステム（14カテゴリ・基本62項目カタログ、表示条件・案内解決、複数語 AND 検索、座標レジストリ・6時点有効性検査付きスクロール＆強調、状態ホルダー、常駐検索ボトムシート UI）。
- `[IssueFeedbackHelper.kt:IssueFeedbackHelper]`, `[IssueFeedbackHelper.kt:DiagnosticInfo]` - 非個人診断情報（アプリバージョン・Android OS・機種名・デザインシステム）の収集・整形および GitHub リポジトリ／Releases・Issue Forms プリフィル URL 生成ヘルパー。

## Invariants
- `[NicoWebLoginView.kt:NicoWebLoginView]` は `https://account.nicovideo.jp/login?site=niconico` 用の一時 WebView。初回ロード前に残留 Cookie の消去完了を待機し、遅延消去による新セッション消失と異常終了後の旧 Cookie 再利用を防ぐ。ファイル・コンテンツ・混在コンテンツへのアクセスを無効化し、トップレベルはニコニコと既知の外部 ID 認証先への HTTPS 遷移に限定する。`shouldOverrideUrlLoading`、`shouldInterceptRequest`、`onPageStarted` で照合する。セッション抽出または画面破棄時は WebView・キャッシュ・フォームデータ・Web Storage・Cookie を消去する。第三者 Cookie は reCAPTCHA・外部 ID 互換性確認まで維持する。
- `[NicoWebLoginNavigation.kt:nicoLoginCookieUrls]` は現在のページが `nicovideo.jp` または配下の既定ポートの HTTPS URL の場合だけ抽出先を返す。外部 ID 連携中は公式ページに戻るまで Cookie を確認しない。
- `[SettingsThemeSection.kt:SettingsThemeSection]` は `themeMode == AppThemeMode.MATERIAL_YOU` 時のみ Dynamic Color トグルを表示しつつ API 31 未満（Android 12 未満）では `[resolveDynamicColorPreferenceUi]` により保存済み設定を維持したままスイッチ無効化＋非対応理由を表示し、`themeMode == AppThemeMode.HYPER_OS` 時のみクロームブラー トグル（API 33 未満は無効化）を表示し、`DarkThemeConfig.LIGHT` 時は AMOLED 黒スイッチを無効化する。
- `[SettingsNgFilterSection.kt:SettingsNgFilterSection]` は NG ワード・NG ユーザー ID をトリム＆重複排除してから `CommentNgConfig` へ保存する。
- `[SettingsWatchHistorySyncViewModel.kt:SettingsWatchHistorySyncViewModel]` は `AccountSessionTracker` の世代変化時に旧ジョブ・未完了確認ダイアログ・保留表示を破棄し、設定読み込み完了前や保存失敗時に古い設定値で上書きしない。
- `[SettingsDanmakuSection.kt:SettingsDanmakuSection]` は不透明度スライダー変更を `alphaDraft` に保持し、`onValueChangeFinished` で `DanmakuDisplaySettings` を確定保存する。`[SettingsDanmakuPreviewSheet.kt:SettingsDanmakuPreviewSheet]` は常駐 `visible` 契約を守り、非表示時は `withFrameNanos` 再生ループを停止する。「現在の設定」モードの `isEnabled = true` 強制はプレビュー描画内のローカルコピーに限定し、保存済み設定は変更しない。
- `[IssueFeedbackHelper.kt:IssueFeedbackHelper]` は認証 Cookie・ユーザー ID・視聴履歴などの個人情報を一切含めない診断情報のみを扱い、`themeModeOption` は `.github/ISSUE_TEMPLATE/bug_report.yml` の選択肢（`"HyperOS"` / `"Material You"`）と一致させる。

## Side Effects
- `[SettingsScreen.kt:SettingsScreen]` は `PlayerPreferencesDataSource`・`NgPreferencesDataSource` へ非同期保存し、`AuthRepository.logout()` を呼び出す。
- `[LoginSheet.kt:LoginSheet]` は `AuthRepository.importSessionCookie` を呼び出してセッション検証と暗号化保存を実行する。
- `[NicoWebLoginView.kt:NicoWebLoginView]` は `WebView` 上で認証ページを読み込み、`CookieManager` 有効化および抽出・破棄時の `clearWebLoginCookies()` 呼び出しを行う。
- `[SettingsBackupSection.kt:SettingsBackupSection]`・`[SettingsBackupConfirmDialog.kt:SettingsBackupConfirmDialog]` は SAF ドキュメントピッカーでファイル選択後まず `BackupManager.previewImportBackup` で検証・件数算出を行い、全 8 セクション（再生統計を含む）の項目別 `HycoCheckbox`・件数・除外/補正理由を確認した後にのみ選択セクションへ `BackupManager.applyPreparedImport` を実行して結果を `Toast` 表示する。エクスポート説明文と復元完了トーストに再生統計を含む。
- `[SettingsAppInfoSection.kt:SettingsAppInfoSection]` と `[IssueFeedbackHelper.kt:IssueFeedbackHelper]` は `PackageManager.getPackageInfo` 参照・`HycoShareUtils.copyToClipboard`・`openExternalWebLink` 経由のブラウザ起動を行い、`[SettingsCrashDiagnosticsViewModel.kt:SettingsCrashDiagnosticsViewModel]` は `CrashDiagnosticsController` を介して `noBackupFilesDir/crash_diagnostics/` の読み書き・削除を行う。

## Verification
- Run: `./gradlew :app:assembleDebug`

同期進捗はアカウントとセッション世代が一致するときだけ表示する。中止確認は実行 ID に紐付け、別の同期に変わった時点で閉じる。
