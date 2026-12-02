# domain.repository

## Overview
Repository interface contracts decoupling the domain and UI layers from concrete Ktor network clients, Room/SQLite persistence, DataStore preferences, and local file storage in `data/`.

## Interface
- `[AuthRepository.kt:AuthRepository]` - Observes `userSession` `Flow` and provides `importSessionCookie`, `refreshProfile`, and `logout`.
- `[CloudLibraryRepository.kt:CloudLibraryRepository]` - Contract for watch later, official mylists, follow feed, owner videos/profile/series/public mylists, following/followers, user search, cloud watch history, like history, and nicoru receive/send history.
- `[DownloadRepository.kt:DownloadRepository]` - Observes and updates offline download records (`getAllDownloads`, `getDownload`, `getDownloadFlow`, `insertOrUpdate`, `updateProgress`, `updateStatus`, `markCompleted`, `deleteDownload`, `getTotalDownloadSizeBytes`, `loadLocalComments`).
- `[InteractionRepository.kt:InteractionRepository]` - Contract for video likes (`likeVideo`, `unlikeVideo`), user follow (`followUser`, `unfollowUser`, `isUserFollowed`), comments (`postComment`, `deleteComment`), and nicoru (`postNicoru`, `deleteNicoru`).
- `[LibraryRepository.kt:LibraryRepository]` - Contract for local watch history, local playlists and playlist items, search history/pinned tags, and `notifyDataChanged`.
- `[ThemeRepository.kt:ThemeRepository]` - Observes `themeSettings` `Flow` and updates theme mode, dark theme config, dynamic color, AMOLED black, first-launch completion, and default home mode.
- `[VideoRepository.kt:VideoRepository]` - Contract for `getVideoDetail`, `getStreamSession`, `getVideoComments`, `searchVideos`, `getGenreRanking`, `getRecommendVideos`, `getVideoSummaries`, `getRecommendedShorts`, `getShortsPlaylist`, `searchShorts`, `addVideoTag`, `deleteVideoTag`, `enrichTagsWithNicodic`, and `getHomeRecommendFeed`.

## Invariants
- `[VideoRepository.kt:VideoRepository.getVideoComments]` & `[DownloadRepository.kt:DownloadRepository.loadLocalComments]`: Returned `CommentItem` lists are documented as sorted in ascending `vposMs` order.
- `[VideoRepository.kt:VideoRepository.addVideoTag]` & `[VideoRepository.kt:VideoRepository.deleteVideoTag]`: Require editable video state with `tagEditKey` (deletion applies to non-locked general tags); `[VideoRepository.kt:VideoRepository.enrichTagsWithNicodic]` defaults to returning `tags` unmodified.
- `[DownloadRepository.kt:DownloadRepository.deleteDownload]`: Removes only repository record state; physical file deletion is the caller/manager's responsibility.
- `[CloudLibraryRepository.kt:CloudLibraryRepository.deleteCloudWatchHistory]`: Passing `videoId = null` deletes all cloud watch history entries.

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug`
