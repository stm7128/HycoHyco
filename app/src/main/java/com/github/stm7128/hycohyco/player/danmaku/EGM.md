# danmaku

関連する処理と回帰テストは [弾幕の時刻と配置](../../../../../../../../../../doc/flows/danmaku.md) を参照。

## Overview
16:9 通常再生（公式 Web プレイヤー `nvpc_next` 準拠 `683×384`）および 9:16 縦型ショート再生（公式 `nvpc_next` `isShort = true` 準拠 `360×640`・基準移動幅 `480`）に対応した仮想キャンバス弾幕レイアウトエンジンと、ゼロアロケーション Compose `Canvas` レンダラーを提供するパッケージ。連続 Y 衝突回避（`NAKA`/`UE`/`SHITA`）、複数行コメントアート (CA) の臨界改行・自動縮小、実フォント幅計測、表示領域モード (`areaMode`)、および自コメント枠線強調を備える。

## Interface
- `[DanmakuAreaMode.kt:DanmakuAreaMode]`: `com.github.stm7128.hycohyco.domain.model.DanmakuAreaMode` への型エイリアス。
- `[DanmakuConfig.kt:DanmakuConfig]`: 仮想キャンバス寸法（`VIRTUAL_WIDTH = 683f`, `VIRTUAL_HEIGHT = 384f`, `BASE_WIDTH = 512f`, `NORMAL_FIXED_WIDTH_LIMIT = BASE_WIDTH`, `PORTRAIT_VIRTUAL_WIDTH = 360f`, `PORTRAIT_VIRTUAL_HEIGHT = 640f`, `PORTRAIT_BASE_WIDTH = 480f`）、縦型安全領域定数、表示時間定数（`FLOW_PRE_APPEAR_MS = 1000L`, `FLOW_FRONT_ADJUST_STAGING_MS = 1000L`, `FLOW_POST_APPEAR_MS = 3000L`, `FLOW_BEHIND_ADJUST_VIEW_MS = 1000L`, `FLOW_DURATION_MS = 4000L`, `FIXED_DURATION_MS = 3000L`, `PORTRAIT_FLOW_POST_APPEAR_MS = 4000L`, `PORTRAIT_FLOW_DURATION_MS = 5000L`, `PORTRAIT_FIXED_DURATION_MS = 4000L`, `FIXED_REUSE_GRACE_MS = 200L`）、公式基準フォント・行高・臨界改行定数（16:9 および縦型 `G_`）、最小フォントサイズ安全下限（`MIN_FONT_SIZE = 1f`）、公式縁取り定数（`STROKE_THICKNESS = 2.8f`, `STROKE_ALPHA_RATIO = 0.4f`）および各種算出関数（`getCharSize`, `getResizedLineHeight`, `getResizedFontSize` 含む）を定義する。
- `[DanmakuConfig.kt:DanmakuDisplaySettings]`: ドメイン層 `DanmakuDisplaySettings` への型エイリアス。
- `[DanmakuRenderItem.kt:DanmakuRenderItem]`: 改行済み行配列・描画生存区間 `[startMs, endMs)`・基準移動区間 `[vStartMs, vEndMs)`・仮想寸法・`virtualY`・`virtualCanvasWidth`・`appliedScale`・`appliedSpeedScale`・`effectiveTextScale`・`moveStartX`（16:9 は `597.5f`、縦型は `420f`）・`moveTravelWidth`（16:9 は `512f`、縦型は `480f`）を保持し、`vStartMs..vEndMs` 基準でクランプなし等速外挿する `calculateVirtualX(currentMs, speedScale)` を提供する事前計算済み描画モデル。
- `[DanmakuScaleMetrics.kt:DanmakuScaleMetrics]`, `[DanmakuScaleMetrics.kt:DanmakuLayoutScaleSpec]`: 文字倍率／速度倍率の正規化、`resolveUsableBounds`、`resolvePreAppearMs`、`resolveFrontAdjustStagingMs`、`resolveBehindAdjustViewMs`、`resolveDurationMs(position, speedScale, customDurationMs = null, isPortraitMode = false)`、`resolveMyCommentBorderScale`、`computeTextMetrics`（16:9・縦型共通の臨界改行縮小・`ender`・`full` 上限・公式 `d` 補正・`measureHeight` 総高さ・`measureLineWidth` 注入・安全下限 `1f`）、および既定の幅推定関数を提供する。
- `[DanmakuTextMeasurer.kt:DanmakuTextMeasurer]`: Android `Paint.measureText` を用いたスレッド安全なローカル文字幅計測ファクトリ（`DEFONT`=SANS_SERIF 太字、`GOTHIC`=SANS_SERIF 通常、`MINCHO`=SERIF 通常）。
- `[DanmakuCollisionPlacer.kt:DanmakuCollisionPlacer]`: `NAKA` の連続 Y 空き探索（公式 `getStagingY` / `u(e, f)` 準拠・画面高超過時上下中央配置・Y 重複 `ε = 1e-4f`・期限切れ `occ.vEndMs <= vStartMs` 圧縮除去・満杯時既存区間非破壊での最速解消フォールバック）および固定 `UE`/`SHITA` の `do ... while` 連続 Y 区間衝突判定（画面高超過時 `UE`=上端 / `SHITA`=下端配置・`FIXED_REUSE_GRACE_MS = 200L` 終了猶予・期限切れ `occ.endMs <= startMs` 圧縮除去・満杯時既存区間非破壊での最速終了位置フォールバック）を提供する内部ヘルパー。
- `[DanmakuLayoutEngine.kt:DanmakuLayoutEngine]`: `buildRenderItems(comments, isPortraitMode, settings, measureLineWidth)` により `vposMs` / `no` 安定整列、`isInvisible` 除外、タブ文字の `\u2003\u2003` 正規化、公式 `i_` 準拠の改行分割（`\r\n|\r|\n`）、寸法計算、画面向き別表示時間・`@秒数` 反映、16:9 公式 4:3 基準幅 `512f`（`597.5f → 85.5f - textWidth`・生存余白前後 `1000ms / speedScale`）／縦型基準幅 `480f`（`420f → -60f - textWidth`・5,000ms）に基づく公式 `data.comment.layers` 準拠の 2 レイヤー（`OWNER` 背面 / `MAIN`+`EASY` 前面）別占有リスト配置、および `startMs` / レイヤー Z 順（`OWNER` → `MAIN`/`EASY`） / `no` 昇順整列を実行する。
- `[DanmakuRenderPipeline.kt:DanmakuRenderPipeline]`, `[DanmakuRenderPipeline.kt:DanmakuRecomputeTarget]`: 全生成経路共通の NG フィルタ＋レイアウト構築（Android 実フォント幅計測関数を受け渡し）および非同期再計算用照合ヘルパー。
- `[DanmakuCanvas.kt:DanmakuCanvas]`: `remember(renderItems)` の最大表示時間 `maxItemDurationMs` で動的二分探索窓を求め、描画フェーズで `positionProvider: () -> Long` を各フレーム 1 回だけ読んで抽出範囲を `OWNER`（背面）→ `MAIN`/`EASY`（前面）の 2 パスで走査し半開区間 `[startMs, endMs)` を公式準拠縁取り（`2.8f * scale`・`alpha 0.4`・純黒のみ白縁取り）でゼロアロケーション描画する。再生中（`isAnimating = true`）かつ弾幕表示中のみ `Modifier.preferredFrameRate(FrameRateCategory.High)` で Android 15+ Adaptive Refresh Rate に高フレームレートを申告する。`showFixedComments` による `UE`/`SHITA` 非表示と、`maxVisibleComments`（`0` = 無制限、通常コメントのみ計測し `OWNER`/自コメントは優先描画）の上限制御を描画時フィルタで適用する。

## Invariants
- `[DanmakuLayoutEngine.kt:buildRenderItems]`: `isInvisible` コメントは除外し、改行分割は `\r\n|\r|\n` で行う。公式 `data.comment.layers` 準拠で `OWNER`（index 0・背面）と `MAIN`/`EASY`（index 1・前面）は独立した占有リストで衝突判定する。`NAKA` は先行時間窓と生存余白に基づく負 `startMs` を許容し、配置後に `startMs` → レイヤー Z 順（`OWNER` → `MAIN`/`EASY`） → `no` 昇順で整列する。`[DanmakuCanvas.kt:DanmakuCanvas]` は `maxItemDurationMs` から求めた `minStartMs` で二分探索し、抽出範囲を `OWNER` → `MAIN`/`EASY` の 2 パスで走査描画する。
- `[DanmakuScaleMetrics.kt:computeTextMetrics]`: 16:9 と縦型ショート（`isPortraitMode = true`）の双方で `ender` なし時の臨界改行縮小、`full` に応じた固定幅上限（16:9 は `512f`/`683f`、縦型は `338.4f`/`360f`）、臨界改行＋横幅超過時の公式 `d` 補正（二重縮小せず元サイズへ比率再適用）、公式 `measureHeight` 総高さ（`lines.size > 1` で `lineHeight * (lines.size - 1) + charSize`、単行で `charSize`）、および最小安全下限（`1f`）を適用する。95% 高さ縮小と 10px 強制拡大は行わず、縦型ショートの上下安全領域（`52f` / `0.72` 比率）は維持する。
- `[DanmakuCollisionPlacer.kt:DanmakuCollisionPlacer]`: 画面高超過（`totalHeight >= usableHeight`）時は `UE`=`usableTop`、`SHITA`=`usableBottom - totalHeight`、`NAKA`=`usableTop - (totalHeight - usableHeight) / 2f` を返す。通常時は `do ... while` で連続 Y 空き探索し、満杯時も既存占有区間の `topY` / `bottomY` / `endMs` を書き換えて融合・延長せず独立エントリとして追加する。期限切れはインプレース圧縮除去（`NAKA`: `occ.vEndMs <= vStartMs`、固定: `occ.endMs <= startMs`）で抑止する。固定 `UE`/`SHITA` は `occ.endMs - startMs <= FIXED_REUSE_GRACE_MS`（`200ms`）を再利用可能とし、`UE` と `SHITA` の相互重複は許容する。
- `[DanmakuRenderItem.kt:calculateVirtualX]` / `[DanmakuCanvas.kt:DanmakuCanvas]`: `appliedSpeedScale` 基準の相対補正のみを行い、`vStartMs..vEndMs` への速度倍率二重適用を防ぎつつ、クランプなし等速外挿で画面外からの滑らかな出入りを実現する。
- `[DanmakuCanvas.kt:DanmakuCanvas]`: `Typeface`・`Paint`・`FontMetrics`・`maxItemDurationMs` を `remember` キャッシュし、`onDraw` 内でのオブジェクト生成を行わない。

## Side Effects
- `[DanmakuCanvas.kt:DanmakuCanvas]`: キャッシュ済み `Paint` の属性（`typeface`, `color`, `textSize`, `strokeWidth`, `alpha`）を書き換え、`drawContext.canvas.nativeCanvas` に対して `save()`, `clipRect()`, `drawText()`, `drawRect()`, `restore()` を呼び出す。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
