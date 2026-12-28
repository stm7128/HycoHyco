# ui/settings/search

## Overview
設定画面の14カテゴリ・基本62項目を対象とした、個人データや現在値を含まない静的設定検索サブシステム。検索カタログ、表示条件・案内解決、正規化複数語 AND マッチング、座標安定待ち付きスクロール・一時強調・アクセシビリティ通知、合成期間限定の状態ホルダー、および常駐ボトムシート UI を提供する。

## Interface
- `[SettingsSearchTarget.kt:SettingsCategoryId]` / `[SettingsSearchTarget.kt:SettingId]` / `[SettingsSearchTarget.kt:SettingCondition]` / `[SettingsSearchTarget.kt:SettingsSearchTarget]` / `[SettingsSearchTarget.kt:SettingsSearchEntry]` - 通常表示順14カテゴリ、安定ID 62項目、表示・有効条件 6 種、および `Category` / `Item` の sealed interface（`anchorKey` は `"category:${id.name}"` / `"item:${id.name}"`）。
- `[SettingsCatalog.kt:SettingsCatalog]` / `[SettingsCatalogCoreEntries.kt:settingsCoreCatalogEntries]` / `[SettingsCatalogSystemEntries.kt:settingsSystemCatalogEntries]` - カテゴリ1〜8（32項目）とカテゴリ9〜14（30項目）を結合し `orderIndex`（`0..61`）を連番付与した静的カタログ（`categories`, `entries`, `entryOf`, `titleOf`）。
- `[SettingsSearchAvailability.kt:DYNAMIC_COLOR_MIN_SDK]` (`31`) / `[SettingsSearchAvailability.kt:BLUR_MIN_SDK]` (`33`) / `[SettingsSearchAvailability.kt:SettingsAvailabilityContext]` / `[SettingsSearchAvailability.kt:ResolvedSettingsAvailability]` / `[SettingsSearchAvailability.kt:resolveSettingsAvailability]` / `[SettingsSearchAvailability.kt:resolveExecutableTarget]` - テーマ・ダークモード・SDK・ログイン・同期準備・自動更新設定に応じた移動先・注記・折り畳み解決と、移動直前の再確認関数。
- `[SettingsSearchMatcher.kt:SettingsSearchResult]` / `[SettingsSearchMatcher.kt:normalizeSettingsSearchText]` / `[SettingsSearchMatcher.kt:tokenizeSettingsSearchQuery]` / `[SettingsSearchMatcher.kt:SettingsSearchMatcher]` - NFKC・小文字化・カタカナ→ひらがな・英数字間ハイフン除去・空白正規化と複数語 AND 検索・関連度順ソート。
- `[SettingsSearchAnchors.kt:SettingsAnchorSnapshot]` / `[SettingsSearchAnchors.kt:SettingsAnchorRegistry]` / `[SettingsSearchAnchors.kt:LocalSettingsAnchorRegistry]` / `[SettingsSearchAnchors.kt:LocalSettingsHighlightTarget]` / `[SettingsSearchAnchors.kt:Modifier.settingsSearchContainer]` / `[SettingsSearchAnchors.kt:Modifier.settingsSearchAnchor]` / `[SettingsSearchAnchors.kt:settingsAnchorTestTag]` - `token` 参照一致ガード付き座標レジストリ、上部固定ヘッダーインセット（`topViewportInsetPx`）考慮の純粋関数（`computeSettingsScrollTargetPx`, `shouldApplyCorrectionPass`, `isAnchorVisibleInViewport`）、および強調描画修飾子。
- `[SettingsSearchUiState.kt:SettingsSearchUiState]` - `SettingsPendingNavigation`, `SettingsScrollRequest`, `SettingsHighlightState`, `SettingsSearchAnnouncement` を含む不変 UI 状態。
- `[SettingsSearchState.kt:SettingsSearchStateHolder]` - `uiState: StateFlow<SettingsSearchUiState>` と `updateAvailabilityContext`, `onAccountSessionChanged`, `openSheet`, `updateQuery`, `clearQuery`, `selectTarget`, `dismissSheet`, `onSheetDismissFinished`, `onScrollArrived`, `onScrollCancelled`, `onHighlightFinished`, `cancelNavigation` を公開する純 Kotlin 状態ホルダー。
- `[SettingsSearchScrollEffect.kt:SettingsSearchNavigationEffect]` - 座標安定待ち（`awaitStableSettingsAnchorSnapshot`、`MAX_LAYOUT_WAIT_FRAMES = 40` で 120Hz サブ画面入場に対応）、`topViewportInsetPx` 対応の 6 時点有効性＆競合検査（`canContinueSettingsSearchScroll`, `executeSettingsSearchScroll`）、手動ドラッグ競合抑止、1,500 ms 強調管理、および `LiveRegionMode.Polite` 通知を担う Effect。
- `[SettingsSearchSheet.kt:SettingsSearchSheet]` / `[SettingsSearchSheet.kt:ClosingDismissCallback]` / `[SettingsSearchSheetLayout.kt:computeSettingsSearchMaxListHeightDp]` - 常駐 `HycoModalBottomSheet` 検索シート、1回限り消費トークン、およびウィンドウ高・IME・システムバー・`fontScale` からの一覧最大高算出。
- `[SettingsSearchResults.kt:SettingsSearchEntryRow]` / `[SettingsSearchResults.kt:SettingsSearchCategoryList]` / `[SettingsSearchResults.kt:SettingsSearchResultsList]` / `[SettingsSearchResults.kt:SettingsSearchEmptyState]` - 検索入口カードボタン、未入力時カテゴリ一覧、検索結果一覧、0件時案内表示。

## Invariants
- `[SettingsCatalog.kt:SettingsCatalog.entries]` - 個人データ・現在値・入力内容・ログを含めない静的定義。`entryOf(id)` は `entriesById.getValue(id)` のため全 `SettingId`（62項目）の登録を前提とする。
- `[SettingsSearchTarget.kt:SettingId]` - 列挙順を保存値や座標計算に使用しない。
- `[SettingsSearchAvailability.kt:resolveSettingsAvailability]` - `MATERIAL_YOU_DYNAMIC_COLOR` / `MATERIAL_YOU_AMOLED` / `HYPER_OS_BLUR` はテーマ不一致時に `THEME_MODE` へ誘導し、`WATCH_HISTORY_SYNC_LOGIN_REQUIRED` は未ログインまたは未準備時に `Category(WATCH_HISTORY_SYNC)` へ折り畳む。`resolveExecutableTarget` は非表示 `Item` で `null` を返し別行添字での代用を行わない。
- `[SettingsSearchMatcher.kt:SettingsSearchMatcher.search]` - 空白クエリは空リスト。複数トークンはタイトル・別名・カテゴリ名への AND 検索で、`SettingId` 重複除外・`collapseKey` 集約（最小 `rank` / `orderIndex`）の後に `rank` 昇順・`orderIndex` 昇順で返す。長音「ー」は保持する。
- `[SettingsSearchAnchors.kt:SettingsAnchorRegistry]` - 登録は `coordinates.isAttached` 時のみ、解除は `token ===` 一致時のみ行い、解決時も `isAttached` と有限値（コンテナ高さ `> 0f`）を検証する。
- `[SettingsSearchState.kt:SettingsSearchStateHolder]` - `onAccountSessionChanged`（初回除く）で全検索状態を破棄して `requestId` を進める。閉鎖中（`closingRequestId != null`）の再オープンは `reopenAfterDismiss = true` で直列化する。`onSheetDismissFinished` は非 null `expectedRequestId` と `closingRequestId` の厳密一致時のみ 1 回消費する。`selectTarget` は `pendingNavigation != null` の間は二重受理しない。
- `[SettingsSearchSheet.kt:SettingsSearchSheet]` - `HycoModalBottomSheet` の常駐 `visible` 契約を守り、Miuix ポータル経由の古い `query` 書き戻しを防ぐため `inputQueryState` を `requestId` 変化または完全閉鎖時のみ同期する。`WindowInsets.ime` / `systemBars` はパディング適用せず一覧最大高算出（`[72f, 460f]` dp、異常時 `240f` dp）のみに使う。
- `[SettingsSearchScrollEffect.kt:executeSettingsSearchScroll]` - 受付・座標待機・初回直前・初回後・補正直前/後・最終確定の全 6 時点で要求ID一致・非競合・最新条件有効性を検査し、補正は `shouldApplyCorrectionPass` が真のとき最大 1 回。`LaunchedEffect(uiState.activeScrollRequest)` のキーに `hasCompetingOverlay` を含めず、競合解消後に旧要求を再起動しない。`CancellationException` は再送出する。

## Side Effects
- `[SettingsSearchAnchors.kt:SettingsAnchorRegistry]` - 内部可変マップ（`containerRegistration`, `registrations`）を更新・削除し、`Modifier.settingsSearchContainer` / `settingsSearchAnchor` が `onGloballyPositioned` と `DisposableEffect` で登録・解除、強調アニメーション、角丸描画を行う。
- `[SettingsSearchState.kt:SettingsSearchStateHolder]` - `MutableStateFlow(_uiState)` と直前検索キャッシュを更新し、必要時に `matcher.search` を同期実行する。
- `[SettingsSearchScrollEffect.kt:SettingsSearchNavigationEffect]` - 競合オーバーレイや `DragInteraction.Start` で `cancelNavigation()` を呼び、`withFrameNanos` 待機・`scrollState.animateScrollTo`・`delay(1_500L)`、および `LiveRegionMode.Polite` の 1.dp 通知ノード更新を行う。
- `[SettingsSearchSheet.kt:SettingsSearchSheet]` - 入力同期、検索語変化時の `listState.scrollToItem(0)`、選択/閉鎖/IME 検索時の `focusManager.clearFocus()` と `keyboardController?.hide()` を実行する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest --tests "com.github.stm7128.hycohyco.ui.settings.search.*"`
- Run: `./gradlew :app:assembleDebug`
