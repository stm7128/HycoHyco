# 認証とアカウント切替

[依頼別の案内](../00_overview.md) ｜ [担当モジュール](../../app/src/main/java/com/github/stm7128/hycohyco/domain/session/EGM.md)

同じ利用者がログインし直した場合にも、前の確認画面や古い通信結果を引き継がない。操作を開始した時点、送信直前、結果適用直前の3か所を確認する。

## セッションの所有者

1. [NicoWebLoginNavigation](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/NicoWebLoginNavigation.kt) がログイン画面の遷移先を判定する。[NicoWebLoginView](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/NicoWebLoginView.kt) は初回ロード前に [WebLoginCookies](../../app/src/main/java/com/github/stm7128/hycohyco/util/WebLoginCookies.kt) で残留 Cookie の消去完了と結果を待機し、開始失敗・残留時は WebView を生成せず再試行導線を出す（元から Cookie がない場合は正常扱い）。[LoginSheet](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/LoginSheet.kt) は [LoginSheetAttemptController](../../app/src/main/java/com/github/stm7128/hycohyco/ui/settings/LoginSheetAttemptController.kt) で離脱・再認証時の進行中試行をキャンセル／無効化し、表示中のみ `FLAG_SECURE` を付与し、Cookie 手動入力のマスク・離脱時クリア・固定文言エラー表示を行う。認証情報の値をログ（Debug を含む）や UI の監視キーに含めない。
2. [AuthRepositoryImpl](../../app/src/main/java/com/github/stm7128/hycohyco/data/repository/AuthRepositoryImpl.kt) の `importSessionCookie` は入力を正規化し、プロフィールを取得して保存する。操作世代と `stateMutex`・取消確認で、古いログインやプロフィール更新が新しいセッションやログアウト状態を永続化層で上書きしないよう防ぐ。ログイン開始後に旧アカウントのプロフィール更新が始まると操作世代が一致するため、保存直前に利用者 ID と Cookie も照合する。[AuthPreferencesDataSource](../../app/src/main/java/com/github/stm7128/hycohyco/data/local/AuthPreferencesDataSource.kt) が認証用の永続化を担う。ログアウトでは世代更新後に保存セッションと Web ログイン用 Cookie を消去する。
3. [AccountSessionTracker](../../app/src/main/java/com/github/stm7128/hycohyco/domain/session/AccountSessionTracker.kt) は利用者と認証状態の変化を監視する。明示的なログイン成功・ログアウトでは `markExplicitSessionTransition` が世代を進める。同じ利用者 ID でも前のガードを再利用できない。世代番号の増分を固定値と仮定せず、一致を確認する。

## 変更操作の確認点

| 時点 | 確認する処理 |
| --- | --- |
| 確認画面を表示 | 世代を固定する。共通アクションシートは [MainShellVideoActionHost](../../app/src/main/java/com/github/stm7128/hycohyco/ui/main/MainShellVideoActionHost.kt) がセッション変化で閉じる。確定時に新世代を取り直して古い操作に付与しない |
| 送信直前 | [LibraryCloudSingleActions](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudSingleActions.kt) は表示時の世代と現在のガードを照合し、そのガードを渡す。一括では [LibraryCloudBatchActions](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudBatchActions.kt) の確認トークンと各送信時の照合を追う |
| Repository | [SessionVerificationHelper](../../app/src/main/java/com/github/stm7128/hycohyco/data/repository/SessionVerificationHelper.kt) の `resolveVerifiedSessionCookie` で期待するセッションと保存状態を比較する。不一致時は送信せず、古い操作を新しいアカウントで自動再試行しない |
| 応答と取消 | [LibrarySessionOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/library/LibrarySessionOperations.kt) は旧ジョブをキャンセルし、対象の一覧・選択・抑止状態をリセットする。遅延応答、部分成功、変更通知にも現在の世代だけを反映する |

通常再生の読み込みは [PlayerSessionOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerSessionOperations.kt)、ショートのフィードや一覧は [ShortsSessionOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsSessionOperations.kt) も追う。表示を閉じる処理だけでは、既に開始した通信や遅れて返る結果を防げない。

復元データや設定入力の検証も各反映経路で共通化する。[SafeNgRegex](../../app/src/main/java/com/github/stm7128/hycohyco/domain/util/SafeNgRegex.kt) は設定保存・読込とバックアップ復元で同じ長さ/構造検証を使い、検証を通らないパターンは読込・保存・復元の各経路で除外する（設定画面に正規表現の入力欄はない）。バックアップの動画サムネイル URL は許可ドメイン配下の HTTPS に限定する。

## 確認

[AccountSessionRepositoryGuardTest](../../app/src/test/java/com/github/stm7128/hycohyco/domain/session/AccountSessionRepositoryGuardTest.kt) で送信前の拒否、[AccountSessionViewModelIsolationTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/session/AccountSessionViewModelIsolationTest.kt) で画面状態、[LibraryCloudSessionConfirmationTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/library/LibraryCloudSessionConfirmationTest.kt) で別アカウントと同一利用者の再認証を確認する。実機ではログインを中断した場合の表示と、再認証時に古い確認画面が残らないことを確認する。

## 復元と更新の境界

- `BackupImportValidation` はプレイリスト ID が 256 文字を超える場合、先頭が一致する別のリストを統合しないよう、DB に反映する前にバックアップ全体を拒否する。書き出しにも同じ検証を適用する。`BackupImportValidationTest` で境界値と共通の接頭辞を持つ ID を検証する。
- Shizuku・Shevery の `ShizukuInstallUserService` は、Binder 呼び出し元 UID に対応するパッケージが現在の `BuildConfig.APPLICATION_ID` だけの場合に処理する。異なるビルド、他パッケージとの UID 共有、照会失敗は拒否する。`ApkInstallerLogicTest` がこの判定を扱う。配布 APK の署名検証はアプリ側の `ApkPackageVerifier` が担う。
