# model

## Overview
ニコニコ動画の各種外部 Web API（Watch v3/v3_guest、Domand HLS、nvcomment、スナップショット検索 v2、動画基本情報 `nvapi /v1/videos`、レコメンド、ショート、アカウント `/v1/users/me`、いいね/フォロー/コメント投稿・削除インタラクション、クラウド履歴・マイリスト・あとで見る、ユーザー検索、タグ編集）との送受信に用いる `@Serializable` DTO 群、ドメインモデル変換関数、およびエラーメッセージ整形ユーティリティを提供するパッケージ。

## Interface
- `[CloudHistoryDto.kt]`: `CloudWatchHistoryRootDto`, `CloudWatchHistoryDataDto`, `CloudWatchHistoryItemDto` (with `toDomain`), `CloudLikeHistoryRootDto`, `CloudLikeHistoryDataDto`, `CloudLikeSummaryDto`, `CloudLikeHistoryItemDto` (with `toDomain`), `NicoruHistoryRootDto`, `NicoruHistoryDataDto`, `NicoruHistoryItemDto` (with `toDomain`), `NicoruReceiveCountRootDto`, `NicoruReceiveCountDataDto` — クラウド視聴履歴・いいね履歴・ニコる送受信履歴 DTO とドメイン変換拡張関数。
- `[DomandAccessRightDto.kt]`: `DomandAccessRightRequestDto`, `DomandAccessRightResponseDto`, `DomandMetaDto`, `DomandContentDataDto` — Domand HLS アクセス権リクエスト/レスポンス DTO。
- `[InteractionDtos.kt]`: `LikeResponseDto`, `InteractionMetaDto`, `LikeDataDto`, `PostKeyResponseDto`, `PostKeyDataDto`, `PostCommentRequestDto`, `PostCommentResponseDto`, `PostCommentDataDto`, `UserFolloweesBulkResponseDto`, `UserFolloweesBulkDataDto`, `UserFolloweeStatusDto`, `DeleteKeyResponseDto`, `DeleteKeyDataDto`, `DeleteCommentRequestDto`, `DeleteCommentTargetDto` — いいね・フォロー判定・コメント投稿/削除キー・投稿/削除 DTO。
- `[NicoAccountDtos.kt]`: `UsersMeResponseDto`, `UsersMeMetaDto`, `UsersMeDataDto`, `UsersMeUserDto`, `UsersMeIconsDto` — `/v1/users/me` レスポンス DTO。
- `[NicoCloudDtos.kt]`: `WatchLaterRootDto`, `WatchLaterDataDto`, `WatchLaterPayloadDto`, `WatchLaterItemDto`, `MylistRootDto`, `MylistDataDto`, `MylistSummaryDto`, `MylistDetailRootDto`, `MylistDetailDataDto`, `MylistDetailPayloadDto`, `CloudMetaDto`, `CloudVideoOwnerDto`, `CloudVideoItemDto` (with `toVideoSummary`), `UserVideosRootDto`, `UserVideosDataDto`, `UserVideoItemWrapperDto`, `UserDetailRootDto`, `UserDetailDataDto`, `UserDetailPayloadDto`, `FollowActivitiesRootDto`, `FollowActivityDto`, `FollowActivityContentDto`, `FollowActivityVideoMetaDto`, `FollowActivityActorDto`, `UserSeriesRootDto`, `UserSeriesDataDto`, `UserSeriesItemDto`, `FollowingUsersRootDto`, `FollowingUsersDataDto`, `FollowingUserItemDto`, `SeriesDetailRootDto`, `SeriesDetailDataDto`, `SeriesVideoItemWrapperDto` — あとで見る・マイリスト・投稿者動画/シリーズ/フォロー関係・フォロー新着タイムライン DTO。
- `[NicoCollectionDtos.kt]`: `CollectionWatchLaterRootDto`, `CollectionMylistDetailRootDto`, `CollectionMylistListRootDto`, `CollectionSeriesDetailRootDto`, `CollectionVideoItemDto` — 欠損と 0 / false / 空配列を区別する読取専用コレクション DTO 群。
- `[NicoCommonsDtos.kt]`: `CommonsRelativesRootDto`, `CommonsMetaDto`, `CommonsRelativesDataDto` ほかコンテンツツリー（親作品・子作品）API レスポンス DTO 群。
- `[NicoShortsDtos.kt]`: `ShortsPlaylistRootDto`, `ShortsPlaylistDataDto`, `ShortsPlaylistItemDto`, `ShortsSearchRootDto`, `ShortsSearchDataDto` — ショート連続視聴プレイリスト・ショート検索 DTO。
- `[NicoVideoDtos.kt]`: `NicoVideoEssentialRootDto`, `NicoVideoMetaDto`, `NicoVideoEssentialDataDto`, `NicoVideoEssentialItemDto`, `NicoVideoEssentialPayloadDto` (with `toVideoSummary`), `NicoVideoCountDto`, `NicoVideoThumbnailDto`, `NicoVideoOwnerDto` — `nvapi /v1/videos` 基本情報補完用 DTO。
- `[NvCommentDto.kt]`: `NvCommentRequestDto`, `NvCommentResponseRootDto`, `NvCommentMetaDto`, `NvCommentDataDto`, `NvCommentThreadDto`, `NvCommentItemDto`, `NicoruKeyResponseDto`, `NicoruKeyDataDto`, `NicoruRequestDto`, `NicoruResponseRootDto`, `NicoruResponseDataDto` — nvcomment スレッド取得およびニコるキー/送信 DTO。
- `[RecommendDto.kt]`: `RecommendRootDto`, `RecommendDataDto`, `RecommendItemDto` (with `toHomeRecommendVideoOrNull`), `RecommendReasonDto`, `RecommendVideoContentDto` (with `toVideoSummary`), `RecommendThumbnailDto`, `RecommendCountDto`, `RecommendOwnerDto` — レコメンド動画フィード DTO。
- `[SnapshotSearchDto.kt]`: `SnapshotSearchResponseDto`, `SnapshotSearchMetaDto`, `SnapshotSearchItemDto` (with `toDomain`) — スナップショット検索 API v2 レスポンス DTO（`genre`, `tags` 解析を含む）。
- `[TagDtos.kt]`: `WatchTagRootDto`, `WatchTagItemDto` (with `toDomainOrNull`), `WatchTagEditDto`, `TagMutationRootDto`, `TagMutationMetaDto`, `TagMutationDataDto` — タグ情報およびタグ追加/削除レスポンス DTO。
- `[UserSearchDto.kt]`: `CasUserSearchRootDto`, `CasMetaDto`, `CasUserDataDto`, `CasUserItemDto`, `CasUserIconsDto` (`with toDomainProfiles`, `toUserSearchPage`) — ユーザーキーワード検索（`api.cas.nicovideo.jp`）レスポンス DTO。
- `[WatchResponseDto.kt]`: `WatchResponseRootDto`, `WatchMetaDto`, `WatchDataDto`, `WatchGenreDto`, `WatchBaseVideoDto`, `WatchBaseThumbnailDto`, `WatchLikeDto`, `WatchSeriesDto`, `WatchSeriesVideoNavDto`, `WatchSeriesItemDto`, `WatchCommentRootDto`, `WatchCommentThreadDto`, `WatchNvCommentDto`, `NvCommentParamsDto`, `NvCommentTargetDto`, `WatchVideoDto`, `WatchVideoViewerDto`, `WatchThumbnailDto`, `WatchCountDto`, `WatchClientDto`, `WatchMediaDto`, `WatchDomandDto`, `DomandVideoTrackDto`, `DomandAudioTrackDto`, `WatchOwnerDto`, `WatchOwnerViewerDto`, `WatchChannelDto`, `WatchChannelThumbnailDto`, `formatWatchErrorMessage` — Watch v3/v3_guest レスポンス DTO 群とエラーメッセージ変換関数。
- `[GitHubReleaseDto.kt]`: `GitHubReleaseAssetDto`, `GitHubReleaseDto`, `GitHubReleasePageDto` — GitHub Releases API (`releases/latest`・ページング一覧 `releases`) レスポンス DTO。

## Invariants
- `[CloudHistoryDto.kt:toDomain]`: `video == null` または `video.id.isBlank()` の場合は `null` を返す。`NicoruHistoryItemDto.toDomain()` は 10ms 単位の `commentVpos` を `(commentVpos * 10L).coerceAtLeast(0L)` でミリ秒へ換算し、`count > 0` なら `count`・それ以外は `totalCount` を採用する。また削除 API に送信可能な `deletableNicoruId` には API 由来の非空 `id` のみを設定し、`id` 欠落時は UI 表示用の合成 `id` と分離して `deletableNicoruId = null` とする。
- `[RecommendDto.kt:toHomeRecommendVideoOrNull]`: `contentType == "video"` かつ `content != null` かつ `summary.contentId.isNotBlank()` の場合のみ `HomeRecommendVideo` を返す。
- `[SnapshotSearchDto.kt:toDomain]`: `http://` で始まるサムネイル URL を `https://` へ正規化する。
- `[TagDtos.kt:toDomainOrNull]`: `name.trim()` が空の場合は `null` を返して空白タグを除外する。
- `[UserSearchDto.kt:toUserSearchPage]`: 不正 ID 除外前の生件数 (`data.users.size`) を `nextOffset = offset + 生件数` に反映し、`meta.totalCount` があれば `nextOffset < totalCount`、無ければ `生件数 >= limit` かつ生件数 > 0 のときに `hasMore = true` とする。
- `[UserSearchDto.kt:toDomainProfiles]`: 正数値の `id` のみを抽出し、`icons.urls["150x150"]` を優先しつつ `"https://example.com"` ダミーアイコン URL を除外する。
- `[WatchResponseDto.kt:formatWatchErrorMessage]`: `deletedMessage` が非空の場合は HTML の `<br>` 系タグを改行へ置換して優先返却し、空の場合は `reasonCode`、次に `errorCode` 順で日本語メッセージへ変換する。

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug`
