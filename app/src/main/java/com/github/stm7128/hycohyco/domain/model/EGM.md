# domain.model

## Overview
動画・コメント・弾幕設定・NG ルール・アカウント・クラウド/端末ライブラリ・オフライン保存・検索フィルタ・ソート・テーマ設定を表現する純粋 Kotlin ドメインモデル・Enum・ステートレスヘルパー群。

## Interface
- `[CloudHistoryModels.kt:CloudHistoryPage]`, `[CloudHistoryModels.kt:CloudWatchHistoryItem]`, `[CloudHistoryModels.kt:CloudLikeHistoryItem]`, `[CloudHistoryModels.kt:NicoruHistoryItem]` - ページネーション対応クラウド視聴・いいね・ニコる履歴および日付/進捗フォーマット済みモデル。
- `[CommentCommandParser.kt:ParsedCommentCommands]`, `[CommentCommandParser.kt:CommentCommandParser.parse]` - コメントコマンド文字列を位置・サイズ・ARGB 色・フォント・半透明・184・`full`・`ender`・`invisible`・`@秒数`（`100ms..60_000ms`）フラグへ変換するパーサー。
- `[CommentItem.kt:CommentPosition]`, `[CommentItem.kt:CommentSize]`, `[CommentItem.kt:CommentFont]`, `[CommentItem.kt:CommentFork]`, `[CommentItem.kt:CommentItem]`, `[CommentItem.kt:clearAccountOwnership]` - コメントエンティティ（`isFull`, `isEnder`, `isInvisible`, `customDurationMs` を含む）、表示位置／サイズ／フォント／フォーク種別 Enum、およびアカウント切替時の `isMyComment`/`nicoruId` 初期化ヘルパー。
- `[CommentListFilter.kt:CommentListFilter.apply]`, `[CommentListFilter.kt:CommentListFilterOption]`, `[CommentListFilter.kt:CommentSortOrder]` - NG 適用後の一覧を自コメント・投稿者コメント（`CommentFork.OWNER`）・本文で絞り込み、再生位置、ニコる数、コメント番号で並び替える。
- `[CommentListFilter.kt:canAutoScrollComments]`, `[CommentListFilter.kt:resolveCurrentPlayingCommentId]` - 既定条件での自動追従許可と、再生順一覧で現在の再生位置以前にある最後のコメント ID を返す。
- `[CommentNgRule.kt:CommentNgConfig]`, `[CommentNgRule.kt:CommentNgFilter.isNg]`, `[CommentNgRule.kt:CommentNgFilter.filter]` - コメント NG ルール設定と高速フィルターエンジン。
- `[ContentTree.kt:ContentTreeItem]`, `[ContentTree.kt:ContentTreeRelatives]` - コンテンツツリー（親作品・子作品）アイテムおよび種別判定・外部/再生リンク解決モデル。
- `[DanmakuSettings.kt:DanmakuAreaMode]`, `[DanmakuSettings.kt:DanmakuDisplaySettings]`, `normalizeDanmakuAlpha()`, `normalizeDanmakuScale()`, `normalizeDanmakuSpeedScale()`, `normalizeMaxVisibleComments()` - 弾幕表示領域モード Enum（`fromName`）、カスタマイズ設定、範囲定数（`MIN_DANMAKU_*` / `MAX_DANMAKU_*`）および正規化ヘルパー。
- `[DanmakuFontSettings.kt:DanmakuFontMode]`, `[DanmakuFontSettings.kt:DanmakuFontSlot]`, `[DanmakuFontSettings.kt:DanmakuFontConfig]`, `[DanmakuFontSettings.kt:DanmakuFontPackStatus]`, `[DanmakuFontSettings.kt:DanmakuFontSpecs]` - コメント互換フォントのモード（`SYSTEM` 既定 / `NOTO_COMPAT` / `CUSTOM`）・スロット（`DEFONT` / `GOTHIC` / `MINCHO`）・設定・パック状態および拡張子/表示名/容量フォーマット定数。
- `[DownloadStatus.kt:DownloadStatus]`, `[DownloadType.kt:DownloadType]`, `[DownloadedVideoItem.kt:DownloadedVideoItem]` - オフライン保存状態・保存種別・メタデータ（容量/時間フォーマット・`ownerAccountKey`・`reservationId` 予約識別子および `ACCOUNT_KEY_GUEST`/`ACCOUNT_KEY_UNKNOWN` 判定付き）。
- `[DownloadDeleteModels.kt:DownloadDeleteTarget]`, `[DownloadDeleteModels.kt:DownloadDeleteOutcome]`, `[DownloadDeleteModels.kt:BatchDownloadDeleteResult]` - 予約識別子付きのダウンロード削除対象、単体判定結果（`DELETED`/`OBSOLETE`/`ALREADY_DELETING`/`FAILED`）、一括削除結果集計。
- `[DownloadEnqueueResult.kt:DownloadEnqueueResult]`, `[DownloadEnqueueResult.kt:feedbackMessage]` - オフライン保存予約結果（`Enqueued`, `AlreadyRegistered`, `DeletingInProgress`, `ServiceStartFailed`, `Failed`）および共通日本語メッセージ整形。
- `[HomeMode.kt:HomeMode]`, `[HomeTabLayout.kt:HomeTabLayout]`, `[HomeRecommendFeed.kt:HomeRecommendFeed]` - ホームタブ種別 Enum（5タブ: `RECOMMEND` / `RANKING` / `FOLLOW` / `SHORTS` / `TAG_WATCH`・厳密解決 `fromNameOrNull` / 既定付き `fromName`）、タブ並び順・非表示集合・有効起動先の純粋正規化モデル、およびパーソナライズ推薦フィードモデル。
- `[WatchedTagSettings.kt:WatchedTagSettings]`, `[WatchedTagSettings.kt:TagWatchSortOption]`, `[WatchedTagSettings.kt:WatchedTagMutationResult]` - タグウォッチの正規化・重複排除・最大 50 件／64 文字・追加/削除/トグル/並び替え純粋モデル。
- `[InteractionModels.kt:LikeResult]` - いいね操作結果および投稿者お礼メッセージモデル。
- `[LibraryModels.kt:WatchHistoryItem]`, `[LibraryModels.kt:LocalPlaylist]`, `[LibraryModels.kt:PlaylistVideoItem]`, `[LibraryModels.kt:SearchHistoryItem]` - 端末視聴履歴・ローカルプレイリスト・検索履歴エンティティ。
- `[PlaybackStatsModels.kt:PlaybackStatsClockSample]`, `[PlaybackStatsModels.kt:PlaybackStatsDelta]`, `[PlaybackStatsModels.kt:PlaybackStatsTotal]`, `[PlaybackStatsModels.kt:PlaybackStatsDailyHourSummary]`, `[PlaybackStatsModels.kt:PlaybackStatsDateRange]`, `[PlaybackStatsModels.kt:PlaybackStatsVideoMeta]`, `[PlaybackStatsTracker.kt:PlaybackStatsTracker]` - 単調時計・1 時間境界分割（`watch_hour` / 不明 `-1`）ベースの時間帯別・動画別視聴時間・再生回数集計器と差分・合計・動画メタモデル（アカウント ID 非保持）。
- `[PlaybackStatsAnalyticsModels.kt]`, `[PlaybackStatsPeriodResolver.kt]`, `[PlaybackStatsAnalyticsRhythm.kt]`, `[PlaybackStatsAnalyticsBreakdowns.kt]`, `[PlaybackStatsAnalyticsBuilder.kt]` - 週/月/年/全期間の範囲解決・前期比・ストリーク・時間帯/曜日×3時間ヒートマップ・朝型/昼型/夜型/深夜型判定・通常/ショート比率・ジャンル/タグ集約・動画/投稿者ランキング・小ネタ・入口サマリー・日本語時間整形の純粋集計エンジン。
- `[NicoAccountModels.kt:UserSession]`, `[NicoAccountModels.kt:NicoUserProfile]`, `[NicoAccountModels.kt:AuthStepResult]`, `[NicoAccountModels.kt:OwnerProfile]`, `[NicoAccountModels.kt:formatRegisteredVersionLabel]`, `[NicoAccountModels.kt:UserVideoPage]`, `[NicoAccountModels.kt:UserSearchPage]`, `[NicoAccountModels.kt:CloudMylist]`, `[NicoAccountModels.kt:UserSeries]` - アカウントセッション、二段階認証結果、投稿者プロフィール（`isPremium: Boolean?`, `registeredVersion: String` および `(...)` 正規化ヘルパー付き）、投稿者動画/ショートページ（`totalCount: Int? = null` と変換前生件数 `rawItemCount` により欠損・0 件・除外消費件数を区別）、ユーザー検索ページ、公式マイリスト・シリーズモデル。
- `[PlayerGestureMode.kt:PlayerGestureMode]`, `[QualityPreference.kt:QualityPreference]` - スライド操作モードおよびデフォルト画質 Enum（`fromName`）。
- `[SearchFilter.kt:SearchTarget]`, `[SearchFilter.kt:SearchSort]`, `[SearchFilter.kt:RankingGenre]`, `[SearchFilter.kt:RankingTerm]` - スナップショット検索 v2 ターゲット/ソートおよびランキングジャンル/集計期間 Enum。
- `[SearchFilterCriteria.kt:SearchFilterCriteria]`, `[SearchFilterCriteria.kt:PostedDateRange]`, `[SearchFilterCriteria.kt:VideoDurationRange]`, `[SearchFilterCriteria.kt:MinViewCountFilter]` - 詳細絞り込み条件、適用項目数、東京時刻の投稿日時下限、動画時間と再生数の境界値。
- `[ThemeSettings.kt:AppThemeMode]`, `[ThemeSettings.kt:DarkThemeConfig]`, `[ThemeSettings.kt:ThemeSettings]` - デュアルテーマ（HyperOS / Material You）・ダーク設定・Dynamic Color・`isAmoledBlack`・`isBlurEnabled`・`defaultHomeMode`・`homeTabOrder`・`hiddenHomeTabs`・`homeTabLayout`・初回起動フラグ。
- `[AppUpdateInfo.kt:SemanticVersion]`, `[AppUpdateInfo.kt:ParsedReleaseNotes]`, `[AppUpdateInfo.kt:AppReleaseInfo]`, `[AppUpdateInfo.kt:AppReleasePage]`, `[AppUpdateInfo.kt:AppUpdateCheckInterval]`, `[AppUpdateInfo.kt:AppUpdatePolicy]`, `[AppUpdateInfo.kt:ReleaseNotesParser]` - アプリ更新の SemVer 比較（`-debug` 等除去）、ページング結果モデル、自動確認間隔プリセット（6 時間〜7 日）・設定間隔クールダウン／スキップ判定、非表示埋め込み JSON 抽出＆Markdown フォールバック分類。
- `[AutoBackupSettings.kt:AutoBackupInterval]`, `[AutoBackupSettings.kt:AutoBackupStatus]`, `[AutoBackupSettings.kt:AutoBackupSettings]`, `[AutoBackupSettings.kt:AutoBackupFileEntry]`, `[AutoBackupSettings.kt:selectFilesToPrune]` - 端末内定期自動バックアップの設定・状態・`hycohyco_auto_backup_*.json` 専用世代ローテーション判定（手動ファイル非干渉）の純粋 Kotlin モデル。
- `[AppInstallMethod.kt:AppInstallMethod]`, `[AppInstallMethod.kt:InstallMethodAvailability]` - 4 種のアプリ内 APK インストール方式（`NATIVE` / `SHIZUKU` / `SHEVERY` / `INSTALLER_X_REVIVED`）と端末上の利用可否状態モデル。
- `[VideoDetail.kt:VideoDetail]`, `[VideoDetail.kt:VideoTag]`, `[VideoDetail.kt:mergeNicodicMetadataFrom]`, `[VideoDetail.kt:BaseVideoInfo]`, `[VideoDetail.kt:VideoSeriesNav]`, `[VideoDetail.kt:VideoSeriesItem]`, `[VideoDetail.kt:VideoQualityOption]`, `[VideoDetail.kt:VideoStreamSession]` - 動画詳細メタデータ、タグ/大百科マージ、シリーズ導線、画質候補、HLS セッション。
- `[VideoDetail.kt:TagMutationOperation]` はタグ編集の追加・削除・ロック状態指定を表す。`[VideoDetail.kt:TagBatchMutationResult]` は最新の確定一覧、総件数、成功件数、ロックスキップ件数、最初の失敗理由を保持する。
- `[VideoStoryboard.kt:VideoStoryboard]`, `[VideoStoryboard.kt:StoryboardFrameSpec]`, `[VideoStoryboard.kt:resolveStoryboardSheetUrl]` - 公式 `nvpc_next` 準拠のストーリーボードフレーム算出と相対シート URL 解決（純粋 Kotlin・Android 非依存）。
- `[VideoCollection.kt:CloudMylistAccessScope]`, `[VideoCollection.kt:VideoCollectionTarget]`, `[VideoCollection.kt:CollectionMetadata]`, `[VideoCollection.kt:LoadedVideoCollection]` - コレクション取得の対象種別（自分用／公開／所有者不明マイリスト・あとで見る・シリーズ）、メタ情報、適用順、総数有無、除外件数を表す純粋 Kotlin モデル。
- `[VideoSortOrder.kt:VideoSortOrder]`, `[VideoSortOrder.kt:applySort]`, `[VideoSummary.kt:VideoSummary]` - 公式完全網羅ソート順（`USER_VIDEO_SORT_ORDERS`, `SERIES_SORT_ORDERS`, `MYLIST_SORT_ORDERS`）、ソート拡張、および `Locale.ROOT` 統一済みフォーマットを持つ動画サマリ。

## Invariants
- `[ThemeSettings.kt:ThemeSettings.effectiveDynamicColor]`: `themeMode == AppThemeMode.MATERIAL_YOU && isDynamicColor` 時のみ `true` を返し、HyperOS モード時は Dynamic Color を抑止する。
- `[NicoAccountModels.kt:UserSession.isLoggedIn]`: 空でない `userSessionCookie` と `userId > 0L` の双方を満たすときのみ `true` とし、`formattedCookieHeader` は非空時に必ず `"user_session="` 接頭辞を付与する。
- `[CommentCommandParser.kt:CommentCommandParser.parse]`: 既定値は `NAKA`, `MEDIUM`, `0xFFFFFFFF.toInt()`, `DEFONT`, `isTranslucent = false`, `is184 = false`, `isFull = false`, `isEnder = false`, `isInvisible = false`, `customDurationMs = null`。`#` 16 進数表記は 3・6・8 桁のみ解釈し、不正形式時は `0xFFFFFFFF.toInt()` へフォールバックする。`@秒数` は `100L..60_000L` ms にクランプする。
- `[CommentNgRule.kt:CommentNgFilter.isNg]`: `score < minScoreThreshold` → `hide184Comments && is184` → `ngUserIds` 一致 → `ngWords` 部分一致（大小無視）→ `ngRegexes` 一致の順に評価する。
- `[VideoDetail.kt:VideoDetail.isShort]` および `[VideoSummary.kt:VideoSummary.isShort]`: `contentType` が `"short"`（大小無視）または ID が `"ss"` 始まり（大小無視）のときショート動画と判定する。
- `[VideoDetail.kt:mergeNicodicMetadataFrom]`: 新タグの `isNicodicArticleExists == false` かつ名前が一致する場合に限り、旧タグの大百科フラグ・URL・要約を引き継ぐ。
- `VideoDetail.isOwner` は現在の視聴者が投稿者本人かを示す。投稿者判定が得られない場合の既定値は `false`。
- `[LibraryModels.kt:WatchHistoryItem.progressRatio]` および `[CloudHistoryModels.kt:CloudWatchHistoryItem.progressFraction]`: 動画長が `<= 0` の場合は `0f`、それ以外は `0f..1f` にクランプする。
- Enum の `fromName` ヘルパー（`DanmakuAreaMode`, `DownloadStatus`, `DownloadType`, `HomeMode`, `PlayerGestureMode`, `QualityPreference`）は `null` や未知文字列に対し各 Enum の既定値へフォールバックする。一方 `HomeMode.fromNameOrNull` は未知値を `null` のまま返し、`HomeTabLayout` のリスト・集合解析で未知値が `RANKING` に化けるのを防ぐ。
- `[HomeTabLayout.kt:HomeTabLayout]`: 全5タブの重複なし並び順（旧4タブ保存データは `TAG_WATCH` を末尾補完）、全5件同時非表示の禁止（全非表示時は全表示へ回復）、表示先頭への起動先自動補正、およびドラッグ・上下ボタン共通の `reorderModes` を純粋関数で保証する。
- `[PlaybackStatsTracker.kt:PlaybackStatsTracker]`: 動画 ID 不明時は計測せず直前の ID を流用しない。累計 5 秒の実再生（または 5 秒未満かつ先頭から実再生済みの自然終了／初回ループ到達）でセッションあたり 1 回のみ加算し、250ms 以下の極短尺動画では `0ms` のみを先頭とみなす。末尾シーク単独・倍速倍率・壁時計急変・単調時計逆行で増減・重複させない。1 時間・日付境界では実経過時間を終端から逆算して分割し、回数は条件成立時刻（午前0時ちょうどは翌日）の日付・時間帯に付与する。`onStatsDeleted` は対象動画（null は全件）の未保存差分を破棄し、計測中の動画が対象なら累計再生時間・回数カウント・短尺完走判定を削除時点からやり直す。

## Side Effects
- なし（純粋 Kotlin モデル・演算のみ）

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
