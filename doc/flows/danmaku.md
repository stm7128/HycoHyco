# 弾幕の時刻と配置

[依頼別の案内](../00_overview.md) ｜ [担当モジュール](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/EGM.md)

[DanmakuRenderPipeline](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuRenderPipeline.kt) はフィルタ後のコメントと表示設定をレイアウトへ渡す。再計算結果が対象動画に対応するか確認する。表示位置がずれたら、投稿時刻、配置済み項目、描画時刻の順に追う。

## 座標系・寸法・コマンド

- [DanmakuConfig](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuConfig.kt) の基準では 16:9 仮想画面は `683×384`（公式 Web プレイヤー `nvpc_next` 準拠・基準領域 `BASE_WIDTH = 512`）、9:16 縦型ショートは `360×640`（公式 `nvpc_next` `isShort = true` 準拠・基準移動幅 `PORTRAIT_BASE_WIDTH = 480`・`G_` 一次式）。固定コメント（`UE`/`SHITA`）の横幅上限は 16:9 で通常 `512` / `full` 指定時 `683`、縦型は通常 `338.4`（幅の 94%） / `full` 指定時 `360`（画面全幅 100%）。
- [CommentCommandParser](../../app/src/main/java/com/github/stm7128/hycohyco/domain/model/CommentCommandParser.kt) は公式 `nvpc_next` の `it(e)` に準拠し、`position` / `size` / `font` / 色 / `@秒数` の重複指定をすべて**先勝ち**（最初に現れた有効値を採用し後続で上書きしない）で解釈する。
- [DanmakuScaleMetrics](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuScaleMetrics.kt) が表示領域・倍率・臨界改行縮小（`big >= 3` / `medium >= 5` / `small >= 7` 行）・固定コメント横幅超過オートフィット・臨界改行＋横幅超過時の公式 `d` 補正（二重縮小せず元サイズへ縮小率を掛け直す）・公式 `measureHeight` 総高さ（`lines.size > 1` は `lineHeight * (lines.size - 1) + charSize`、単行は `charSize`）・最小安全下限（`1.0f`、旧 `10.0f` 強制拡大および 95% 高さ縮小は撤廃）を 16:9 と縦型ショートの双方へ一貫適用する。`ender` 指定時は臨界改行縮小を無効化する。縦型ショートの上下セーフエリア（上部 `52.0f`・下部 `0.72` 比率）はスマホ UI 回避のため維持する。
- [DanmakuLayoutEngine](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutEngine.kt) は本文行生成時にタブ文字 `\t` を `\u2003\u2003`（全角 em スペース 2 文字）へ正規化し、公式 `i_` 準拠の `\r\n|\r|\n` で改行分割して幅計測と描画の双方へ一貫反映する。
- 文字幅は [DanmakuTextMeasurer](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuTextMeasurer.kt) の `Paint.measureText` で実測し、JVM テストや未指定時は既定の推定関数（全角 `1.0em` / 半角 `0.55em`）へフォールバックする。フォントウェイトは計測・描画とも公式準拠（`defont`=`SANS_SERIF` 太字、`gothic`=`SANS_SERIF` 通常、`mincho`=`SERIF` 通常）で一致させ、どちらも [DanmakuFontRegistry](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuFontRegistry.kt) の同一 `Typeface` スナップショットを参照する。
- `invisible` 指定のコメントはレイアウト時に除外され、描画アイテムを生成しない。

## 時間軸とソート順

- 流れる `NAKA` は等速で投稿時刻の 1 秒前を基準開始 `vStartMs` とする。基準通過時間は `(FLOW_PRE_APPEAR_MS + (customDurationMs ?: defaultPostAppearMs)) / speedScale` をミリ秒に切り捨てた値（最小 `1ms`）。既定の基準後表示時間は 16:9 が `FLOW_POST_APPEAR_MS`（`3000ms`・計 `4000ms`）、縦型ショートが `PORTRAIT_FLOW_POST_APPEAR_MS`（`4000ms`・計 `5000ms`）。16:9 では公式 `nvpc_next`（`w_`）準拠で基準前後に生存余白（`frontAdjust = 1000ms / speedScale`, `behindAdjust = 1000ms / speedScale`）を付与した `startMs = vStartMs - frontAdjust` / `endMs = vEndMs + behindAdjust` を描画生存期間とする（縦型ショートは既存 M87 の `startMs = vStartMs` / `endMs = vEndMs`・`5000ms` を維持）。例として 16:9 で投稿時刻 `500ms`・速度 `1.0` なら `vStartMs = -500`, `vEndMs = 3500`, 描画生存区間は `[-1500, 4500)`。冒頭で負の開始時刻をゼロへ丸めない。
- 固定の `UE` と `SHITA` は `customDurationMs ?: defaultFixedMs`（既定は 16:9 が `3000ms`、縦型ショートが `4000ms`）。流れる速度の影響を受けない。自分の投稿にも同じ時刻の規則を適用する。`@秒数` はパーサーで `100ms..60_000ms` にクランプされる。
- 動画尺 `contentLengthMs` が指定されている場合、終了時刻 `vEndMs` が `contentLengthMs` を超えるコメントは公式 `w_` 準拠で `vEndMs = contentLengthMs`・`vStartMs = contentLengthMs - durationMs` へ前倒しする。
- [DanmakuLayoutEngine](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutEngine.kt) の `buildRenderItems` は配置前に `vStagingMs`（`startMs`）→ `no` 昇順で安定整列し、公式 `data.comment.layers` 準拠の 2 レイヤー（`OWNER` 背面 / `MAIN`+`EASY` 前面）別占有リストで配置した後に `startMs` → レイヤー順 → `vposMs` → `no` 昇順で整列する。
- [DanmakuCanvas](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuCanvas.kt) は `remember(renderItems)` で算出した最大表示時間（`maxItemDurationMs`）から二分探索の起点を求め、[DanmakuFrameSelector](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuFrameSelector.kt) の再利用スクラッチバッファ上で FIFO 押し出し（上限超過時は古い通常コメントから退場し新しいコメントを優先）と公式 Z 順（`OWNER` 背面 → `MAIN`/`EASY` 前面、同一レイヤー内は `vposMs` 昇順 → `no` 昇順）インプレース整列を行ってゼロアロケーション描画する。`@60` 等の長時間コメントも欠落させず、公式準拠縁取り（`2.8f * scale`・`alpha 0.4`・純黒のみ白縁取り）を維持する。

## 連続 Y 衝突判定と再描画

1. [DanmakuCollisionPlacer](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuCollisionPlacer.kt) の `assignContinuousNakaY` は公式 `getStagingY` / `u(e, f)` に準拠し、画面高超過（`totalHeight >= usableHeight`）時は上下中央（`usableTop - (totalHeight - usableHeight) / 2f`）を返す。通常時は `CommentFork` ごとのアクティブな先行 `NAKA` 占有区間リストに対して `usableTop` から `do ... while` の連続 Y 空き探索を行う（Y 重複 `ε = 1e-4f`、公式 `u(e, f)` 衝突判定 `e.initialX <= x(f, e.vStartMs) + f.width || x(e, f.vEndMs) <= f.targetX + f.width`、期限切れ `occ.vEndMs <= vStartMs` をインプレース除去）。16:9 は基準幅 `512`（`597.5 → 85.5 - textWidth`）、縦型ショートは公式基準幅 `480`（`420 → -60 - textWidth`）を用いて実移動速度と衝突判定を一致させる。満杯時も既存区間を破壊・融合せず、公式 `F_` に準拠した決定論的一様分散（`[usableTop, usableBottom - totalHeight]`）へ配置して独立追加する。
2. [DanmakuRenderItem](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuRenderItem.kt) の X 座標計算は `vStartMs..vEndMs`、`moveStartX` / `moveTravelWidth`（16:9 は `597.5` / `512`、縦型は `420` / `480`）、配置時の `appliedSpeedScale` を用い、進捗率を `0f..1f` にクランプせず等速外挿する。これにより 16:9 画面右端 `683` 外側から滑らかに入り左端 `0` 外側へ抜ける。設定変更後、再配置前のフレームで新しい倍率を重ねない。
3. 固定コメント（`UE`/`SHITA`）は `CommentFork` ごとに上と下で別々の連続 Y 占有区間を管理する。画面高超過（`totalHeight >= usableHeight`）時は公式 `getStagingY` 準拠で `UE`=`usableTop`、`SHITA`=`usableBottom - totalHeight` を返す。通常時は期限切れ（`occ.endMs <= startMs`）をインプレース除去したうえで、残存時間が `FIXED_REUSE_GRACE_MS`（`200ms`）以下の先行コメントを除外し、`do ... while` で重なる区間があれば `UE` は `occ.bottomY`、`SHITA` は `occ.topY - totalHeight` へ移動して再スキャンする。上と下の相互交差および別 `CommentFork` 間の重複は許容する。満杯時も既存区間の `topY` / `bottomY` / `endMs` を書き換えて融合・延長せず、公式 `F_` 準拠の決定論的一様分散へ配置して独立追加する。
4. 描画時は仮想座標を等比変換し、再利用する `Paint.FontMetrics` と `charSize`（`fontSize / 0.8f`）基準で各行の基準線を補正する。縁取り幅と行高は別に決める。自コメント枠は `totalHeight` と実際に適用した文字倍率に連動させる。

## 再現できる範囲と残る差異

### 再現できる範囲
- 16:9 仮想座標 `683×384`（固定幅通常 `512` / `full` `683`、`NAKA` 4:3 基準幅 `512` の `597.5 → 85.5 - textWidth` クランプなし等速外挿）、9:16 縦型ショート仮想座標 `360×640`（公式 `isShort = true` `G_` 一次式、基準移動幅 `480` の移動軌跡 `420 → -60 - textWidth`、表示時間 `5000ms` / `4000ms`、固定幅上限通常 `338.4` / `full` `360`）、公式一次式による行高・臨界改行縮小・`ender` による無効化・臨界改行＋横幅超過時の公式 `d` 補正・`measureHeight` 総高さ・極小フォント維持（下限 `1.0f` のみ）・タブ文字の `\u2003\u2003` 置換・`\r\n|\r|\n` 改行分割・コマンド重複先勝ち（`it(e)`）・画面高超過時の `UE`/`SHITA`/`NAKA` Y 配置。
- `invisible` 除外、`@秒数` 表示時間延長、動的二分探索窓、同一 `vposMs`・`no` 昇順の段組み、公式 `data.comment.layers` 準拠の 2 レイヤー分離（`OWNER` 背面 → `MAIN`/`EASY` 前面）、公式準拠縁取り（`2.8px`・`alpha 0.4`・純黒のみ白縁取り）、連続 Y 衝突判定（公式 `u(e, f)` 追い越し回避・固定 `do ... while` 探索と `200ms` 終了猶予・満杯時非破壊フォールバック）、公式ウェイト準拠（`defont`=太字 / `gothic`・`mincho`=通常）。

### 残る差異（仕様上の割り切り）
1. **フォントグリフ差**: Android 標準フォント（Noto Sans/Serif CJK）と PC ブラウザ（游ゴシック・MS Pゴシック・ヒラギノ等）の文字幅・メトリクス差（APK 肥大化・ライセンス制約のため既定は OS 標準フォント＋ウェイト準拠。設定の「コメントフォント（互換性）」から `notofonts/noto-cjk` の Noto 互換パック取得や端末内カスタムフォント `.ttf`/`.otf`/`.ttc` 読み込みを選択可能）。
2. **満杯時の決定論的一様分散**: 公式 `F_` と同様に画面縦方向全体へ一様分散しつつ、再レイアウトやシーク時の安定性とテスト再現性のため、純ランダムではなくコメント固有値ベースの決定論的ハッシュ（SplitMix64）を用いる。
3. **対象外**: Flash 時代のレガシー挙動（`gulim`/`simsun` フォント変化、旧 `512×385` 計算、特殊スペース互換テーブル）およびニコスクリプト実行（`@ジャンプ`・`@ボタン`・`@置換`・`@デフォルト` 等）は対象外。

## 盛り上がりピーク抽出・ジャンプ導線

通常動画プレイヤー（縦型ショートは対象外）では、[DanmakuHeatmapHelper](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/DanmakuHeatmapHelper.kt) が NG フィルタ後のコメント密度（60 バケット・3 点移動平均）から盛り上がりピークを抽出する。

- `extractHighlightPeaks(density, durationMs)`: 局所最大（前後バケット以上）かつ密度 `0.55f` 以上を候補とし、密度降順に並べて最小間隔 `maxOf(15_000L, durationMs / 10L)` 未満の近接候補を除外しつつ最大 5 件採用し、最後に時刻昇順へ並べる。各着地時刻 `jumpPositionMs` はピークの 2 秒前（`0ms` 以上）。
- `findNextHighlightJumpMs(peaks, currentPositionMs)`: `jumpPositionMs > currentPositionMs + 2_000L` を満たす最初のピークへ進み、末尾付近では先頭ピークへ循環する。
- **導線**:
  1. `HycoVideoSeekBar`: ヒートマップ波形頂点上にピークマーカー点をゼロアロケーション描画する。
  2. `VideoPlayerControlsOverlay`: ピーク非空時のみ下部コントロール行（縦・全画面両対応）に「盛り上がり」ジャンプチップを表示し、タップで `findNextHighlightJumpMs` へシークする。
  3. `CommentListHighlightRow`（`CommentListSection` 上部）: ピーク非空時のみ横スクロール可能な時刻チップ行を表示し、タップで該当 `jumpPositionMs` へシークする。

## 同時表示数の上限と固定コメント表示切替

- `DanmakuDisplaySettings.maxVisibleComments`（既定 `0` = 無制限、許容範囲 `0..500`、UI プリセット `0` / `40` / `80` / `120`）が `0` より大きいとき、`DanmakuCanvas` は通常コメント（`!isMyComment && fork != OWNER`）のフレーム内描画件数を制限する。投稿者コメント（`OWNER`）と自コメント（`isMyComment`）は上限にカウントせず優先描画する。
- `DanmakuDisplaySettings.showFixedComments`（既定 `true`）が `false` のとき、`DanmakuCanvas` は固定コメント（`UE` / `SHITA`）の描画をスキップする。
- いずれの設定変更も `DanmakuScaleMetrics.fromSettings` のレイアウト再計算を発生させず、描画時フィルタで即時反映する（ゼロアロケーション維持）。

## コメントアート・弾幕プレビュー

設定画面の「弾幕・コメント表示設定 → コメントアート・弾幕プレビュー」から開くボトムシート（[SettingsDanmakuPreviewSheet](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsDanmakuPreviewSheet.kt)・[SettingsDanmakuPreviewEditor](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/SettingsDanmakuPreviewEditor.kt)）は、通信・動画再生なしで通常再生と同一の描画経路（[DanmakuPreviewBuilder](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/DanmakuPreviewModels.kt) → `DanmakuRenderPipeline.buildFromFiltered` → `DanmakuCanvas`）を実行する。

- **表示切替**: 16:9 横型 ⇔ 9:16 縦型（最大高 `320.dp`）、背景色（黒 `#000000` / 暗灰 `#262626` / 明灰 `#D8D8D8`）、現在の設定（プレビュー時のみ `isEnabled = true` 強制・保存値は変更しない）⇔ 標準設定（`DanmakuDisplaySettings()`）。
- **再生制御**: `withFrameNanos` 駆動のループ再生（`0L..totalDurationMs`、末尾到達で先頭へ循環、シート非表示時は確実に停止）、再生／一時停止、先頭へ戻す、タイムライン `HycoSlider`（現在秒／総尺表示）。
- **プリセット・編集**: `DanmakuPreviewPresets.all` の 4 種（`basic_ca` / `critical_lines` / `command_showcase` / `high_density`）をワンタップで切替（切替時は先頭 `0L` から再生開始）。フォームから複数行本文・空白区切りコマンド・開始時刻（0〜60秒）を追加し、一覧から個別削除・全消去が可能（DB 永続化・ファイル保存・投稿連携は対象外）。

## コメント互換フォント（M90）

- 既定は `DanmakuFontMode.SYSTEM`（端末標準フォント・追加容量 0 MB）。Pixel 等の一般的な AOSP 端末では標準で Noto フォントが使われるため、通常は変更不要であることを設定シート冒頭で案内する。
- `DanmakuFontMode.NOTO_COMPAT`: 公式 `notofonts/noto-cjk`（SIL OFL 1.1・`raw.githubusercontent.com` HTTPS 固定）の `NotoSansJP-Bold.otf`（`defont`）・`NotoSansJP-Regular.otf`（`gothic`）・`NotoSerifJP-Regular.otf`（`mincho`）を [DanmakuFontDownloader](../../app/src/main/java/com/github/stm7128/hycohyco/data/local/DanmakuFontDownloader.kt) で単一ファイル上限 25 MB・進捗通知・`Typeface` 検証・3 ファイル一括アトミック置換付きで `filesDir/danmaku_fonts/noto/` へ取得する。キャンセル（`CancellationException` 再送出）・失敗時は `.tmp` を確実に掃除する。削除時に `NOTO_COMPAT` 選択中であれば自動で `SYSTEM` へ戻す。
- `DanmakuFontMode.CUSTOM`: 利用者が SAF（`ActivityResultContracts.OpenDocument`）で選択した `.ttf` / `.otf` / `.ttc` を [DanmakuFontStorage](../../app/src/main/java/com/github/stm7128/hycohyco/data/local/DanmakuFontStorage.kt) が上限 30 MB・拡張子・マジックヘッダー・`Typeface.createFromFile` 検証後に `filesDir/danmaku_fonts/custom/` へ保存する。未設定スロットは Noto 導入済みなら Noto、未導入なら端末標準へフォールバックする。
- [DanmakuFontRegistry](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuFontRegistry.kt) はアプリ起動時に `Dispatchers.IO` で非同期初期化し、`DanmakuTextMeasurer` と `DanmakuCanvas`（`revision` 購読＋`remember(fontRevision)`、`onDraw` 内ゼロアロケーション維持）が同一 `Typeface` を共有する。`PlayerSessionOperations`・`ShortsSessionOperations` は `revision.drop(1)` の変化を購読して既存レイアウト再計算を起動し、計測幅と描画を即時一致させる。

## コメント一覧の絞り込み（投稿者コメント対応）

- `CommentListFilterOption` は `onlyOwnerComments` を持ち、有効時は `CommentFork.OWNER` のみを抽出する（`isFilteringOrSorting` を `true` にして自動追従スクロールを停止）。
- `CommentListFilterBar` は NG フィルタ後コメントに投稿者コメントが 1 件以上ある場合のみ「自コメ」の横に「投稿者」チップを表示し、両方 ON で 0 件になる混乱を防ぐため排他切替とする。動画切替等で 0 件になった場合は自動でリセットする。タップシークは既存の `CommentRowItem` 動作を維持する。

## 確認

[DanmakuLayoutBoundariesTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutBoundariesTest.kt)、[DanmakuLayoutTimingAndFixedTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutTimingAndFixedTest.kt)、[DanmakuLayoutScaleTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutScaleTest.kt)、[DanmakuHtml5MetricsTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuHtml5MetricsTest.kt)、[DanmakuCommentArtRegressionTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuCommentArtRegressionTest.kt)、[DanmakuOfficialCompatTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuOfficialCompatTest.kt)、[DanmakuOfficialLayerAndMotionTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuOfficialLayerAndMotionTest.kt)、[DanmakuHighlightPeakTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/DanmakuHighlightPeakTest.kt)、[DanmakuVisibilityLimitTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuVisibilityLimitTest.kt)、[DanmakuPreviewBuilderTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/settings/DanmakuPreviewBuilderTest.kt)、[DanmakuFontSettingsTest](../../app/src/test/java/com/github/stm7128/hycohyco/domain/model/DanmakuFontSettingsTest.kt)、[DanmakuFontStorageTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/local/DanmakuFontStorageTest.kt)、[DanmakuFontDownloaderTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/local/DanmakuFontDownloaderTest.kt) で冒頭の時刻、臨界改行、`ender`、公式 `d` 補正、`measureHeight`、タブ置換、改行分割（`\r\n|\r|\n`）、コマンド先勝ち、画面高超過配置、`CommentFork` 2 レイヤー分離（`OWNER` 背面 / `MAIN`+`EASY` 前面）、`OWNER` → `MAIN`/`EASY` の描画 Z 順、連続 Y 衝突判定（公式 `u(e, f)` 追い越し回避・固定 `do ... while` 探索と満杯非破壊フォールバック・`200ms` 猶予）、16:9 基準幅 `512` 等速外挿、`invisible`、`@秒数`、縦型ショート回帰、盛り上がりピーク抽出・次ピーク選択、上限/固定コメント描画判定、プレビュー変換と全 4 プリセットの描画アイテム生成、互換フォント設定/検証/容量集計/ダウンロード制御/自動復帰を確認する。
