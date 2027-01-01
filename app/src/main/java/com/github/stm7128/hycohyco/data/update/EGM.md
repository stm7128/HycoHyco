# data.update

## Overview
GitHub Releases 上の公式 APK アセットの直接ダウンロード、署名・パッケージ検証、および 4 方式（標準インストーラー / Shizuku / Shevery / InstallerX Revived）によるアプリ内更新適用を提供するパッケージ。

## Interface
- `[ApkDigestUtils.kt:toLowerHex]`, `[ApkDigestUtils.kt:sha256Hex]`, `[ApkDigestUtils.kt:computeFileSha256Digest]`, `[ApkDigestUtils.kt:computeFileSha256Hex]` - ロケール非依存の小文字 16 進変換および SHA-256 ダイジェスト算出（`expectedSize` 厳密照合対応）を集約する内部ヘルパー。
- `[ApkUpdateDownloader.kt:ApkUpdateDownloader]` - `cacheDir/updates/` へのストリーミング APK 取得・進捗通知・キャンセル削除・SHA-256 ダイジェスト照合（キャッシュ再利用時・取得完了後）・検証失敗時破棄および不要キャッシュ掃除を行う。
- `[ApkPackageVerifier.kt:ApkPackageVerifier]`, `[ApkPackageVerifier.kt:ApkSigningProfile]` - `PackageManager` と `SigningInfo`（API 28〜29 の `getPackageArchiveInfo` 対策として `GET_SIGNING_CERTIFICATES or GET_SIGNATURES` 併用および `signatures` フォールバック付き）を用いて現行アプリとのパッケージ名一致・署名検証（複数署名は全集合一致、単独署名は順方向鍵更新のみ許可）・非ダウングレード（既定 `allowSameVersion = false` で同一 `versionCode` も拒否）を検証する。
- `[ApkInstaller.kt:ApkInstallCoordinator]`, `[ApkInstaller.kt:ApkInstallOutcome]` - 端末上の各方式の利用可否・権限状態を判定し、選択方式のインストーラーを起動するファサード。
- `[IntentApkInstaller.kt:IntentApkInstaller]` - `FileProvider` URI と `ClipData` を付与し、標準方式（`REQUEST_INSTALL_PACKAGES` 確認＋許可画面誘導付き・非自アプリのシステムパッケージインストーラーを優先解決し既定解決へフォールバック）または InstallerX Revived（`com.rosan.installer.x.revived`）を起動する。
- `[PrivilegedApkInstaller.kt:PrivilegedApkInstaller]`, `[ShizukuInstallUserService.kt:ShizukuInstallUserService]` - `Shizuku` / `SheveryPrivilege` の権限定期待機および UserService AIDL（`IApkInstallUserService`）経由で `pm install-create / write / commit` を実行する。
- `[HycoSheveryProvider.kt:HycoSheveryProvider]` - 起動時 `onCreate()` での `SheveryPrivilege.connectFast()` 再帰呼び出しを避け、`attachInfo`・`call` 等の親挙動を維持する `SheveryProvider` ラッパー。

## Invariants
- `[ApkUpdateDownloader.kt:ApkUpdateDownloader]` - 初期 URL は `parseHttpsUrl`（OkHttp `HttpUrl` で `..` / `%2e%2e` 正規化済み）を用いた `GitHubReleaseMapper.isAllowedGitHubReleaseUrl` かつ `.apk` 拡張子に限定し、リダイレクト先も HTTPS（未指定またはポート 443 限定・ユーザー情報なし）かつ `github.com` / `*.githubusercontent.com` のみを許可する（上限 200 MiB）。`expectedSha256` 照合とパッケージ検証は一時 `.part` ファイル時点で完了してから `.apk` へリネームし、キャッシュ再利用時・検証失敗時はファイルを削除する。
- `[PrivilegedApkInstaller.kt:PrivilegedApkInstaller]` - 権限定期待機・UserService バインド後に `ApkPackageVerifier.verifyApkFile` と SHA-256 再算出（`expectedSha256` 指定時は一致検証）を行ってから `service.installApk` へ渡す。
- `[ApkPackageVerifier.kt:ApkPackageVerifier]` - パッケージ名不一致・複数署名の一部不一致・単独署名の逆方向鍵更新/未継承履歴・versionCode ダウングレード（および既定 `allowSameVersion = false` 時の同一 versionCode）を検出した場合は即座に `Invalid` とし APK を削除する。
- `[ShizukuInstallUserService.kt:ShizukuInstallUserService]` - `pm install-create` では `-d`（ダウングレード許可）を付けない。`install-write` の出力を APK 転送中から読み取り、出力を読み切ってから終了を待つ。`install-commit` は終了コード 0 と `Success` を要求し、未確定セッションには終了処理で `pm install-abandon` を発行する。
- `[ShizukuInstallUserService.kt:installApk]` - APK の申告長を 1 バイト以上 200 MiB 以下に制限する。記述子の長さが取得できる場合は申告長と照合してからセッションを作成し、転送時は実データが申告長と一致することを確認する。

## Side Effects
- `cacheDir/updates/` への一時 `.part` / `.apk` 書込・削除。
- `FileProvider` 経由での `Intent.ACTION_VIEW` 起動、または Shizuku / Shevery UserService 経由の `PackageManager` 更新コミット実行。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`

- 特権サービスは呼び出し UID から算出した `userId = callingUid / 100_000` を指定して `pm list packages -U --user <userId>` を実行し、カンマ区切り UID を含めて取得したパッケージがこのビルドの `BuildConfig.APPLICATION_ID` と一致する場合だけ許可する。
