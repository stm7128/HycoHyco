# domain

## Overview
Core domain layer containing pure Kotlin data models, repository interface contracts, domain use cases, and Android-independent utility helpers.

## Subdirectories & Boundaries
- `model`: [./model/EGM.md](./model/EGM.md) - Pure Kotlin domain models, enums, comment command parser, NG filter, and sort order definitions.
- `repository`: [./repository/EGM.md](./repository/EGM.md) - Repository interface contracts for auth, video metadata/streaming, interactions, cloud/local libraries, downloads, and theme settings.
- `session`: [./session/EGM.md](./session/EGM.md) - Cross-cutting account session generation tracker (`AccountSessionTracker`) and pre-send session guard contracts (`SessionRequestGuard`).
- `usecase`: [./usecase/EGM.md](./usecase/EGM.md) - Offline playback asset resolution (`OfflinePlaybackResolver`) and cloud watch history sync orchestration (`SyncWatchHistoryUseCase`).
- `util`: [./util/EGM.md](./util/EGM.md) - Date/time formatters, Niconico URL/ID parser, and cancellation-safe `suspendRunCatching`.
