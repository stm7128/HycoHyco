# プレイヤージェスチャー (`player/gesture`)

## Overview
タップによる再生操作列の表示切替、ダブルタップシーク、長押し倍速、縦ドラッグによる輝度・音量調整と画面切替を扱う。

## Interface
- `[PlayerGestureState.kt:PlayerGestureOverlay]` は操作フィードバックの表示状態（`None`、`Brightness`、`Volume`、`Seek`、`Speed2x`）を定義する。
- `[PlayerGestureBox.kt:PlayerGestureBox]` - タップ・ダブルタップシーク・長押し 2.0x 倍速・左右端上下ドラッグ輝度/音量・中央（30%〜70%）上下スワイプ縦⇔全画面/最小化を検知し、呼び出し側から注入された `hudOverlay` スロットへ `PlayerGestureOverlay` 状態を渡すジェスチャーコンテナ。
- `[PlayerGestureZoneUtils.kt]` の純粋関数はジェスチャーの受付範囲、`verticalSwipeTravel` による表示用の進行度、`resolveVerticalSwipeAction` による確定操作を判断する。

## Invariants
- 縦ドラッグの開始位置とダブルタップシークの位置をウィンドウ座標へ変換し、`systemBars`、`displayCutout`、`mandatorySystemGestures` の合成範囲を避ける。縦ドラッグでは、映像内の上下余白と下端 22% のシークバー保護帯も避ける。
- 最初の接触位置が中央 30〜70% にあれば、実行可能な方向と移動量を描画する。指を正常に離した時点で 45 dp を超えていれば、非全画面の上方向は全画面化、非全画面の下方向は最小化、全画面の下方向は全画面解除にする。キャンセルまたはしきい値内への引き戻しでは切り替えない。
- 中央帯の外側では `PlayerGestureMode.ALWAYS` または全画面かつ `PlayerGestureMode.FULLSCREEN_ONLY` のときに明るさ・音量を操作できる。明るさは `0.01f..1.0f`、音量比は `0f..1f` に制限する。
- 長押し開始時に再生速度を退避し、長押し終了時に退避した速度へ復帰する。

## Side Effects
- 左側のドラッグでウィンドウ輝度を変更する。初期輝度の取得には `Settings.System.SCREEN_BRIGHTNESS` を補助的に使い、画面離脱時にウィンドウ輝度の上書きを解除する。
- 右側のドラッグで `AudioManager.STREAM_MUSIC` の音量を更新する。
- 操作に応じて呼び出し元のコールバックを実行し、一定時間後に操作フィードバックを消去する。

## Verification
- `./gradlew :app:testDebugUnitTest :app:assembleDebug` を実行する。
