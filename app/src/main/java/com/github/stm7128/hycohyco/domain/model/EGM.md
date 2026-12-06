# domain.model

## Overview
Pure Kotlin domain models, enums, and stateless domain helpers representing videos, comments, danmaku settings, NG rules, accounts, cloud/local libraries, downloads, search filters, sorting, and theme preferences.

## Interface
- `[CloudHistoryModels.kt:CloudHistoryPage]`, `[CloudHistoryModels.kt:CloudWatchHistoryItem]`, `[CloudHistoryModels.kt:CloudLikeHistoryItem]`, `[CloudHistoryModels.kt:NicoruHistoryItem]` - Paginated cloud watch, like, and nicoru history models with formatted date/progress properties.
- `[CommentCommandParser.kt:ParsedCommentCommands]`, `[CommentCommandParser.kt:CommentCommandParser.parse]` - Parses Nico comment command strings into position, size, ARGB color, font, translucency, and 184 flags.
- `[CommentItem.kt:CommentPosition]`, `[CommentItem.kt:CommentSize]`, `[CommentItem.kt:CommentFont]`, `[CommentItem.kt:CommentFork]`, `[CommentItem.kt:CommentItem]` - Comment item entity and display/thread enums.
- `[CommentNgRule.kt:CommentNgConfig]`, `[CommentNgRule.kt:CommentNgFilter.isNg]`, `[CommentNgRule.kt:CommentNgFilter.filter]` - Comment NG rule configuration and filtering engine.
- `[ContentTree.kt:ContentTreeItem]`, `[ContentTree.kt:ContentTreeRelatives]` - コンテンツツリー（親作品・子作品）アイテムおよび種別判定・外部/再生リンク解決モデル。
- `[DanmakuSettings.kt:DanmakuAreaMode]`, `[DanmakuSettings.kt:DanmakuDisplaySettings]` - Danmaku area mode enum (`fromName`) and display configuration.
- `[DownloadStatus.kt:DownloadStatus]`, `[DownloadType.kt:DownloadType]`, `[DownloadedVideoItem.kt:DownloadedVideoItem]` - Offline download status, media/danmaku type, and item metadata with size/duration formatters.
- `[HomeMode.kt:HomeMode]`, `[HomeRecommendFeed.kt:HomeRecommendVideo]`, `[HomeRecommendFeed.kt:HomeRecommendFeed]` - Home tab mode enum (`fromName`) and personalized recommendation feed models.
- `[InteractionModels.kt:LikeResult]` - Like action state and optional owner thanks message.
- `[LibraryModels.kt:WatchHistoryItem]`, `[LibraryModels.kt:LocalPlaylist]`, `[LibraryModels.kt:PlaylistVideoItem]`, `[LibraryModels.kt:SearchHistoryItem]` - Local watch history, playlist, and search history entities.
- `[NicoAccountModels.kt:UserSession]`, `[NicoAccountModels.kt:NicoUserProfile]`, `[NicoAccountModels.kt:AuthStepResult]`, `[NicoAccountModels.kt:OwnerProfile]`, `[NicoAccountModels.kt:UserVideoPage]`, `[NicoAccountModels.kt:UserSearchPage]`, `[NicoAccountModels.kt:CloudMylist]`, `[NicoAccountModels.kt:UserSeries]` - アカウントセッション、二段階認証結果、投稿者プロフィール、投稿者動画/ショートページ（`totalCount: Int? = null` により欠損と 0 件を区別）、ユーザー検索ページ、公式マイリスト・シリーズモデル。
- `[PlayerGestureMode.kt:PlayerGestureMode]`, `[QualityPreference.kt:QualityPreference]` - Player slide gesture mode and video quality preference enums (`fromName`).
- `[SearchFilter.kt:SearchTarget]`, `[SearchFilter.kt:SearchSort]`, `[SearchFilter.kt:RankingGenre]`, `[SearchFilter.kt:RankingTerm]` - Snapshot search v2 targets/sorts and ranking genre/term enums.
- `[ThemeSettings.kt:AppThemeMode]`, `[ThemeSettings.kt:DarkThemeConfig]`, `[ThemeSettings.kt:ThemeSettings]` - Dual theme mode (HyperOS / Material You), dark theme, and launch setup settings.
- `[VideoDetail.kt:VideoDetail]`, `[VideoDetail.kt:VideoTag]`, `[VideoDetail.kt:mergeNicodicMetadataFrom]`, `[VideoDetail.kt:BaseVideoInfo]`, `[VideoDetail.kt:VideoSeriesNav]`, `[VideoDetail.kt:VideoSeriesItem]`, `[VideoDetail.kt:VideoQualityOption]`, `[VideoDetail.kt:VideoStreamSession]` - Detailed video metadata, tag/Nicodic merging, series navigation, quality options, and HLS stream session.
- `[VideoSortOrder.kt:VideoSortOrder]`, `[VideoSortOrder.kt:applySort]`, `[VideoSummary.kt:VideoSummary]` - Official sort order definitions (`USER_VIDEO_SORT_ORDERS`, `MYLIST_SORT_ORDERS`), list sorting extension, and lightweight video summary model.

## Invariants
- `[ThemeSettings.kt:ThemeSettings.effectiveDynamicColor]`: Evaluates `true` only when `themeMode == AppThemeMode.MATERIAL_YOU && isDynamicColor`; HyperOS mode forces Dynamic Color off.
- `[NicoAccountModels.kt:UserSession.isLoggedIn]`: Requires both non-blank `userSessionCookie` and `userId > 0L`; `[NicoAccountModels.kt:UserSession.formattedCookieHeader]` always ensures the `"user_session="` prefix when non-blank.
- `[CommentCommandParser.kt:CommentCommandParser.parse]`: Defaults to `NAKA`, `MEDIUM`, `0xFFFFFFFF.toInt()`, `DEFONT`, `isTranslucent = false`, `is184 = false`; `#` hex strings support 3, 6, or 8 hex digits and fall back to `0xFFFFFFFF.toInt()` on invalid formats or lengths.
- `[CommentNgRule.kt:CommentNgFilter.isNg]`: Evaluates NG checks in order: `score < minScoreThreshold`, `hide184Comments && is184`, non-empty `userId` in `ngUserIds`, case-insensitive non-empty `ngWords` substring, and `ngRegexes` match.
- `[VideoDetail.kt:VideoDetail.isShort]` & `[VideoSummary.kt:VideoSummary.isShort]`: Short status holds when `contentType` equals `"short"` (ignoreCase) or ID starts with `"ss"` (ignoreCase).
- `[VideoDetail.kt:mergeNicodicMetadataFrom]`: Copies `isNicodicArticleExists = true`, `nicodicUrl`, and `nicodicSummary` from `previous` only when matched by `name` and the new tag has `isNicodicArticleExists == false`.
- `[LibraryModels.kt:WatchHistoryItem.progressRatio]` & `[CloudHistoryModels.kt:CloudWatchHistoryItem.progressFraction]`: Clamped to `0f..1f`, returning `0f` when duration `<= 0`.
- Enum `fromName` helpers (`[DanmakuSettings.kt:DanmakuAreaMode.fromName]`, `[DownloadStatus.kt:DownloadStatus.fromName]`, `[DownloadType.kt:DownloadType.fromName]`, `[HomeMode.kt:HomeMode.fromName]`, `[PlayerGestureMode.kt:PlayerGestureMode.fromName]`, `[QualityPreference.kt:QualityPreference.fromName]`): Null or unrecognized names fall back to each enum's default entry.

## Side Effects
- None

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
