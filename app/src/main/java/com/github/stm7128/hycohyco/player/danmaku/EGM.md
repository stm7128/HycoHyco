# danmaku

関連する処理と回帰テストは [弾幕の時刻と配置](../../../../../../../../../../doc/flows/danmaku.md) を参照。

## Overview
16:9 通常再生および 9:16 縦型ショート再生に対応した仮想キャンバス弾幕レイアウトエンジンと、ゼロアロケーション Compose `Canvas` レンダラーを提供するパッケージ。衝突回避レーン割り当て、複数行コメントアート (CA) 自動縮小、表示領域モード (`areaMode`)、および自コメント枠線強調を備える。

## Interface
- `[DanmakuAreaMode.kt:DanmakuAreaMode]`: `com.github.stm7128.hycohyco.domain.model.DanmakuAreaMode` への型エイリアス。
- `[DanmakuConfig.kt:DanmakuConfig]`: 仮想キャンバス寸法（`VIRTUAL_WIDTH = 640f`, `VIRTUAL_HEIGHT = 360f`, `PORTRAIT_VIRTUAL_WIDTH = 360f`, `PORTRAIT_VIRTUAL_HEIGHT = 640f`）、縦型安全領域定数（`PORTRAIT_SAFE_TOP_MARGIN = 52f`, `PORTRAIT_SAFE_BOTTOM_RATIO = 0.72f`）、表示時間定数（`FLOW_PRE_APPEAR_MS = 1000L`, `FLOW_POST_APPEAR_MS = 3000L`, `FLOW_DURATION_MS = 4000L`, `FIXED_DURATION_MS = 3000L`）、基準フォント・行高（横 `LINE_HEIGHT_BIG = 43f`, `LINE_HEIGHT_MEDIUM = 30f`, `LINE_HEIGHT_SMALL = 20f` / 縦 `31f`, `24f`, `17f`）、縁取り比率（`STROKE_WIDTH_RATIO = 0.12f`）および `getFontSize` / `getLineHeight` を定義する。
- `[DanmakuConfig.kt:DanmakuDisplaySettings]`: ドメイン層 `DanmakuDisplaySettings` への型エイリアス。
- `[DanmakuRenderItem.kt:DanmakuRenderItem]`: 改行済み行配列・表示区間 `[startMs, endMs)`・仮想寸法・`virtualY`・`virtualCanvasWidth`・`appliedScale`・`appliedSpeedScale`・`effectiveTextScale`（自動縮小込み実効文字倍率）を保持し、`calculateVirtualX(currentMs, speedScale)` を提供する事前計算済み描画モデル。
- `[DanmakuScaleMetrics.kt:DanmakuScaleMetrics]`, `[DanmakuScaleMetrics.kt:DanmakuLayoutScaleSpec]`: 文字倍率（`0.5f..2.0f`）・速度倍率（`0.5f..2.0f`）の正規化、`resolveUsableBounds(isPortraitMode, areaMode)`、`resolvePreAppearMs(speedScale)`、`resolveDurationMs(position, speedScale)`、`resolveMyCommentBorderScale(canvasScale, effectiveTextScale)`（下限 `MIN_EFFECTIVE_BORDER_SCALE = 0.15f`）、基準レーン高さ、95%高さ／固定94%幅上限の計算ヘルパー。
- `[DanmakuLayoutEngine.kt:DanmakuLayoutEngine]`: `buildRenderItems(comments, isPortraitMode, settings)` により `startMs` 昇順整列・CA 縮小・速度反映 `endMs`・`NAKA`/`UE`/`SHITA` 割り当て（固定コメントは整列済み占有リスト＋インプレース期限除去＋満杯時占有統合による $O(N \cdot K_{\max})$ アルゴリズム）を実行する。
- `[DanmakuRenderPipeline.kt:DanmakuRenderPipeline]`, `[DanmakuRenderPipeline.kt:DanmakuRecomputeTarget]`: 全生成経路共通の NG フィルタ＋レイアウト構築および非同期再計算用 `(generation, videoId, ngConfig, scale/speedScale/areaMode)` 照合ヘルパー。
- `[DanmakuCanvas.kt:DanmakuCanvas]`: 描画フェーズで `positionProvider: () -> Long` を各フレーム 1 回だけ読み、半開区間 `[startMs, endMs)` で二分探索描画し、事前計算寸法へビューポート倍率 `scale` のみを乗じて描画する（`settings.scale` の二重乗算なし）。

## Invariants
- `[DanmakuLayoutEngine.kt:buildRenderItems]`: `NAKA` は互換前 1 秒時間窓 (`FLOW_PRE_APPEAR_MS / speedScale`) に基づく負 `startMs` を許容して `startMs` 昇順へ整列し、`[DanmakuCanvas.kt:DanmakuCanvas]` は `startMs` 二分探索で `item.startMs > currentPositionMs` 到達時に走査を打ち切る。
- `[DanmakuScaleMetrics.kt:computeTextMetrics]`: `usableHeight` は `resolveUsableBounds` の範囲に従い、複数行合計高さを `usableHeight * 0.95f`、固定コメント（`UE`/`SHITA`）幅を `virtualWidth * 0.94f` 以内に自動縮小する。
- `[DanmakuLayoutEngine.kt:assignNakaLane]` / `assignContinuousFixedY`: `NAKA` は `selfHeadLeaveScreenMs` と `tailEnterMsArray` により追い越し非衝突を保証し、固定 `UE`/`SHITA` は連続 Y 占有リストを昇順/降順維持で走査して不要な余白や無限膨張を防ぎつつ満杯時は `[usableTop, usableBottom]` にクランプする。`UE` と `SHITA` の相互重複は許容する。
- `[DanmakuRenderItem.kt:calculateVirtualX]` / `[DanmakuCanvas.kt:DanmakuCanvas]`: `appliedSpeedScale` 基準の相対補正のみを行い、レイアウト計算済み `endMs` への速度倍率二重適用を防ぐ。
- `[DanmakuCanvas.kt:DanmakuCanvas]`: `Typeface`・`Paint` インスタンスと背景枠スタイルを `remember` キャッシュし、`onDraw` 内でのオブジェクト生成を行わない。自コメント枠線は `resolveMyCommentBorderScale(canvasScale, item.effectiveTextScale)` に連動する。

## Side Effects
- `[DanmakuCanvas.kt:DanmakuCanvas]`: キャッシュ済み `Paint` の属性（`typeface`, `color`, `textSize`, `strokeWidth`, `alpha`）を書き換え、`drawContext.canvas.nativeCanvas` に対して `save()`, `clipRect()`, `drawText()`, `drawRect()`, `restore()` を呼び出す。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
