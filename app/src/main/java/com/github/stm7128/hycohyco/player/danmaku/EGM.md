# danmaku

## Overview
Virtual-canvas danmaku layout engine and zero-allocation Compose `Canvas` renderer supporting 16:9 standard playback and 9:16 portrait short playback, collision-avoidance lane assignment, multi-line comment art (CA) scaling, and self-comment highlighting.

## Interface
- `[DanmakuAreaMode.kt:DanmakuAreaMode]` - Typealias to `com.github.stm7128.hycohyco.domain.model.DanmakuAreaMode`.
- `[DanmakuConfig.kt:DanmakuConfig]` - Virtual canvas dimensions (`VIRTUAL_WIDTH`, `VIRTUAL_HEIGHT`, `PORTRAIT_VIRTUAL_WIDTH`, `PORTRAIT_VIRTUAL_HEIGHT`), portrait safe-area constants (`PORTRAIT_SAFE_TOP_MARGIN`, `PORTRAIT_SAFE_BOTTOM_RATIO`), timing constants (`FLOW_DURATION_MS`, `FIXED_DURATION_MS`), lane counts (`DEFAULT_LANE_COUNT`, `PORTRAIT_LANE_COUNT`), font/line-height constants, `STROKE_WIDTH_RATIO`, and helpers `getFontSize(size, isPortraitMode)` and `getLineHeight(size, isPortraitMode)`.
- `[DanmakuConfig.kt:DanmakuDisplaySettings]` - Typealias to `com.github.stm7128.hycohyco.domain.model.DanmakuDisplaySettings`.
- `[DanmakuRenderItem.kt:DanmakuRenderItem]` - Pre-computed render item data class storing split lines, display window (`startMs`..`endMs`), virtual typography metrics, `virtualY`, `virtualCanvasWidth`, `appliedScale`, `appliedSpeedScale`, `effectiveTextScale`（自動縮小込み実効文字倍率）, and `calculateVirtualX(currentMs, speedScale)`.
- `[DanmakuScaleMetrics.kt:DanmakuScaleMetrics]`, `[DanmakuScaleMetrics.kt:DanmakuLayoutScaleSpec]` - 文字倍率（`0.5f..2.0f`）・速度倍率（`0.5f..2.0f`）の正規化、`resolveMyCommentBorderScale(canvasScale, effectiveTextScale)`（下限 `MIN_EFFECTIVE_BORDER_SCALE = 0.15f`）、基準レーン高さ／重複なしレーン数、95%高さ／固定94%幅上限の計算ヘルパー。
- `[DanmakuLayoutEngine.kt:DanmakuLayoutEngine]` - `buildRenderItems(comments, isPortraitMode, settings)` で CA スケーリング・固定幅制限・速度反映済み `endMs` と `NAKA`/`UE`/`SHITA` 割り当て（固定コメントは整列済み占有リスト＋インプレース期限除去＋満杯時占有統合により $O(N \cdot K_{\max})$ で配置）を行う。
- `[DanmakuRenderPipeline.kt:DanmakuRenderPipeline]`, `[DanmakuRenderPipeline.kt:DanmakuRecomputeTarget]` - 通常・ショート全生成経路の共通パイプラインと非同期再計算用 `(generation, videoId, ngConfig, scale/speedScale)` 照合ヘルパー。
- `[DanmakuCanvas.kt:DanmakuCanvas]` は `positionProvider: () -> Long` の位置を `Canvas` の描画フェーズで各描画につき一度だけ読み、レイアウト計算済みの `DanmakuRenderItem` に対してビューポート倍率 `scale` のみを乗じて描画する（`settings.scale` の二重乗算なし）。

## Invariants
- `[DanmakuLayoutEngine.kt:buildRenderItems]` requires input `comments` sorted in ascending `vposMs` order; `[DanmakuCanvas.kt:DanmakuCanvas]` binary-searches `renderItems` by `startMs` and breaks when `item.startMs > currentPositionMs`, requiring `renderItems` to remain ordered by non-decreasing `startMs`.
- `[DanmakuScaleMetrics.kt:computeTextMetrics]` は `settings.scale` 反映後の寸法に対して複数行合計高さを `usableHeight * 0.95f`、固定コメント（`UE`/`SHITA`）幅を `virtualWidth * 0.94f` に制限する。
- `[DanmakuLayoutEngine.kt:assignNakaLane]` and `[DanmakuLayoutEngine.kt:assignFixedLane]` は `baseLaneHeight` と動的 `laneCount` に基づき `spanLanes` を計算し、`NAKA` の `selfHeadLeaveScreenMs` 判定および縦グリッド占有によりスケール別レーン重複を防止する。
- `[DanmakuRenderItem.kt:calculateVirtualX]` と `[DanmakuCanvas.kt:DanmakuCanvas]` は `appliedSpeedScale` を基準に相対速度のみを補正するため、レイアウト計算済みの `endMs` に対して速度倍率を二重適用しない。
- `[DanmakuCanvas.kt:DanmakuCanvas]` caches `Typeface` and `Paint` instances via `remember` outside `Canvas` `onDraw` so no `Paint`/`Typeface` allocations occur inside the draw loop.

## Side Effects
- `[DanmakuCanvas.kt:DanmakuCanvas]` mutates remembered `Paint` instances (`typeface`, `color`, `textSize`, `strokeWidth`, `alpha`) and invokes `save()`, `clipRect()`, `drawText()`, `drawRect()`, and `restore()` on `drawContext.canvas.nativeCanvas`.

## Verification
- Run: `./gradlew :app:assembleDebug`
