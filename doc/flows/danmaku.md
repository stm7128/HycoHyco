# 弾幕の時刻と配置

[依頼別の案内](../00_overview.md) ｜ [担当モジュール](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/EGM.md)

[DanmakuRenderPipeline](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuRenderPipeline.kt) はフィルタ後のコメントと表示設定をレイアウトへ渡す。再計算結果が対象動画に対応するか確認する。表示位置がずれたら、投稿時刻、配置済み項目、描画時刻の順に追う。

## 時間軸

- [DanmakuConfig](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuConfig.kt) の基準では通常の仮想画面は640×360、縦型は360×640。[DanmakuScaleMetrics](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuScaleMetrics.kt) が表示領域と倍率を決める。
- 流れる `NAKA` は等速で投稿時刻の1秒前から3秒後まで表示する。先行時間と表示時間を正規化後の速度倍率で割り、それぞれミリ秒に切り捨てる。終了は開始に表示時間を加えた値。例として投稿時刻500msなら等速で区間は `[-500, 3500)`。冒頭で負の開始時刻をゼロへ丸めない。
- 固定の `UE` と `SHITA` は投稿時刻から3秒間。流れる速度の影響を受けない。自分の投稿にも同じ時刻の規則を適用する。
- [DanmakuLayoutEngine](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutEngine.kt) の `buildRenderItems` は最後に `startMs` 昇順へ並べる。[DanmakuCanvas](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuCanvas.kt) は最長時間から二分探索の起点を求め、未来の項目で走査を終える。投稿順のまま渡すと同時に表示すべき項目を落とし得る。

## 空間と再描画

1. `assignNakaLane` はコメントの幅と移動時間を使い、先行コメントとの接触や追い越しを考慮する。[DanmakuRenderItem](../../app/src/main/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuRenderItem.kt) の X 座標計算には配置時の `appliedSpeedScale` を渡す。設定変更後、再配置前のフレームで新しい倍率を重ねない。
2. 固定コメントは複数行や縮小後の高さを使い、上と下で別々の占有区間を管理する。期限が開始時刻と同じなら再利用できる。上と下の相互交差は許容する。満杯時は終了の早い区間に統合するため、重なり得る。
3. 描画時は仮想座標を等比変換し、再利用する `Paint.FontMetrics` で基準線を補正する。縁取り幅と行高は別に決める。自コメント枠は実際に適用した文字倍率も確認する。

## 確認

[DanmakuLayoutBoundariesTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutBoundariesTest.kt)、[DanmakuLayoutTimingAndFixedTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutTimingAndFixedTest.kt)、[DanmakuLayoutScaleTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/danmaku/DanmakuLayoutScaleTest.kt) で冒頭の時刻、上下の占有、表示領域、倍率を確認する。実機では縦型と横型で日本語と英数字の複数行、投稿直後の枠、速度変更直後のフレームを確認する。
