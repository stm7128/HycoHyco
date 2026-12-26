# ui/stats

## Overview
視聴統計ダッシュボード（全高 `HycoModalBottomSheet`・10 セクション・アニメーション付き Canvas グラフ）および全画面ダーク振り返りストーリー（`HorizontalPager`・5 枚スライド）と、設定入口カード・ダッシュボード双方の状態を統括する `PlaybackStatsViewModel` を提供するパッケージ。

## Interface
- `[PlaybackStatsUiState.kt:PlaybackStatsUiState]`, `mergePlaybackStatsMetas()`, `mergePlaybackStatsVideoMeta()`: 入口サマリー・ダッシュボード状態、および DB → ローカル履歴 → セッションキャッシュ優先の非破壊メタマージ。
- `[PlaybackStatsViewModel.kt:PlaybackStatsViewModel]`: 入口サマリー読込、週/月/年/全期間集計、ランキング並び替え再計算、未登録動画の上位 300 本オンデマンド API 補完＆DB キャッシュ保存、世代ガード・キャンセル安全・オフライン耐性。
- `[PlaybackStatsSheet.kt:PlaybackStatsSheet]`: 常駐 `visible` 契約の全高統計ダッシュボードシート。`onOpenStory` が非 `null` かつ `canShowStory == true` のとき振り返りストーリー誘導バナーを表示する。
- `[PlaybackStatsSheetChrome.kt]`: 期間切替チップ・期間前後移動ヘッダー・読込中スケルトン・エラー再試行・空状態表示。
- `[PlaybackStatsHeroCard.kt]`: ①サマリーカード（カウントアップ・前期比・4 指標・ベストデー）および②振り返りストーリー誘導バナー。
- `[PlaybackStatsActivityCard.kt]`, `[StatsBarChart.kt]`, `[StatsCalendarHeatmap.kt]`: ③アクティビティ（棒グラフ / カレンダーヒートマップ切替・タップ詳細・入口用静止ミニ棒グラフ）。
- `[PlaybackStatsRhythmCard.kt]`, `[StatsHourlyAndMatrixChart.kt]`: ④視聴リズム（時間帯 0〜23 時・曜日×3 時間行列・曜日合計・朝型/昼型/夜型/深夜型判定）。
- `[PlaybackStatsContentMixCard.kt]`: ⑤通常動画 vs ショート比率カード。
- `[PlaybackStatsGenreCard.kt]`, `[StatsDonutChart.kt]`: ⑥ジャンル別ドーナツチャート（6 色・区切り/凡例タップ強調・未分類注記・API 補完中/再試行）。
- `[PlaybackStatsTagCard.kt]`: ⑦よく見るタグ（上位 10・タップでタグ検索）。
- `[PlaybackStatsRankingCard.kt]`, `[StatsPodium.kt]`: ⑧表彰台付き個人動画ランキング（視聴時間順/再生回数順・Top 50・タップで閉鎖＆再生）。
- `[PlaybackStatsOwnerCard.kt]`: ⑨よく見る投稿者（Top 10・`ownerId > 0` はユーザーページ遷移）。
- `[PlaybackStatsFunFacts.kt]`: ⑩ひとこと小ネタカード。
- `[StatsAnimations.kt]`, `[StatsFormatters.kt]`: 期間キー単位の 1 回限りアニメーション制御（M73 `rememberSystemAnimatorDurationScale` 連携）、ジャンル/強度配色・日付/時間/曜日/傾向整形・共通ヘッダー。
- `[PlaybackStatsStoryOverlay.kt:PlaybackStatsStoryOverlay]`: `HycoDarkThemeScope(enabled = true)` 下の全画面ダーク振り返りオーバーレイ（`HorizontalPager`・5 本進捗バー・左右 30%/70% タップ＆スワイプ移動・5 秒自動送り・長押し一時停止・`BackHandler`・動きの軽減対応）。
- `[PlaybackStatsStorySlides.kt]`: 振り返りストーリー 5 枚（導入・視聴時間＆リズム・好み・No.1 動画＋「もう一度見る」・2×3 まとめ）。

## Invariants
- **Stage 4 デザインシステム隔離**: `Hyco*`・`HycoIcons`・`HycoTheme.colors` のみを使用し、固定青色・Miuix・Material 3 の直接参照を行わない。
- **ゼロアロケーション描画**: `StatsDonutChart` 等の Canvas 描画は `Stroke`・配列・グラデーション等を `remember` し、`onDraw` 内で生成しない。
- **動きの軽減対応**: `rememberSystemAnimatorDurationScale(enabled = visible)` で倍率 0 以下を検知した場合は即時描画とし、ストーリーの自動送りも無効化（手動移動のみ）する。
- **世代管理と補完上限**: `PlaybackStatsViewModel` は期間切替・再読込・並び替えで世代番号を照合して遅延結果の混入を防ぎ、メタデータ補完は上位 300 本までに制限する。

## Side Effects
- `[PlaybackStatsViewModel.kt:PlaybackStatsViewModel]`: `PlaybackStatsStore` / `LibraryRepository` 読取および `VideoRepository.getVideoSummaries` によるメタデータ補完通信と DB キャッシュ保存（`upsertVideoMetas`）を行う。

## Verification
- Run: `./gradlew :app:testDebugUnitTest --tests '*PlaybackStats*'`
