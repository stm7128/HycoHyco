# ui/main

## Overview
ボトムタブナビゲーション、トップバー、通常／全画面／ミニ／PiP プレイヤーオーバーレイ、ショート連続視聴オーバーレイ、およびユーザー・マイリスト・シリーズ・共通動画アクションシートを統合統括するメインアプリケーションシェル。

## Interface
- `[MainTab.kt:MainTab]` - 日本語見出しと `HycoNavIcon` ペアを持つトップレベルタブ列挙（`HOME`, `SHORTS`, `SEARCH`, `LIBRARY`, `SETTINGS`）。
- `[MainShellTopBar.kt:MainShellTopBar]` - `MainTab.HOME` 時はアイコン＋`"HycoHyco"`、他タブ時は `selectedTab.title` を表示するトップバー。
- `[MainShellScreen.kt:MainShellScreen]` - タブ画面切替・全画面／画面向き同期・`HycoOverlayHost`（`hasActiveOverlay` 伝搬による戻る操作抑止）・`HycoDarkThemeScope(enabled = isFullscreen)` 常駐配置を統括し、`isChromeOccluded` 制御・設定サブ画面表示中 (`isSettingsSubPageActive`) のトップバー非表示・`SettingsScreen` への外部競合オーバーレイ通知（`MINI` プレイヤーは除外）・`innerPadding` の各画面 `contentPadding` 伝搬を担う最上位シェル。
- `[MainShellPlaybackActions.kt:MainShellPlaybackActions]`, `[MainShellPlaybackActions.kt:LocalCollectionQueuePlayHandler]` - 通常／ショート／プレイリスト・コレクション（シリーズ・マイリスト・あとで見る）キュー付き再生およびタグ検索の起動アクションを束ねる状態ホルダーと CompositionLocal。
- `[MainShellOverlayHelpers.kt]` - `launchPlayStandardOrShort`・`launchShortOpenFromShell`・`launchSearchTagFromShell`・`sanitizeSelectedTab`・`releaseShortsForStandardPlayback` を提供する `internal` ヘルパー。
- `[MainShellAuxiliaryOverlays.kt:MainShellAuxiliaryOverlays]` - `ShortsPagerScreen`（オーバーレイモード＋`hasActiveOverlay` 伝搬）、`HycoAnimatedOverlaySlot` 経由の `UserDetailSheet` / `MylistDetailSheet` / `SeriesDetailSheet`・Morphe 風 `AppUpdateSheet`・常駐 `PlaybackStatsSheet`（ストーリー表示中は背後へ退避）の統合ホスト、および起動時自動アップデートチェック・PiP 遷移時の補助オーバーレイ自動閉鎖を担う。
- `[MainShellScreen.kt:MainShellScreen]` 末尾に全画面ダーク `PlaybackStatsStoryOverlay` を最前面配置し、「もう一度見る」押下時はシート・ストーリー双方を閉じて動画再生を起動する。
- `[AppUpdateSheet.kt:AppUpdateSheet]`, `[AppUpdateInstallControls.kt:AppUpdateInstallControls]`, `[AppUpdateCategoryCard.kt:AppUpdateCategoryCard]`, `[AppUpdateCategoryCard.kt:UpdateTimelineBody]` - 複数未適用バージョンを縦タイムライン線（先頭強調ドット・後続中間ドット）で連結表示し、いずれかに `important` が含まれればヘッダー「推奨更新」を点灯させる重要お知らせ＋カテゴリ別カード＋方式選択チップ／進捗／再試行・中止操作を備えた Morphe 風更新案内ボトムシート。
- `[AppUpdateInstallControls.kt:AppUpdateInstallControls]` は利用不可の方式に状況再確認と方式切替を案内する。標準方式の権限待ちでは設定を開く操作とキャッシュ済み APK のインストール再試行を表示する。
- `[MainShellPlayerOverlays.kt:MainShellPlayerOverlays]` - `PlayerSheetContent`（展開/全画面/PiP、`onOpenShort` キュー配線付き）・`FloatingMiniPlayer`（PiP 遷移時は `ExitTransition.None`）・`PlayerPredictiveBackHandler`（`!hasActiveOverlay` ガード付き）のオーバーレイホスト。
- `[MainShellVideoActionHost.kt:ProvideVideoItemActionHost]`, `[MainShellVideoActionHost.kt:MainShellVideoActionHost]` - `LocalVideoItemActionDispatcher` を供給し、`VideoItemActionSheet`・汎用 `AddToPlaylistSheet`（未ログイン制御込み）・`HycoUrlShareSheet` および再生キュー（即時再生時は `releaseShortsForStandardPlayback` 経由）／あとで見る／オフライン保存／投稿者遷移を単一ルートで統括するホスト。

## Invariants
- `[MainShellScreen.kt:MainShellScreen]` は通常プレイヤーとショートの再生排他を保証する：`MainTab.SHORTS` 進入時やショート開始時は `playerViewModel.closePlayer()` を呼び、通常動画再生（`launchPlayStandardOrShort` およびアクションメニュー即時再生）時は `releaseShortsForStandardPlayback` によりショート側オーバーレイ解除・再生停止・タブ退避を行ってから共有プレイヤーを起動する。
- `[MainShellScreen.kt:MainShellScreen]` は `isInPip || isFullscreen` 時に `HycoScaffold` を隠し、`MainTab.SHORTS` 時に `MainShellTopBar` を隠し、`playerUiState.displayMode != PlayerDisplayMode.EXPANDED` で `isFullscreen` を解除する。
- `[MainShellScreen.kt:MainShellScreen]` は `showShortsBottomTab == false` 時に `visibleTabs` から `MainTab.SHORTS` を除外し、`MainTab.SHORTS` 指定を `MainTab.HOME` へ補正する。
- `[MainShellPlayerOverlays.kt:MainShellPlayerOverlays]` は `!isFullscreen && !isInPip && playerUiState.displayMode == PlayerDisplayMode.EXPANDED` 時のみ `PlayerPredictiveBackHandler` を有効化し、PiP 中は `FloatingMiniPlayer` を即非表示とする。
- `[MainShellPlayerOverlays.kt:MainShellPlayerOverlays]` は展開からミニへ移る際に展開側をフェードアウトさせる。PiP 中の退出は即時とし、ミニプレイヤーには `imePadding()` 適用後のホスト制約を渡す。
- `[MainShellScreen.kt:MainShellScreen]` は `[MainShellVideoActionHost.kt:ProvideVideoItemActionHost]` を必ず `HycoOverlayHost` の**内側**に配置し、`MiuixPopupHost()` 描画と `LocalOverlayCount`（`hasActiveOverlay` による戻る操作抑止）を有効化した状態で全動画カードからアクションシートを起動できるようにする。
- `[MainShellVideoActionHost.kt:MainShellVideoActionHost]` は `AccountSessionTracker.state` と `AuthRepository.userSession` の変化（`generation`・`userId`・`isLoggedIn`・Cookie）を監視し、セッション変更や再認証時に開いている共通アクションシート・プレイリスト追加シート・共有シートを即座に閉じて旧セッション由来アクションの誤送信を防ぐ。動画カードの単体オフライン保存はコルーチンで予約し、成否が返ってからトーストを表示する。
- `[AppUpdateSheet.kt:AppUpdateSheet]` はダウンロード・適用中の閉じ要求から進捗を保護する。シートが通知前に隠れるテーマでは、同じ進捗とスクロール位置で再表示する。

## Side Effects
- `[MainShellScreen.kt:MainShellScreen]` はホスト `Activity` の `requestedOrientation`（`SCREEN_ORIENTATION_SENSOR_LANDSCAPE` / `UNSPECIFIED`）と `WindowCompat.getInsetsController` によるシステムバー表示状態を変更する。
- `[MainShellScreen.kt:MainShellScreen]` および `[MainShellPlayerOverlays.kt:MainShellPlayerOverlays]` は `PlayerViewModel`・`ShortsViewModel`・`SearchViewModel` の再生／検索状態を更新し、`PipHelper.enterPip(activity)` を呼び出す。

## Verification
- Run: `./gradlew :app:assembleDebug`
