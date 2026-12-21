package com.github.stm7128.hycohyco.data.diagnostics

import com.github.stm7128.hycohyco.domain.session.AccountSessionState
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * [AccountSessionTracker] を監視し、起動時の初回読込を維持しつつ
 * 実ログアウト・アカウント切替・明示的再ログイン時のみコールバックを実行する。
 */
internal class CrashDiagnosticsSessionObserver(
    private val scope: CoroutineScope,
    private val onRealAccountTransition: () -> Unit,
) {
    private val observerLock = Any()
    private var observerJob: Job? = null
    private var observedTracker: AccountSessionTracker? = null

    fun start(tracker: AccountSessionTracker) {
        synchronized(observerLock) {
            if (observerJob?.isActive == true && observedTracker === tracker) return
            observerJob?.cancel()
            observedTracker = tracker
            observerJob = scope.launch {
                var initialized = false
                var lastSession: AccountSessionState? = null
                var lastExplicitCount = 0L

                combine(tracker.state, tracker.explicitTransitionCount) { s, c -> s to c }
                    .collect { (sessionState, explicitCount) ->
                        if (!initialized) {
                            initialized = true
                            lastSession = sessionState
                            lastExplicitCount = explicitCount
                            return@collect
                        }
                        val shouldClear = isRealAccountTransition(
                            previous = lastSession,
                            next = sessionState,
                            previousExplicitCount = lastExplicitCount,
                            nextExplicitCount = explicitCount,
                        )
                        lastSession = sessionState
                        lastExplicitCount = explicitCount
                        if (shouldClear) {
                            onRealAccountTransition()
                        }
                    }
            }
        }
    }
}
