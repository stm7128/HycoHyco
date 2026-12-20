# ui/guide

## Overview
初回セットアップ画面と設定画面で共通利用する、オフライン完結の操作ガイドおよび操作アニメーションデモを提供するパッケージ。

## Interface
- `[OperationGuideModel.kt:GuideItemId]`, `[OperationGuideModel.kt:GuideEntryContext]`, `[OperationGuideModel.kt:GuideItemSpec]`, `[OperationGuideModel.kt:buildGuideItemSpecs]`: 6 項目の安定 ID・入口区分・現行実装照合済みの説明文生成関数。
- `[OperationGuideTags.kt:OperationGuideTags]`: ガイドシート・一覧・項目・デモ操作用の安定 testTag 定数。
- `[GuideDemoStaticPreview.kt:GuideDemoStaticPreview]`: 操作例の静止図コンポーネント（内部疑似要素はフォーカス対象外）。
- `[OperationGuideContent.kt:OperationGuideContent]`: 初期全閉じ・同時展開 1 件までのアコーディオン一覧。
- `[OperationGuideSheet.kt:OperationGuideSheet]`: `HycoModalBottomSheet`（常設 `visible` 契約）を用いた共通ボトムシート。

## Invariants
- 初期状態はすべての項目が折りたたみ状態で、同時に展開できる項目は最大 1 件。シート閉鎖時に展開状態をリセットする。
- 操作ガイドおよび内部の操作例は **副作用ゼロ** とし、ExoPlayer・動画再生・ダウンロード・API 通信・設定保存・履歴記録・アカウント操作・IME 起動・音量/輝度変更・画面回転・権限要求・通知送信を一切実行しない。
- `PlayerGestureMode.DISABLED`（輝度・音量無効）を中央上下スワイプ（全画面切替・最小化）や長押し 2 倍速の無効化として誤案内しない。
- 初回画面からの閲覧時は設定経路へ「利用開始後」を添える。

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug :app:compileDebugAndroidTestKotlin`
