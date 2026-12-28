# ui/common

## Overview
複数機能パッケージ間で共有する UI ユーティリティおよび共通モーダル／画像ローダーを提供するパッケージ。正規 `nicovideo.jp` URL 生成、OS 共有・クリップボードコピー、URL 共有シート、および `HycoAsyncImage` と動画共通部品サブパッケージ（`./video/EGM.md`）をホストする。

## Interface
- `[ExternalWebLink.kt:isExternalWebLink]`, `[ExternalWebLink.kt:openExternalWebLink]` - 外部リンク文字列の `http`/`https` スキーム・ホスト検証、ユーザー情報除外、起動失敗時の警告ログ・Toast 通知、および起動成功時のみ実行される `afterOpen` フックを提供する共通ヘルパー。
- `[AppVersionHelper.kt:resolveInstalledAppVersionName]` - インストール済みアプリの `versionName` を取得する共通ヘルパー。
- `[AppUpdateController.kt:AppUpdateController]`, `[AppUpdateUiModels.kt:AppUpdateUiState]`, `[AppUpdateUiModels.kt:AppUpdatePhase]`, `[AppUpdateUiModels.kt:toAppUpdatePhase]`, `[AppUpdateUiModels.kt:resolveUnappliedReleases]`, `[AppUpdateUiModels.kt:fetchUnappliedReleases]`, `[AppUpdateUiModels.kt:hasImportantRelease]` - 起動時設定間隔クールダウン自動チェック・手動確認・未適用バージョン降順抽出（`activeRelease` より新しい版を除外、上限 20 件・重複排除・失敗時最新 1 件フォールバック）・スキップ記憶・直接 APK ダウンロード進捗/インストール制御・複数バージョン Debug サンプルシート表示を統括するアプリ共有コントローラー。
- `[BoundedSummaryCache.kt:BoundedSummaryCache]` - 最大保持件数（既定 500 件）付きのスレッドセーフ LRU メモリキャッシュ（`invalidate` / `invalidateAll` / `clear` 対応）。
- `[DanmakuSettingsOptions.kt:DanmakuSettingsOptions]` - 弾幕設定画面・プレイヤー設定パネルで共有する文字サイズ倍率・速度倍率・同時表示数上限の選択肢定数。
- `[EndlessScrollEffect.kt:shouldAutoLoadMore]`, `[EndlessScrollEffect.kt:EndlessScrollEffect]` - 10 箇所の画面／シートで共有する `LazyColumn` 末尾スクロール自動追加読込エフェクト（`threshold`・`loadWhenEmpty`・`triggerKey` 引数化、エラー時は自動再要求停止）。
- `[HycoAsyncImage.kt:HycoAsyncImage]` - Ktor 通信と `LruCache` メモリキャッシュを備えた軽量非同期画像ローダー（Stage 1B で `ui/designsystem/components/` から移設）。
- `[HycoImageDownloadGuard.kt:HycoImageDownloadGuard]` - 同時画像取得数上限（`MAX_CONCURRENT_IMAGE_FETCHES = 6`）・受信サイズ上限（`MAX_ASYNC_IMAGE_BYTES = 8 MiB`）・nicovideo.jp/nimg.jp 配下のHTTPS URL検証を適用する画像取得ガード。画像クライアントはリダイレクトを無効化する。
- `[HycoFollowButton.kt:HycoFollowButton]` - 視聴画面投稿者カードとユーザー詳細画面ヘッダーで共有するフォロー／フォロー中トグルボタン。
- `[HycoUrlShareSheet.kt:HycoShareUtils]` - `videoUrl`・`userUrl`・`mylistUrl`・`seriesUrl`・`shareText`・`copyToClipboard` を提供するシングルトンヘルパー。
- `[HycoUrlShareSheet.kt:HycoUrlShareSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）で OS 共有・URL コピー・生 ID コピーを提供する共通シート。
- `[LoginNavigation.kt:LocalLoginLauncher]` - 画面階層を問わずルート上の `[LoginSheet]` を起動するための `CompositionLocal`。
- `[WatchedTagActions.kt:LocalWatchedTagActions]`, `[WatchedTagActions.kt:ProvideWatchedTagActions]` - 動画詳細タグメニューや検索結果上部からタグウォッチを追加／解除する共有 `CompositionLocal` ホスト（DataStore 書込例外捕捉・`CancellationException` 再送出）。
- `[NotificationPermissionCoordinator.kt:NotificationPermissionFeature]`, `[NotificationPermissionCoordinator.kt:NotificationPermissionGateState]`, `[NotificationPermissionCoordinator.kt:NotificationPermissionRationaleDialog]`, `[NotificationPermissionCoordinator.kt:LocalNotificationPermissionRequester]` - API 33+ 通知権限をアプリ起動時ではなく再生・保存の機能別導線で説明付き要求（同一セッション重複抑止・拒否後も操作/閲覧継続）する調整ヘルパー。
- `./video/EGM.md` - 共有動画カード・ソートバー・タグチップ／ダイアログ群（`VideoItemCard`, `VideoSortSelector`, `VideoTagChipGroup`, `VideoTagDialogs`）。

## Invariants
- `[ExternalWebLink.kt:openExternalWebLink]` は `isExternalWebLink` を通過した安全な `http`/`https` URL のみ `UriHandler.openUri` へ渡し、起動失敗時は `afterOpen()` を実行しない。
- `[HycoUrlShareSheet.kt:HycoShareUtils]` は `videoUrl`・`userUrl`・`mylistUrl`・`seriesUrl` に対し常に正規 URL `https://www.nicovideo.jp/...` を生成する。
- `[HycoAsyncImage.kt:HycoAsyncImage]` は URL・要求デコード幅・高さの組で画像を識別する。共有 `LruCache`（`imageMemoryCache`）を `Runtime.getRuntime().maxMemory()` の `1/8` 基準で 16MB〜64MB に制限し、表示開始時にキャッシュ済みの場合は `Crossfade` をスキップする。
- `[HycoUrlShareSheet.kt:HycoUrlShareSheet]` は常駐 `visible` 契約に従い、`HycoModalBottomSheet` 経由で `HycoOverlayHost` へ描画する。
- `[AppUpdateController.kt:AppUpdateController]` は方式の利用可否をダウンロード前に確認する。標準方式の権限待ちは APK パスを保持し、設定から許可済みで戻ると適用を再開する。ダウンロード時・キャッシュ再利用時および全方式の適用直前に `ApkPackageVerifier.verifyApkFile()` と `expectedSha256`（非 null 時）の一致確認を行い、失敗時は理由を通知する。

## Side Effects
- `[HycoAsyncImage.kt:HycoAsyncImage]` は独立した `SupervisorJob` と `Dispatchers.IO` 上で `followRedirects = false` 設定の `HycoHttpClientProvider.sharedKtorClient` 派生クライアントおよび `[HycoImageDownloadGuard.kt:HycoImageDownloadGuard]` を用いて HTTP GET を共有する。画面のキャンセルはその画面の待機に伝播し、成功画像のキャッシュ登録と完了したインフライトの削除は共有タスクが担う。
- `[HycoUrlShareSheet.kt:HycoShareUtils.shareText]` は `Intent.ACTION_SEND` チューザを起動し、`[HycoUrlShareSheet.kt:HycoShareUtils.copyToClipboard]` は `ClipboardManager` 書き込みと `Toast` 表示を行う。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
- Run: `python .github/scripts/check_designsystem_quarantine.py`
