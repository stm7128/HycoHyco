# domain/session

関連する処理と回帰テストは [認証とアカウント切替](../../../../../../../../../../doc/flows/session.md) を参照。

## Overview
アカウントセッション切り替え（ログアウト、別アカウント交代、同一アカウント再ログイン）を横断的に追跡し、未送信 HTTP 操作や遅延応答による別アカウント間汚染を防ぐ純粋 Kotlin セッション境界契約。

## Interface
- `[AccountSessionTracker.kt:SessionRequestGuard]` - 操作開始時点の `userId`・正規化 Cookie・世代番号を保持し、送信前／適用前の一致判定 (`matches`) を提供する不変データクラス。
- `[AccountSessionTracker.kt:SessionMismatchException]` - 期待セッションと現在セッション／世代の不一致により操作を中止した際に送出される `IllegalStateException` サブクラス。
- `[AccountSessionTracker.kt:AccountSessionState]` - 現在のセッション世代 (`generation: Long`) と `UserSession` をまとめた状態モデル。
- `[AccountSessionTracker.kt:AccountSessionTracker]` - `authRepository.userSession` 監視および明示的ログイン／ログアウト遷移通知（`markExplicitSessionTransition()`）により単調増加する世代番号を発行・照合する共有トラッカー。

## Invariants
- 同一 `userId` かつ同一 `formattedCookieHeader` のままニックネーム等だけを更新するプロフィール更新では世代を進めない。
- ログアウト、別アカウント切替、Cookie 更新を伴う再ログイン、および明示的 `markExplicitSessionTransition()` 呼び出しで世代を必ずインクリメントする。
- Android フレームワークおよび他レイヤー（`data` / `ui` / `player`）への依存を持たない。

## Side Effects
- `[AccountSessionTracker.kt:AccountSessionTracker]` は `bindSessionFlow` により注入された `CoroutineScope` 上で 1 度だけ `Flow<UserSession>` を購読し、内部 `MutableStateFlow` を更新する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest --tests "com.github.stm7128.hycohyco.domain.session.AccountSessionRepositoryGuardTest"`
