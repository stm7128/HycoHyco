# ui/common

## Overview
Shared cross-feature UI utilities and common modal sheets, providing standardized `nicovideo.jp` URL construction, system share intents, clipboard copying, and the URL share bottom sheet.

## Interface
- `[HycoUrlShareSheet.kt:HycoShareUtils]` - Singleton helper with `userUrl`, `mylistUrl`, `seriesUrl`, `shareText`, and `copyToClipboard`.
- `[HycoUrlShareSheet.kt:HycoUrlShareSheet]` - `ModalBottomSheet` presenting system share, URL copy, and raw ID copy actions for users, mylists, and series.

## Invariants
- `[HycoUrlShareSheet.kt:HycoShareUtils]` always generates canonical `https://www.nicovideo.jp/...` URLs for `userUrl`, `mylistUrl`, and `seriesUrl`.

## Side Effects
- `[HycoUrlShareSheet.kt:HycoShareUtils.shareText]` starts an Android `Intent.ACTION_SEND` chooser activity via `context.startActivity`.
- `[HycoUrlShareSheet.kt:HycoShareUtils.copyToClipboard]` writes to the system `ClipboardManager` (`setPrimaryClip`) and displays a short `Toast`.

## Verification
- Run: `./gradlew :app:assembleDebug`
