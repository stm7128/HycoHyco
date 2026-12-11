# Batch M64-6 ショート・ウィジェット・アプリ更新の操作改善

## 責務と概要

ショートの個別エラーと一時停止からの復帰、ホームウィジェットの最小幅での操作、アプリ更新のインストール許可設定からの復帰を扱う。監査対象は `UX-06`、`UX-08`、`UX-05`、`SEC-02` の APK 再検証と `Q-09` の更新状態書き換え。作業ブランチは `wip/m64-6-shorts-widget-update-ux`。実装計画は合意済み。

## 関連ファイルと実装手順

| 手順 | 変更予定ファイル | 設計方針 |
| --- | --- | --- |
| 1 | `ui/shorts/ShortPageContent.kt`、`ui/shorts/ShortsOverlayControls.kt` | 確定ページの読込・再生エラーに「再試行」を表示する。準備済みの一時停止中は中央に再生アイコンを表示し、再開後は消す。フォローボタンとプロフィールを独立した操作にし、フォローのタップ領域を 48 dp に広げる。 |
| 1 の接続 | `ui/shorts/ShortsPagerScreen.kt`、`ui/shorts/ShortsViewModel.kt` | 承認済みの追加変更。画面から確定ページの再試行を渡し、ViewModel の重複確定判定を明示的な再試行時に限り通過させる。対象のページキャッシュを外して既存の読み込み処理に戻す。 |
| 2 | `ui/widget/HycoPlayerWidget.kt` | `LocalSize` の幅を既存のサイズ区分と照合し、180 dp 帯では再生／一時停止を 1 つ表示する。幅が足りるサイズでは前後 10 秒のシークも表示する。メディアがないときは Glance の既存のアプリ起動アクションを使う。 |
| 3 | `ui/common/AppUpdateController.kt`、`ui/main/AppUpdateInstallControls.kt`、`ui/main/AppUpdateSheet.kt` | 権限待ち状態に APK パスを保持する。設定を開き直す操作と同じ APK でインストールを試す操作を出す。再利用時とインストール呼び出し直前に APK を再検証する。方式をダウンロード前に確認し、利用不可の場合は理由と方式切替を案内する。ダウンロード中の閉じ要求は抑止し、明示的な中止操作を提供する。`AppUpdateController` の部分更新を `MutableStateFlow.update` に統一する。 |

各手順の仕様と関連する `EGM.md` を同期し、ビルド確認後に日本語の Conventional Commits 形式でコミットする。

## データフローと状態遷移

- ショートでは確定ページの読込または Media3 の再生が失敗したときにエラーを表示する。「再試行」から同じ動画の詳細と再生セッションの読み込みを再度開始する。読込・バッファリング中は進捗を表示し、再生の準備ができて一時停止中は中央の再生アイコンを表示する。
- ウィジェットは `PreferencesGlanceStateDefinition` の `KEY_HAS_MEDIA` と `LocalSize` に応じて、アプリ起動、再生／一時停止のみ、または再生／一時停止とシークを表示する。アプリアイコンはメディアがない広幅時に表示し、メディアがあるときは動画情報に幅を割り当てる。再生操作は既存の Glance アクションで受け付ける。
- 更新の開始前に選択方式が利用可能かを再確認する。起動中に利用状況が変わった場合は、選択方式の状況再確認や方式切替で復帰できる。ダウンロード後は `ApkPackageVerifier.verifyApkFile()` を通して既存のインストーラーに渡す。標準方式が権限を要求したら、APK パスを保持した権限待ちに進む。設定から未許可で戻ったら権限待ちを維持し、許可済みで戻ったらキャッシュ済み APK を再検証して適用する。手動再試行も検証を経て同じ経路へ進む。APK が消失または検証に失敗した場合は理由を表示し、明示的なダウンロード操作に戻す。

## 注意点と完了条件

- 通常のショートページ確定では、進行中の読み込みと再生中のページの重複起動を防ぐ。エラー・一時停止の表示は対象動画が確定しているページに限定する。
- 権限待ち中は設定画面の自動起動を一度だけ消費する。同一リリースの既存ファイルをダウンローダーが選択する経路と、権限待ち・フォールバックから APK を再利用する経路を確認する。特権プロセス側の追加検証とサイズ上限は別スコープとする。
- ダウンロード・適用中の閉じ要求では進捗状態を保持する。シートが閉じ要求の通知前に隠れる場合は、スクロール位置を維持して再表示する。ダウンロード中は「ダウンロードを中止」で明示的に中止できる。
- `app/build.gradle.kts`、`AndroidManifest.xml`、`ui/designsystem/` は今回の範囲外。`ui/widget/` は Glance を使用する。
- Windows PowerShell 5.1 で `:app:assembleDebug`、`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:compileDebugAndroidTestKotlin`、デザインシステム隔離スクリプト、`app/src` の Kotlin 行数検査を実行する。
- ショートのエラーからの復帰、180 dp 帯の表示、権限を拒否・許可して戻る操作、ダウンロード中のシート操作は実機での確認項目とする。端末操作はユーザーが行う。

## 検証記録

- [x] 手順 1 の `:app:assembleDebug` が成功。
- [x] 手順 2 の `:app:assembleDebug` が成功。
- [x] Windows PowerShell 5.1 で `:app:assembleDebug`、`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:compileDebugAndroidTestKotlin` が成功。単体テストは 176 件成功、Lint の指摘は 0 件。
- [x] デザインシステム隔離は Stage 4 で違反 0 件。`app/src` 配下の Kotlin 401 ファイルで 300 行超過は 0 件。
