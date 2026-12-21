# data/diagnostics

## Overview
初期オフ・端末内保存・外部送信なしの最小クラッシュ診断基盤を提供するパッケージ。未捕捉 JVM 例外から許可項目のみを同期抽出し、`noBackupFilesDir` 配下に直近 1 件を原子的に保存する。削除失敗時は永続マーカーで旧記録を隔離し、プロセス寿命の共有コントローラでセッション監視・削除・非同期状態を一元管理する。

## Interface
- `[CrashDiagnosticRecord.kt:CrashDiagnosticRecord]`, `[CrashDiagnosticRecord.kt:CrashDiagnosticFrame]`, `[CrashDiagnosticRecord.kt:CrashRecordReadResult]` - スキーマ版（`1`）・アプリ版・API レベル・例外型・許可済みクラス/メソッド/行番号のみを保持するモデル（最大 32 フレーム・16 KiB）。`PendingDeletion` で削除待ち旧記録を非表示隔離する。
- `[CrashDiagnosticRecord.kt:buildCrashDiagnosticRecord]`, `[CrashDiagnosticRecord.kt:formatCrashDiagnosticForDisplay]`, `[CrashDiagnosticRecord.kt:createSyntheticCrashDiagnosticSample]` - 例外メッセージ・ファイル名・絶対パスを参照せず R8 難読化記号を許可文字規則内で保持する構築関数、R8 `retrace` 互換整形関数（`Unknown Source:<line>`）、およびデバッグ確認・テスト用の合成サンプル生成関数。
- `[CrashDiagnosticCodec.kt:CrashDiagnosticCodec]` - 書き込み側はリフレクションと `kotlinx.serialization` を避けた手動 JSON 生成（16 KiB 上限で妥当 JSON 保持）、読み込み側は厳格な許可キー・スキーマ版・識別子・サイズ検証を行い破損/旧形式を `CorruptedOrUnsupported` として返す。
- `[CrashDiagnosticsState.kt:CrashRecordDeleteReason]`, `[CrashDiagnosticsState.kt:CrashDiagnosticsPendingFailure]`, `[CrashDiagnosticsState.kt:PendingMarkerState]`, `[CrashDiagnosticsState.kt:CrashDiagnosticsSnapshot]`, `[CrashDiagnosticsState.kt:CrashDiagnosticsState]` - 削除契機・無効化フラグ保存失敗と記録削除失敗の区別・永続マーカー解析（未知/破損値はフェイルクローズ）・ストア/コントローラのスナップショット定義。
- `[CrashDiagnosticsFiles.kt:CrashDiagnosticsFiles]` - `noBackupFilesDir/crash_diagnostics/` 配下の原子的書換・境界付き読込・`enabled.flag`/`delete_pending.flag` 読取・保存ヘルパー。
- `[CrashDiagnosticsMarkerOps.kt:CrashDiagnosticsMarkerOps]` - ファイルロック下での無効化・削除時の先行マーカー書込（write-ahead）、失敗種別保持、解除失敗時のフェイルクローズ処理。
- `[CrashDiagnosticsStore.kt:CrashDiagnosticsStore]`, `[CrashDiagnosticsStore.kt:FileCrashDiagnosticsStore]` - 有効フラグ・直近 1 件 JSON・`delete_pending.flag` を隔離保存するストア。クラッシュ時は `ReentrantLock.tryLock()` で非ブロッキング保存し、`generation` と `toggleGeneration` で古い書込・有効化復活を防ぐ。
- `[UnavailableCrashDiagnosticsStore.kt:UnavailableCrashDiagnosticsStore]` - 初期化失敗時にアプリ起動を維持するための利用不可フォールバックストア。
- `[CrashDiagnosticsSessionObserver.kt:CrashDiagnosticsSessionObserver]` - `AccountSessionTracker` を購読し、起動時の初回読込では記録を消さず、実ログアウト・アカウント切替・明示的再ログイン時のみコールバックする単一監視ヘルパー。監視開始時に状態と明示的遷移回数を取得し、初回通知も比較して購読開始までの遷移を検出する。
- `[CrashDiagnosticsController.kt:CrashDiagnosticsController]`, `[CrashDiagnosticsController.kt:CrashDiagnosticsActionResult]` - プロセス寿命の共有コントローラ。読込（`refreshJob`）と書込（`mutationMutex`）を分離し、`activeMutationCount` で `isMutating` 残留を防ぎ、`sessionEpoch`/`mutationRevision`/ストア世代照合で古い読込・書込の復活を遮断する。
- `[CrashDiagnosticsUncaughtHandler.kt:CrashDiagnosticsUncaughtHandler]` - 既存の `Thread.UncaughtExceptionHandler` を保持・冪等ラップし、有効時のみ最小記録して必ず既存ハンドラへ委譲する。再入・並行クラッシュ時は `AtomicBoolean` で二重書込を抑止する。
- `[CrashDiagnosticsRuntime.kt:CrashDiagnosticsRuntime]`, `[CrashDiagnosticsRuntime.kt:isRealAccountTransition]` - Koin 起動前の初期化、ストア生成失敗時の `UnavailableCrashDiagnosticsStore` 固定返却、診断利用不可時・監視開始固有失敗を吸収する安全開始ヘルパー。

## Invariants
- 初期状態はオフ。フラグ欠損・破損・読取失敗はすべて無効扱いとし、未知/破損の `delete_pending.flag` は無効・削除待ち（フェイルクローズ）とする。
- 例外メッセージ・自由文字列・URL・Cookie・ログ・アカウント/端末/動画識別子・履歴・画面名・絶対パスを一切保持・出力しない。`delete_pending.flag` も固定 ASCII トークンのみ保持する。
- `noBackupFilesDir` は Android Auto Backup / 端末移行の対象外であり、独自 JSON `BackupManager` にも含めない。
- クラッシュ発生時は通信・DI 解決・コルーチン待機・DB ロックを行わず、書込失敗・容量不足・OOM 時も例外を握りつぶして既存ハンドラへ必ず委譲する。
- 削除失敗時は `delete_pending.flag` とメモリ状態で旧記録を非表示隔離し、再読込・ViewModel 再生成・アプリ再起動後も表示・コピーさせない。新しい正常記録の原子置換とマーカー消去が両方成功した場合のみ通常表示へ復帰する。
- **永続化自体の失敗時の限界**: ファイル削除だけでなく `delete_pending.flag` の書込も拒否される環境（保存先ディレクトリの完全読取専用・容量枯渇・FS 破損等）では、現プロセス内はメモリ状態で隔離するが、プロセス再起動をまたいで失敗事実を保持する保証はファイルシステムに依存する。
- アカウント切替・ログアウト時の削除失敗はセッション・認証処理へ波及させない。
- 診断ストア固有の初期化失敗のみ `UnavailableCrashDiagnosticsStore` へ隔離し、無関係な Koin 定義不備は握り潰さない。

## Side Effects
- `noBackupFilesDir/crash_diagnostics/enabled.flag`・`latest_crash.json`・`delete_pending.flag`（および一時 `.tmp`）の作成・原子的置換・削除を行う。
- ストア利用可能時のみ `Thread.setDefaultUncaughtExceptionHandler` にラッパーを登録する。

## Verification
- JVM: `CrashDiagnosticCodecTest`, `CrashDiagnosticsStoreAndHandlerTest`, `CrashDiagnosticsControllerTest`, `SettingsCrashDiagnosticsViewModelTest`
