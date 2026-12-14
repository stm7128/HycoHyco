# ui/series

## Overview
Feature UI package presenting a modal bottom sheet for viewing a Niconico video series opened via deep link, search, or video description.

## Interface
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）で `rememberCollectionDetailState` 経由で `CloudLibraryRepository.getVideoCollection` からシリーズ詳細・動画一覧を取得し、`VideoSortBar`（`SERIES_SORT_ORDERS`）・`CollectionSortErrorBanner`・`CollectionLoadErrorBox`・`HycoProgressIndicator`・常駐 `HycoUrlShareSheet` および `onVideoClickWithQueue`（表示順一覧からのキュー付き再生）を提供するボトムシート。

## Invariants
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` は `rememberCollectionDetailState` により表示時のみ読込を行い、非表示・対象切替・セッション交代時に進行中リクエストを破棄し、二重取得フォールバックは行わない。
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` initializes sorting to `VideoSortOrder.REGISTERED_AT_ASC` using `VideoSortOrder.SERIES_SORT_ORDERS` (excluding comment time sort orders), preserving the last completed list when a subsequent sort request fails.

## Side Effects
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` executes asynchronous repository/network calls (`CloudLibraryRepository.getVideoCollection`) on open, sort selection, and retry taps, and opens `HycoUrlShareSheet` for system sharing/clipboard actions.

## Verification
- Run: `./gradlew :app:assembleDebug`
