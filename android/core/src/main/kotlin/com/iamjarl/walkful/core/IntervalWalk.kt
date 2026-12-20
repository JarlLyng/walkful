package com.iamjarl.walkful.core

/**
 * A guided interval walk, as the iOS IntervalCoach: easy and brisk phases in turn for a number of
 * rounds. Nothing is written to Health Connect.
 *
 * Immutable: each call returns the next state. The caller passes the time in, as milliseconds on a
 * clock that keeps running while the phone sleeps (SystemClock.elapsedRealtime on Android). The
 * time left is always worked out from the end of the current phase, so phases that ended while
 * nothing ticked are caught up on the next tick, as on iOS (#83).
 */
data class IntervalWalk(
    val rounds: Int = DEFAULT_ROUNDS,
    val easySeconds: Int = PHASE_SECONDS,
    val briskSeconds: Int = PHASE_SECONDS,
    val hasStarted: Boolean = false,
    val isRunning: Boolean = false,
    val isFinished: Boolean = false,
    val currentRound: Int = 1,
    val phase: Phase = Phase.EASY,
    /** Whole seconds left of the current phase, rounded up. Frozen while paused. */
    val remaining: Int = 0,
    /** When the current phase ends, on the caller's clock. Null while paused or stopped. */
    val phaseEnd: Long? = null,
) {
    enum class Phase { EASY, BRISK }

    /** A change of pace to feel. Given when it has just happened, not when caught up much later. */
    enum class Cue { BRISK, EASY, FINISHED }

    data class Step(val walk: IntervalWalk, val cue: Cue?)

    val phaseTotal: Int get() = if (phase == Phase.BRISK) briskSeconds else easySeconds

    val phaseProgress: Double
        get() = if (phaseTotal > 0) (phaseTotal - remaining).toDouble() / phaseTotal else 0.0

    val briskMinutes: Int get() = rounds * briskSeconds / 60

    /** Seconds left of the whole walk, from this phase's [remaining]. */
    val secondsLeft: Int
        get() {
            if (!hasStarted || isFinished) return 0
            val restOfRound = if (phase == Phase.EASY) briskSeconds else 0
            return remaining + restOfRound + (rounds - currentRound) * (easySeconds + briskSeconds)
        }

    fun withRounds(count: Int): IntervalWalk =
        if (hasStarted) this else copy(rounds = count.coerceIn(MIN_ROUNDS, MAX_ROUNDS))

    fun start(now: Long): IntervalWalk = copy(
        hasStarted = true,
        isRunning = true,
        isFinished = false,
        currentRound = 1,
        phase = Phase.EASY,
        remaining = easySeconds,
        phaseEnd = now + easySeconds * 1_000L,
    )

    fun togglePause(now: Long): IntervalWalk = when {
        !hasStarted || isFinished -> this
        isRunning -> copy(remaining = remainingAt(now), phaseEnd = null, isRunning = false)
        else -> copy(phaseEnd = now + remaining * 1_000L, isRunning = true)
    }

    /** Back to the plan, with the same number of rounds. The phases are back to their full length. */
    fun stop(): IntervalWalk = IntervalWalk(rounds = rounds)

    /**
     * Brings the walk up to [now]: advances every phase that has ended and updates [remaining].
     * The cue is for the latest change, if it is under [LIVE_MS] old; the end of the walk is always
     * cued. One tick gives one cue at most, so catching up never buzzes several times.
     */
    fun tick(now: Long): Step {
        if (!isRunning || isFinished) return Step(this, null)
        var walk = this
        var cue: Cue? = null
        while (!walk.isFinished) {
            val end = walk.phaseEnd ?: break
            if (end > now) break
            val live = now - end < LIVE_MS
            val (next, change) = walk.advance(end)
            walk = next
            if (live || change == Cue.FINISHED) cue = change
        }
        if (!walk.isFinished) walk = walk.copy(remaining = walk.remainingAt(now))
        return Step(walk, cue)
    }

    /** Milliseconds until [remaining] next changes, for a ticker that wakes only when needed. */
    fun millisToNextSecond(now: Long): Long {
        val end = phaseEnd ?: return 1_000L
        val left = end - now
        if (left <= 0) return 0
        val part = left % 1_000L
        return if (part == 0L) 1_000L else part
    }

    private fun remainingAt(now: Long): Int {
        val end = phaseEnd ?: return remaining
        val left = end - now
        return if (left <= 0) 0 else ((left + 999) / 1_000).toInt()
    }

    private fun advance(end: Long): Pair<IntervalWalk, Cue> = when (phase) {
        Phase.EASY -> copy(
            phase = Phase.BRISK,
            remaining = briskSeconds,
            phaseEnd = end + briskSeconds * 1_000L,
        ) to Cue.BRISK
        Phase.BRISK -> if (currentRound >= rounds) {
            copy(isRunning = false, isFinished = true, remaining = 0, phaseEnd = null) to Cue.FINISHED
        } else {
            copy(
                currentRound = currentRound + 1,
                phase = Phase.EASY,
                remaining = easySeconds,
                phaseEnd = end + easySeconds * 1_000L,
            ) to Cue.EASY
        }
    }

    companion object {
        const val MIN_ROUNDS = 2
        const val MAX_ROUNDS = 8
        const val DEFAULT_ROUNDS = 4
        const val PHASE_SECONDS = 180

        /**
         * A change this recent is felt; older ones are caught up quietly. iOS allows two seconds,
         * because its scheduled notifications give the cue on time anyway. Here the vibration is
         * the only cue, so a tick a few seconds late, on a busy phone, still gives it.
         */
        const val LIVE_MS = 10_000L
    }
}
