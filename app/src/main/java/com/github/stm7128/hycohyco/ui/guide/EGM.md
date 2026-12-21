# ui/guide

## Overview
初回セットアップ画面と設定画面で共通利用する、オフライン完結の操作ガイドおよび Compose アニメーション実演を提供するパッケージ。

## Interface
- `[OperationGuideModel.kt:GuideItemId]`, `[OperationGuideModel.kt:GuideEntryContext]`, `[OperationGuideModel.kt:GuideItemSpec]`, `[OperationGuideModel.kt:buildGuideItemSpecs]`: 6 項目の安定 ID・入口区分・現行実装照合済みの説明文生成関数。
- `[OperationGuideTags.kt:OperationGuideTags]`: ガイドシート・一覧・項目・デモ操作用の安定 testTag 定数。
- `[GuideDemoVisibility.kt:computeDemoVisibleFraction]`, `[GuideDemoVisibility.kt:computeMinimalDemoScrollDelta]`, `[GuideDemoVisibility.kt:GuideDemoBoundsRegistry]`: デモ描画領域と `LazyColumn` 表示領域の交差可視率（実効高さ `min(demoHeight, viewportHeight)` 基準、開始 60% / 停止 25%）・1 回限定最小自動スクロール量・セッション分離座標レジストリ。
- `[GuideDemoAutoScroll.kt:measureDemoVisibilitySnapshot]`, `[GuideDemoAutoScroll.kt:performMinimalDemoScroll]`: 可視率/測定可否スナップショット取得と、初回展開・手動再実演で共用する手動ドラッグ優先の最小自動スクロール処理。
- `[GuideDemoPlaybackState.kt:GuideDemoPhase]`, `[GuideDemoPlaybackState.kt:GuideDemoPlaybackState]`, `[GuideDemoPlaybackState.kt:isReducedMotionScale]`: 再生フェーズ・不変スナップショット（保留中手動再実演要求 `pendingReplayItemId` / `pendingReplayRequestId` を含む）・倍率ゼロ判定関数。
- `[GuideDemoPlaybackController.kt:GuideDemoPlaybackController]`: 同時再生 1 件・世代管理・展開セッション管理・可視率ヒステリシス・手動再実演の可視率判定と保留要求/取消・他シート/ライフサイクル/閉鎖停止を担う純粋状態機械。
- `[GuideDemoTimeline.kt:GuideDemoConfig]`, `[GuideDemoTimeline.kt:computeHomeTabDemoFrame]`, `[GuideDemoTimeline.kt:computeLongPressDemoFrame]`, `[GuideDemoTimeline.kt:computeFullscreenDemoFrame]`: デモ 1〜3 の純粋タイムライン計算。
- `[GuideDemoTimelineSecondary.kt:computeQueueDemoFrame]`, `[GuideDemoTimelineSecondary.kt:computeOfflineDemoFrame]`, `[GuideDemoTimelineSecondary.kt:computeSettingsSearchDemoFrame]`: デモ 4〜6 の純粋タイムライン計算。
- `[GuideDemoAnimationScale.kt:LocalGuideAnimationScaleOverride]`, `[GuideDemoAnimationScale.kt:rememberSystemAnimatorDurationScale]`: ガイド表示中（`enabled == true`）のみ `Settings.Global.ANIMATOR_DURATION_SCALE` を監視し、再表示フレームで最新値を同期取得する（倍率 0 以下の静止図切替判定専用・二重補正なし）。
- `[GuideDemoPrimitives.kt:GuideMiniVideoArt]`, `[GuideDemoPrimitives.kt:GuideFingerOverlay]`, `[GuideDemoPrimitives.kt:GuideStatusPill]`: テーマ連動の架空動画背景・指インジケーター・波紋・状態チップ。
- `[GuideHomeTabDemo.kt:GuideHomeTabDemo]`, `[GuidePlayerDemo.kt:GuideLongPressDemo]`, `[GuidePlayerDemo.kt:GuideFullscreenDemo]`, `[GuideQueueOfflineDemo.kt:GuideQueueDemo]`, `[GuideQueueOfflineDemo.kt:GuideOfflineDemo]`, `[GuideSettingsSearchDemo.kt:GuideSettingsSearchDemo]`: 6 種類の Compose 操作デモ。
- `[GuideDemoHost.kt:GuideDemoHost]`, `[GuideDemoHost.kt:GuideDemoSemantics]`: `Animatable` + `tween(LinearEasing)` で 1 回のみ再生し、実デモ描画領域（`demoFrame`）の座標のみを `GuideDemoBoundsRegistry` へ報告するホスト。`testTag(demoFrame)` は `clearAndSetSemantics {}` の前に配置し、TalkBack 非影響のままテストから実測座標を取得可能にする。
- `[GuideDemoStaticPreview.kt:GuideDemoStaticPreview]`: 単独利用時のフォールバック静止図。
- `[OperationGuideContent.kt:OperationGuideContent]`: 初期全閉じ・同時展開 1 件までのアコーディオン一覧（`LazyColumn` 座標通知対応）。
- `[OperationGuideSheet.kt:OperationGuideSheet]`: `HycoModalBottomSheet`（常設 `visible` 契約）に非表示時監視抑止・交差可視率監視・初回/手動再実演共通の手動操作優先最小自動スクロール・保留再実演取消・他シート競合抑止を統合した共通シート。

## Invariants
- 初期状態は全項目が閉じ、同時展開・同時再生は最大 1 件。1 回あたり 3.8〜4.4 秒で終了し、無限ループは禁止。
- 折りたたみ・他項目切替・画面外スクロール・シート閉鎖開始・バックグラウンド移行・破棄で即時停止し、復帰しただけで勝手に再開しない。
- 操作ガイドおよびデモは **副作用ゼロ**：ExoPlayer・動画再生・ダウンロード・API 通信・設定保存・履歴記録・アカウント操作・IME 起動・音量/輝度変更・画面回転・権限要求・通知送信を一切実行しない。
- デモ内部の疑似ボタンや指位置は `clearAndSetSemantics {}` で TalkBack から除外し、実際の「停止」「もう一度見る」ボタンのみ操作可能にする。
- `PlayerGestureMode.DISABLED`（輝度・音量無効）を中央上下スワイプ（全画面切替・最小化）や長押し 2 倍速の無効化として誤案内しない。
- システムアニメーション倍率が 0 以下のときは静止図を表示し、機能しない再生ボタンを表示しない。

## Side Effects
- `[GuideDemoAnimationScale.kt:rememberSystemAnimatorDurationScale]`: ガイド表示中（`visible == true`）のみ `ContentObserver` で `Settings.Global.ANIMATOR_DURATION_SCALE` の変化を読み取り監視する（書込なし）。
- `[OperationGuideSheet.kt:OperationGuideSheet]`: ガイド表示中のみ `LifecycleEventObserver` を登録し、展開直後のデモ非可視時のみ手動ドラッグ優先で 1 回限りの `animateScrollBy` を実行する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest --tests "*OperationGuideModelTest" --tests "*GuideDemoTimelineTest" --tests "*GuideDemoPlaybackControllerTest" --tests "*GuideDemoReplayControllerTest" --tests "*GuideDemoVisibilityTest" :app:assembleDebug :app:assembleDebugAndroidTest`
- 注記: AndroidTest（`OperationGuideSheetAndroidTest` / `OperationGuideVisibilityAndroidTest` / `OperationGuideReplayAndroidTest`）は実測座標ベースでコンパイル・APK 組み立てまで確認済み。端末・エミュレータ上の実行（`connectedDebugAndroidTest`・目視・TalkBack・画面回転）は実機確認待ち。
