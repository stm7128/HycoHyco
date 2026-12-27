# data/sync

## Overview
クラウド視聴履歴の起動時同期、WorkManager 定期同期、およびアカウント切替・設定変更時の予約整合を統括するデータ層パッケージ。`di/WatchHistorySyncModule.kt` から `WatchHistoryAutoSyncCoordinator` と `WorkManagerWatchHistorySyncScheduler` がシングルトン結合される。

## Interface
- `[WatchHistoryAutoSyncCoordinator.kt:WatchHistoryAutoSyncCoordinator]` - `WatchHistorySyncSettingsController` 実装。起動時同期（`triggerOnAppLaunch()`）、セッション変化時の旧世代キャンセル・定期同期予約整合、および設定変更・再予約（`updateSettingsAndReschedule(accountId, interval, wifiOnly)`）を担う。
- `[WatchHistorySyncWorker.kt:WatchHistorySyncWorker]` - バックグラウンド定期同期を実行する `CoroutineWorker`。`MAX_PERIODIC_ATTEMPTS = 3`、`retryOrFinish(runAttemptCount)`、`decidePeriodicWorkResult(summary, runAttemptCount)` を提供する。
- `[WorkManagerWatchHistorySyncScheduler.kt:WorkManagerWatchHistorySyncScheduler]` - `WatchHistorySyncScheduler` 実装。`UNIQUE_WORK_NAME = "hyco_watch_history_periodic_sync"`、`KEY_ACCOUNT_ID = "account_id"` を用いて `schedulePeriodic` / `cancelPeriodic` を提供する。

## Invariants
- `[WatchHistoryAutoSyncCoordinator.kt:WatchHistoryAutoSyncCoordinator.triggerOnAppLaunch]` - `launchSyncTriggered.compareAndSet(false, true)` によりプロセス内で 1 回だけ起動時同期を確認し、ログイン済み・`WatchHistorySyncInterval.ON_LAUNCH`・`WatchHistoryAutoSyncPolicy.isWifiSatisfied` をすべて満たす場合のみ `SyncWatchHistoryUseCase.execute(WatchHistorySyncTrigger.ON_LAUNCH, expectedSession = guard)` を呼ぶ。
- `[WatchHistoryAutoSyncCoordinator.kt:WatchHistoryAutoSyncCoordinator]` - `observeSessionForScheduleSync` と `updateSettingsAndReschedule` は `scheduleMutex` で直列化し、アカウント切替時は旧世代の同期を `syncRepository.cancelSessionSync(oldGeneration)` で停止してから現在アカウントと再照合する。`CancellationException` は再送出する。
- `[WatchHistorySyncWorker.kt:WatchHistorySyncWorker.doWork]` - `inputData` の `KEY_ACCOUNT_ID`（`> 0L`）、`authRepository.userSession.first()`、`sessionTracker.state`（5,000 ms タイムアウト）、および `WatchHistoryAutoSyncPolicy.resolvePeriodicHours` を再照合し、別アカウントや設定無効時は `cancelPeriodic()` を呼ばず `Result.success()` で終了する。
- `[WatchHistorySyncWorker.kt:WatchHistorySyncWorker.decidePeriodicWorkResult]` - `SUCCESS` / `CANCELLED` / `PARTIAL` は `Result.success()`、再ログイン要求・`AUTH_REQUIRED` は `Result.failure()`、`WIFI_REQUIRED` / `TRANSIENT_ERROR` / `RATE_LIMITED` / `null` は `MAX_PERIODIC_ATTEMPTS` 未満なら `Result.retry()`（上限到達時は `Result.success()`）を返す。
- `[WorkManagerWatchHistorySyncScheduler.kt:WorkManagerWatchHistorySyncScheduler.schedulePeriodic]` - `WorkManager` の `inputData` には非秘密の `accountId` のみを格納し、Cookie や履歴内容は保存しない。`accountId <= 0L` または `resolvePeriodicHours == null` の場合は `cancelPeriodic()` を実行する。

## Side Effects
- `[WorkManagerWatchHistorySyncScheduler.kt:WorkManagerWatchHistorySyncScheduler]` - `WorkManager.getInstance(context)` に対して定期ジョブを `ExistingPeriodicWorkPolicy.UPDATE` で登録またはキャンセルする（`wifiOnly` 時は `NetworkType.UNMETERED`、それ以外は `NetworkType.CONNECTED`）。
- `[WatchHistoryAutoSyncCoordinator.kt:WatchHistoryAutoSyncCoordinator]` - 注入された `scope` 上で `sessionTracker.state` を継続購読し、`syncRepository.cancelSessionSync` / `cancelAutoSync` / `updateSyncSettings` および `syncUseCase.execute` を呼び出す。
- `[WatchHistorySyncWorker.kt:WatchHistorySyncWorker.doWork]` - `GlobalContext.getOrNull()` から Koin 依存を取得し、`NetworkHelper.isWifiConnected` の参照および `syncUseCase.execute(WatchHistorySyncTrigger.PERIODIC, expectedSession = guard)` を実行する。失敗時は `safeLogW` でログ出力する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest --tests "com.github.stm7128.hycohyco.data.sync.WatchHistoryAutoSyncCoordinatorTest"`
- Run: `./gradlew :app:assembleDebug`
