# danmaku

## Overview
Virtual-canvas danmaku layout engine and zero-allocation Compose `Canvas` renderer supporting 16:9 standard playback and 9:16 portrait short playback, collision-avoidance lane assignment, multi-line comment art (CA) scaling, and self-comment highlighting.

## Interface
- `[DanmakuAreaMode.kt:DanmakuAreaMode]` - Typealias to `com.github.stm7128.hycohyco.domain.model.DanmakuAreaMode`.
- `[DanmakuConfig.kt:DanmakuConfig]` - Virtual canvas dimensions (`VIRTUAL_WIDTH`, `VIRTUAL_HEIGHT`, `PORTRAIT_VIRTUAL_WIDTH`, `PORTRAIT_VIRTUAL_HEIGHT`), portrait safe-area constants (`PORTRAIT_SAFE_TOP_MARGIN`, `PORTRAIT_SAFE_BOTTOM_RATIO`), timing constants (`FLOW_DURATION_MS`, `FIXED_DURATION_MS`), lane counts (`DEFAULT_LANE_COUNT`, `PORTRAIT_LANE_COUNT`), font/line-height constants, `STROKE_WIDTH_RATIO`, and helpers `getFontSize(size, isPortraitMode)` and `getLineHeight(size, isPortraitMode)`.
- `[DanmakuConfig.kt:DanmakuDisplaySettings]` - Typealias to `com.github.stm7128.hycohyco.domain.model.DanmakuDisplaySettings`.
- `[DanmakuRenderItem.kt:DanmakuRenderItem]` - Pre-computed render item data class storing split lines, display window (`startMs`..`endMs`), virtual typography metrics, `virtualY`, `virtualCanvasWidth`, and `calculateVirtualX(currentMs, speedScale)`.
- `[DanmakuLayoutEngine.kt:DanmakuLayoutEngine]` - Layout engine object exposing `buildRenderItems(comments, isPortraitMode)` for CA scaling, fixed-comment width auto-fitting, and `NAKA`/`UE`/`SHITA` lane assignment.
- `[DanmakuCanvas.kt:DanmakuCanvas]` - `@Composable` zero-allocation renderer drawing outline, fill, and self-comment border passes onto `nativeCanvas`.

## Invariants
- `[DanmakuLayoutEngine.kt:buildRenderItems]` requires input `comments` sorted in ascending `vposMs` order; `[DanmakuCanvas.kt:DanmakuCanvas]` binary-searches `renderItems` by `startMs` and breaks when `item.startMs > currentPositionMs`, requiring `renderItems` to remain ordered by non-decreasing `startMs`.
- `[DanmakuLayoutEngine.kt:buildRenderItems]` caps multi-line comment total height to `usableHeight * 0.95f` via `heightScale` and caps `UE`/`SHITA` text width to `virtualWidth * 0.94f` via `widthScale`.
- `[DanmakuLayoutEngine.kt:assignNakaLane]` and `[DanmakuLayoutEngine.kt:assignFixedLane]` clamp `spanLanes` to `1..laneCount` using `lineHeight.coerceAtLeast(1f)` and clamp `virtualY` to `[usableTop, (usableBottom - totalHeight).coerceAtLeast(usableTop)]`.
- `[DanmakuRenderItem.kt:calculateVirtualX]` and `[DanmakuCanvas.kt:DanmakuCanvas]` fall back `speedScale` to `1.0f` when `<= 0.1f`; `[DanmakuRenderItem.kt:calculateVirtualX]` clamps `baseDuration` to `>= 1L` and `progress` to `[0f, 1f]`.
- `[DanmakuCanvas.kt:DanmakuCanvas]` caches `Typeface` and `Paint` instances via `remember` outside `Canvas` `onDraw` so no `Paint`/`Typeface` allocations occur inside the draw loop.

## Side Effects
- `[DanmakuCanvas.kt:DanmakuCanvas]` mutates remembered `Paint` instances (`typeface`, `color`, `textSize`, `strokeWidth`, `alpha`) and invokes `save()`, `clipRect()`, `drawText()`, `drawRect()`, and `restore()` on `drawContext.canvas.nativeCanvas`.

## Verification
- Run: `./gradlew :app:assembleDebug`
