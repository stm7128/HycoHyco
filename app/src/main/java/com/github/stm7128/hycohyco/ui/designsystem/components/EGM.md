# ui/designsystem/components

## Overview
HyperOS（Miuix `0.9.4`）および Material You（Material 3）の双方に対応する純粋 UI コンポーネント／オーバーレイ統合ホスト群。ドメインモデル（`ThemeSettings` 以外）・通信エンジンへの依存を持たない。

## Interface
- `[HycoOverlayHost.kt:HycoOverlayHost]`, `[HycoOverlayHost.kt:HycoAnimatedOverlaySlot]` - Activity 単一ウィンドウ最前面にルート `MiuixScaffold` の `popupHost` を占有するオーバーレイ統合ホスト・閉鎖待ちスロット・`hasActiveOverlay` 追跡（およびシート内階層判定用 `LocalInOverlaySheet`）。
- `[HycoScaffold.kt:HycoScaffold]` - 配下画面向け Scaffold ラッパー（HyperOS 時は `popupHost = {}` でルート `HycoOverlayHost` へ委譲し、`isChromeOccluded` に連動して API 33+ ブラー用 `LayerBackdrop` をトップ／ボトムバーへ供給しつつ、`.hycoBackdropSource` 配下の `content` では `LocalHycoChromeBlur provides null` で上書きしてネストした `HycoTopBar` の RenderNode 自己参照ブラークラッシュを防ぐ）。
- `[HycoBlur.kt:HycoChromeBlurMode]`, `[HycoBlur.kt:resolveChromeBlurMode]`, `[HycoBlurApi33.kt:HycoBlurApi33]` - `@RequiresApi(33)` 隔離ヘルパー経由の `miuix-blur` 制御（`rememberLayerBackdrop` 内で `drawRect(backgroundColor)` による不透明背景記録）・API 26〜32 半透明フォールバック・遮蔽時不透明制御。
- `[HycoSheet.kt:HycoModalBottomSheet]` - 常駐 `visible` 契約のデュアルテーマ共通モーダルボトムシート（Miuix `BottomSheetDefaults` 準拠配色、M3 通常シート時は `rememberBottomSheetState` + `SheetValue.Hidden` で `sheetState.hide()` 完了まで閉鎖アニメを維持、`title` / `startAction` / `endAction` / 既定閉じるボタン / ドラッグ・保存中の `allowDismiss` 制御、IME/ナビゲーションバー対応、`LocalInOverlaySheet` 提供、`allowPartialExpand = true` 時は HyperOS・M3 ともに共通の自由高さシートを使用）。
- `[HycoTwoStageSheet.kt:HyperOsTwoStageBottomSheet]`, `[HycoMaterialTwoStageSheet.kt:MaterialTwoStageBottomSheet]`, `[HycoTwoStageSheet.kt:TwoStageSheetBody]`, `[HycoTwoStageSheetState.kt:TwoStageSheetController]`, `[HycoSheetHeader.kt:TwoStageSheetHeader]`, `[HycoSheetHeader.kt:SheetTitleBarRow]`, `[HycoSheetHeightMath.kt]` - HyperOS 時は `MiuixPopupUtils.DialogLayout`、Material You 時はシステムバー外観同期＆ `FLAG_DIM_BEHIND` 解除済みフルスクリーン `Dialog` + `MutableTransitionState` 閉鎖アニメ経由で共通 `TwoStageSheetBody`（M3 時最大幅 `SheetMaxWidth`・横切り欠き配慮・48dp ハンドル・`PredictiveBackHandler` 対応）を描画する。
- `[HycoDialog.kt:HycoAlertDialog]`, `[HycoDialog.kt:HycoCustomDialog]`, `[HycoDatePickerDialog.kt:HycoDatePickerDialog]` - 常駐 `visible` 契約のアラート／`BasicAlertDialog` 準拠（アニメ閉鎖・`AlertDialogDefaults` 形状/色）のカスタム／縦スクロール＆`LocalInOverlaySheet` 対応日付ピッカーダイアログ。
- `[PastCommentDatePickerUtils.kt]` - 過去ログ日付ピッカーの JST 境界・年範囲・選択可否判定の純粋 Kotlin ユーティリティ。
- `[HycoTabs.kt:HycoTabRow]`, `[HycoTabs.kt:resolveHycoTabWidthSpec]` - HyperOS 時は `scrollable` の有無を問わず純正 Miuix `TabRow` / `TabRowWithContour`（`contour = true`）を用いる。タブ幅・表示幅・密度・タブ数・枠の変更で内部の位置計算を再作成し、選択タブへの移動は純正の `LazyListState` に任せる。Material You 時は `PrimaryTabRow`/`SecondaryTabRow`・`PrimaryScrollableTabRow`/`SecondaryScrollableTabRow` を使い、`LocalInOverlaySheet` 時はシート背景色（`BottomSheetDefaults.ContainerColor`）・明示的 `unselectedContentColor`・`edgePadding` 統一を適用。
- `[HycoProgress.kt:HycoProgressIndicator]`, `[HycoProgress.kt:HycoLinearProgressIndicator]`, `[HycoProgress.kt:HycoExpressiveLoadingIndicator]` - 不定・確定進捗（既定トラック色未干渉＋4.dp）と M3 Expressive モーフィング `LoadingIndicator`。
- `[HycoSlider.kt:HycoSlider]`, `[HycoSlider.kt:HycoSliderPreference]` - デュアルテーマ共通スライダー（M3 側は `SliderState` オーバーロードを使用）および `SliderPreference` 対応設定行ラッパー。
- `[HycoPreferences.kt:HycoPreferenceSection]`, `[HycoPreferences.kt:HycoPreferenceDivider]`, `[HycoPreferences.kt:HycoSwitchPreference]`, `[HycoPreferences.kt:HycoArrowPreference]`, `[HycoPreferences.kt:HycoInfoPreference]`, `[HycoPreferences.kt:hycoPreferenceSegmentSurface]` - HyperOS 時は `miuix-preference`（`SwitchPreference` / `ArrowPreference` / `BasicComponent` / `SmallTitle`）準拠の単一カードグループ、Material You 時は外側 `20.dp`／内側 `4.dp`／項目間 `2.dp` ギャップの M3 Expressive セグメントカードリスト。
- `[HycoDropdownPreference.kt:HycoDropdownPreference]` - HyperOS 時 `OverlayDropdownPreference(renderInRootScaffold = true)`、Material You 時 trailing 値アンカー付き `DropdownMenu`（`RoundedCornerShape(16.dp)`）を用い、双方で `TrackOverlayPresence` により戻る操作競合を抑止する単一選択設定行と純粋インデックス解決ヘルパー。
- `[HycoBounceModifier.kt:hycoBounceClick]` - スプリング押下アニメーション＋長押し（`onLongClick`・Haptic フィードバック付き）対応 `Modifier` 拡張。
- `[HycoCard.kt:HycoCard]` - `onLongClick`（Haptic フィードバック付き・M3 側は内部 `Box` に `combinedClickable`／`detectTapGestures`＋`semantics` を配置しリップルと長押し意味論を維持）・`contentPadding`（既定 `16.dp`）対応のデュアルテーマ共通カード（`LocalInOverlaySheet` かつ `LocalIsDarkTheme` 時 HyperOS では `surfaceContainerHighest`、Material You シート内では `surfaceContainerHigh` へ持ち上げ）。
- `[HycoButtons.kt:HycoButton]`, `[HycoButtons.kt:HycoTextButton]` - 文字列版・`RowScope` スロット版・アウトライン／破壊的 (`isDestructive`) 強調表示対応ボタン群（HyperOS 塗りボタンは `HyperOsFilledButtonBlue` / `HyperOsFilledButtonDestructiveRed` × 白文字で WCAG AA ≥ 4.5:1）。
- `[HycoControls.kt:HycoSwitch]`, `[HycoControls.kt:HycoCheckbox]` - 共通トグルスイッチおよびチェックボックス（および `internal` M3 設定行ヘルパー `HycoPreferenceRow`）。
- `[HycoInputs.kt:HycoTextField]`, `[HycoInputs.kt:HycoFilterChip]` - HyperOS 時 Miuix 純正 `TextField`（シート内 `secondaryContainer` / 画面上 `surfaceContainer`）・伏せ字入力 `isObscured` 対応・シート内 `LocalIsDarkTheme` 連動のライト/ダーク別フィルターチップ。
- `[HycoSecureWindowEffect.kt:HycoSecureWindowEffect]` - 表示中の認証画面に限定して対象 `Window`（M3 `ModalBottomSheet` の `Dialog` および親 `Activity`）へ `FLAG_SECURE` を参照カウント管理で付与し、離脱時に元のフラグ状態へ復元する効果。
- `[HycoNavigation.kt:HycoNavIcon]`, `[HycoNavigation.kt:HycoTopBar]`, `[HycoNavigation.kt:HycoBottomBar]`, `[HycoNavigation.kt:HycoBottomBarItem]` - ナビゲーションアイコン・バー群。
- `[HycoPullToRefresh.kt:HycoPullToRefreshBox]` - デュアルテーマ対応 Pull-to-Refresh コンテナ。
- `[HycoText.kt:HycoText]` - `String` / `AnnotatedString` 両対応のデュアルテーマ共通テキスト。
- `[HycoIcon.kt:HycoIcon]` / `[HycoIconButton.kt:HycoIconButton]` - `LocalContentColor`・Miuix `LocalContentColor` 同期付きのデュアルテーマ共通アイコンおよびアイコンボタン。
- `[HycoDivider.kt:HycoHorizontalDivider]`, `[HycoDivider.kt:HycoVerticalDivider]` - デュアルテーマ共通水平／垂直区切り線。
- `[HycoSurface.kt:HycoSurface]` - クリック／非クリック両対応のデュアルテーマ共通サーフェス（背景色に応じた前景色と両 `LocalContentColor` の同期提供）。
- `[HycoHeroEffectBackground.kt:HycoHeroEffectBackground]`, `[HycoHeroEffectBackground.kt:HycoHeroBrandTitle]`, `[HycoHeroEffectBackground.kt:rememberHycoReducedMotion]`, `[HycoHeroEffectShaderApi33.kt:HycoHeroEffectShaderApi33]` - Miuix 公式デモ `OS3_BG_FRAG`（Apache-2.0、改変通知付き）由来の AGSL 動的グラデーション背景（`@RequiresApi(33)` 隔離、`repeatOnLifecycle(RESUMED)` かつ `isAnimating` 時のみ駆動、`RuntimeShader` 例外保護と API 26〜32／動きの軽減時の静止 `Brush` フォールバック、`ON_RESUME` での動きの軽減再評価、AMOLED ダーク時の純黒下部フェード）と、HyperOS グラデーション文字／M3 見出し切替のブランドタイトル。

## Invariants
- すべての共通コンテナ／操作部品は `LocalAppThemeMode.current`（`AppThemeMode.HYPER_OS` vs `AppThemeMode.MATERIAL_YOU`）で分岐し、`LocalContentColor` と Miuix `LocalContentColor` の双方を提供してコントラスト欠落を防ぐ。
- `[HycoSheet.kt:HycoModalBottomSheet]`・`[HycoDialog.kt]` は `renderInRootScaffold = true` と `TrackOverlayPresence(visible)` により `[HycoOverlayHost.kt:HycoOverlayHost]` 最前面 `MiuixPopupHost`（`HycoDarkThemeScope` 適用）へ統合描画される。
- `[HycoBounceModifier.kt:hycoBounceClick]` はリップル競合を防ぐため既定リップルを抑止（`indication = null`）する。
- `[HycoOverlayHost.kt]` 内の純粋スロット状態遷移関数（`reduceOverlaySlotOnTarget`, `reduceOverlaySlotOnDismissFinished`）、`[HycoDropdownPreference.kt]` のインデックス解決関数（`resolveDropdownSelectionIndex`, `resolveFloatOptionIndex`）、`[HycoBlur.kt:resolveChromeBlurMode]`、`[HycoSheetHeightMath.kt]` の自由高さ計算関数群、および `[PastCommentDatePickerUtils.kt]` は JVM 単体テストで検証される。

## Side Effects
- UI 描画および `LocalOverlayCount` の増減追跡以外の副作用（通信・ストレージ永続化）は持たない。`[HycoSecureWindowEffect.kt:HycoSecureWindowEffect]` のみ表示中限定で対象 `Window` の `FLAG_SECURE` を操作し離脱時に元へ戻す。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
- Run: `python .github/scripts/check_designsystem_quarantine.py`
