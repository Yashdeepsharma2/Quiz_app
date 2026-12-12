package com.studypur.quizx.test_engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Per-screen countdown timer.
 *
 * The previous implementation was an `object` (singleton). That meant:
 *
 *   1. Two simultaneously open TakeQuiz screens (deep-link, multi-window,
 *      pop-back-then-reopen) would share one timer state and stomp on each
 *      other.
 *   2. The timer's coroutine outlived its host because the singleton job
 *      reference outlives any composition.
 *   3. Tests couldn't run two timer scenarios in parallel because they all
 *      hit the same global state.
 *
 * Now it's a regular class. Use `remember { TimerManager() }` from a
 * Composable, or inject one per ViewModel. State is contained; cancellation
 * is local; multiple instances coexist safely.
 */
class TimerManager(private val clock: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
    internal fun secondsUntil(deadline: Long): Long = ((deadline - clock() + 999) / 1000).coerceAtLeast(0)
    private var timerJob: Job? = null
    private val _timeRemaining = MutableStateFlow(0L) // seconds
    val timeRemaining: StateFlow<Long> = _timeRemaining

    fun startTimer(durationSeconds: Long, coroutineScope: CoroutineScope, onTimeUp: () -> Unit) {
        timerJob?.cancel()
        _timeRemaining.value = durationSeconds

        val deadline = clock() + durationSeconds * 1000
        timerJob = coroutineScope.launch {
            while (_timeRemaining.value > 0) {
                delay(1000L)
                _timeRemaining.value = secondsUntil(deadline)
            }
            onTimeUp()
        }
    }

    fun setTimeRemaining(seconds: Long) {
        timerJob?.cancel()
        timerJob = null
        _timeRemaining.value = seconds.coerceAtLeast(0L)
    }

    fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }
}
