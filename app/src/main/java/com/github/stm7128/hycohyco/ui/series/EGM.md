# ui/series

## Overview
Feature UI package presenting a modal bottom sheet for viewing a Niconico video series opened via deep link, search, or video description.

## Interface
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）で `CloudLibraryRepository` からシリーズ詳細・動画一覧を取得し、`VideoSortBar`・`HycoButton`・`HycoProgressIndicator`・常駐 `HycoUrlShareSheet` および `onVideoClickWithQueue`（ソート済み一覧からのキュー付き再生）を提供するボトムシート。

## Invariants
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` は `LaunchedEffect(seriesId, visible)`（`if (visible) loadSeries()`）により表示時のみ読込を行い、`repo.getSeriesDetail(seriesId)` 失敗時は `repo.getSeriesVideos(seriesId)` へフォールバックする。
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` initializes `selectedSort` to `VideoSortOrder.REGISTERED_AT_ASC` and computes `displayVideos` via `rawVideos.applySort(selectedSort)`.

## Side Effects
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` executes asynchronous repository/network calls (`CloudLibraryRepository.getSeriesDetail`, `CloudLibraryRepository.getSeriesVideos`) on `LaunchedEffect(seriesId)` and retry taps, and opens `HycoUrlShareSheet` for system sharing/clipboard actions.

## Verification
- Run: `./gradlew :app:assembleDebug`
