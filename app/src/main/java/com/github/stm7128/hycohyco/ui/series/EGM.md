# ui/series

## Overview
Feature UI package presenting a modal bottom sheet for viewing a Niconico video series opened via deep link, search, or video description.

## Interface
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` - `ModalBottomSheet` fetching series metadata and videos via `CloudLibraryRepository`, providing sorting (`VideoSortBar`), playback selection, and sharing (`HycoUrlShareSheet`).

## Invariants
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` attempts `repo.getSeriesDetail(seriesId)` first and falls back to `repo.getSeriesVideos(seriesId)` with a synthetic `UserSeries` title (`"シリーズ #$seriesId"`) on failure.
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` initializes `selectedSort` to `VideoSortOrder.REGISTERED_AT_ASC` and computes `displayVideos` via `rawVideos.applySort(selectedSort)`.

## Side Effects
- `[SeriesDetailSheet.kt:SeriesDetailSheet]` executes asynchronous repository/network calls (`CloudLibraryRepository.getSeriesDetail`, `CloudLibraryRepository.getSeriesVideos`) on `LaunchedEffect(seriesId)` and retry taps, and opens `HycoUrlShareSheet` for system sharing/clipboard actions.

## Verification
- Run: `./gradlew :app:assembleDebug`
