# data/diagnostics

## Overview
初期オフ・端末内保存・外部送信なしの最小クラッシュ診断基盤を提供するパッケージ。未捕捉 JVM 例外から許可項目のみを同期抽出し、`noBackupFilesDir` 配下に直近 1 件を原子的に保存する。

## Interface
- `[CrashDiagnosticRecord.kt:CrashDiagnosticRecord]`, `[CrashDiagnosticRecord.kt:CrashDiagnosticFrame]`, `[CrashDiagnosticRecord.kt:CrashRecordReadResult]` - スキーマ版（`1`）・アプリ版・API レベル・例外型・許可済みクラス/メソッド/行番号のみを保持するモデル（最大 32 フレーム・16 KiB）。
- `[CrashDiagnosticRecord.kt:buildCrashDiagnosticRecord]`, `[CrashDiagnosticRecord.kt:formatCrashDiagnosticForDisplay]`, `[CrashDiagnosticRecord.kt:createSyntheticCrashDiagnosticSample]` - 例外メッセージ・ファイル名・絶対パスを参照せず R8 難読化記号を許可文字規則内で保持する構築関数、R8 `retrace` 互換整形関数（`Unknown Source:<line>`）、およびデバッグ確認・テスト用の合成サンプル生成関数。
- `[CrashDiagnosticCodec.kt:CrashDiagnosticCodec]` - 書き込み側はリフレクションと `kotlinx.serialization` を避けた手動 JSON 生成（16 KiB 上限で妥当 JSON 保持）、読み込み側は厳格な許可キー・スキーマ版・識別子・サイズ検証を行い破損/旧形式を `CorruptedOrUnsupported` として返す。
- `[CrashDiagnosticsStore.kt:CrashDiagnosticsStore]`, `[CrashDiagnosticsStore.kt:FileCrashDiagnosticsStore]` - `noBackupFilesDir/crash_diagnostics/` に `enabled.flag` と `latest_crash.json` を隔離保存するストア。クラッシュ時は `ReentrantLock.tryLock()` で非ブロッキング保存を試み、世代番号（`generation`）で無効化・削除・アカウント切替後の古い書込復活を防ぐ。
- `[CrashDiagnosticsUncaughtHandler.kt:CrashDiagnosticsUncaughtHandler]` - 既存の `Thread.UncaughtExceptionHandler` を保持・冪等ラップし、有効時のみ最小記録して必ず既存ハンドラへ委譲する。再入・並行クラッシュ時は `AtomicBoolean` で二重書込を抑止する。
- `[CrashDiagnosticsRuntime.kt:CrashDiagnosticsRuntime]`, `[CrashDiagnosticsRuntime.kt:isRealAccountTransition]` - `HycoHycoApp.onCreate()` で Koin 起動前に初期化する共有ランタイムと、起動時の初回セッション読込では記録を消さず実ログアウト・アカウント切替・再ログイン時のみ破棄するセッション監視。

## Invariants
- 初期状態はオフ。フラグ欠損・破損・読取失敗はすべて無効扱いとする。
- 例外メッセージ・自由文字列・URL・Cookie・ログ・アカウント/端末/動画識別子・履歴・画面名・絶対パスを一切保持・出力しない。
- `noBackupFilesDir` は Android Auto Backup / 端末移行の対象外であり、独自 JSON `BackupManager` にも含めない。
- クラッシュ発生時は通信・DI 解決・コルーチン待機・DB ロックを行わず、書込失敗・容量不足・OOM 時も例外を握りつぶして既存ハンドラへ必ず委譲する。
- アカウント切替・ログアウト時の削除失敗はセッション処理へ波及させない。

## Side Effects
- `noBackupFilesDir/crash_diagnostics/enabled.flag`・`latest_crash.json`（および一時 `.tmp`）の作成・原子的置換・削除を行う。
- `Thread.setDefaultUncaughtExceptionHandler` にラッパーを登録する。

## Verification
- JVM: `CrashDiagnosticCodecTest`, `CrashDiagnosticsStoreAndHandlerTest`, `SettingsCrashDiagnosticsViewModelTest`
