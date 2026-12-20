package com.iamjarl.walkful.core

import com.iamjarl.walkful.core.IntervalWalk.Cue
import com.iamjarl.walkful.core.IntervalWalk.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases of the iOS IntervalCoachTests, plus the cues the Android service vibrates for. */
class IntervalWalkTest {
    private val t0 = 1_000_000L

    /** Zero-length phases let one tick run the whole catch-up loop, as after a locked phone (#83). */
    @Test
    fun elapsedPhasesAreCaughtUpAndTheWalkFinishes() {
        val walk = IntervalWalk(rounds = 2, easySeconds = 0, briskSeconds = 0).start(t0).tick(t0).walk
        assertTrue(walk.isFinished)
        assertFalse(walk.isRunning)
        assertEquals(0, walk.remaining)
    }

    @Test
    fun catchUpLandsInTheRightPhaseMidWalk() {
        val walk = IntervalWalk(rounds = 2, easySeconds = 0, briskSeconds = 3_600).start(t0).tick(t0).walk
        assertEquals(Phase.BRISK, walk.phase)
        assertEquals(1, walk.currentRound)
        assertFalse(walk.isFinished)
        assertEquals(3_600, walk.remaining)
    }

    @Test
    fun pauseFreezesTheTimeLeftAndTicksDoNothing() {
        val paused = IntervalWalk().start(t0).togglePause(t0 + 10_500)
        assertFalse(paused.isRunning)
        assertEquals(170, paused.remaining)
        assertEquals(paused, paused.tick(t0 + 600_000).walk)
        assertTrue(paused.togglePause(t0 + 600_000).isRunning)
    }

    @Test
    fun resumingCountsFromTheNewEnd() {
        val resumed = IntervalWalk().start(t0).togglePause(t0 + 10_000).togglePause(t0 + 100_000)
        assertEquals(t0 + 100_000 + 170_000, resumed.phaseEnd)
        assertEquals(170, resumed.tick(t0 + 100_000).walk.remaining)
    }

    @Test
    fun stopResetsTheWalk() {
        val walk = IntervalWalk(rounds = 6, easySeconds = 10, briskSeconds = 10).start(t0).stop()
        assertFalse(walk.hasStarted)
        assertFalse(walk.isRunning)
        assertFalse(walk.isFinished)
        assertEquals(6, walk.rounds)
        assertEquals(IntervalWalk.PHASE_SECONDS, walk.easySeconds)
        assertEquals(IntervalWalk.PHASE_SECONDS, walk.briskSeconds)
    }

    @Test
    fun aChangeAsItHappensIsCued() {
        val walk = IntervalWalk(rounds = 2).start(t0)
        val brisk = walk.tick(t0 + 180_000)
        assertEquals(Cue.BRISK, brisk.cue)
        assertEquals(Phase.BRISK, brisk.walk.phase)
        val easy = brisk.walk.tick(t0 + 360_500)
        assertEquals(Cue.EASY, easy.cue)
        assertEquals(2, easy.walk.currentRound)
        assertNull(easy.walk.tick(t0 + 361_000).cue)
    }

    /** On a busy phone a tick can come late; the change is still felt. */
    @Test
    fun aChangeAFewSecondsLateIsStillCued() {
        val step = IntervalWalk(rounds = 2).start(t0).tick(t0 + 180_000 + 6_000)
        assertEquals(Cue.BRISK, step.cue)
        assertEquals(174, step.walk.remaining)
    }

    /** Coming back to the phone after several changes: no burst of stale buzzes, as on iOS. */
    @Test
    fun changesCaughtUpLaterAreNotCued() {
        val step = IntervalWalk(rounds = 4).start(t0).tick(t0 + 400_000)
        assertNull(step.cue)
        assertEquals(Phase.EASY, step.walk.phase)
        assertEquals(2, step.walk.currentRound)
    }

    @Test
    fun theEndOfTheWalkIsAlwaysCued() {
        val step = IntervalWalk(rounds = 2).start(t0).tick(t0 + 3_600_000)
        assertTrue(step.walk.isFinished)
        assertEquals(Cue.FINISHED, step.cue)
    }

    @Test
    fun timeLeftCountsTheRestOfTheWalk() {
        val walk = IntervalWalk(rounds = 4).start(t0)
        assertEquals(4 * 360, walk.secondsLeft)
        assertEquals(3 * 360 + 180, walk.tick(t0 + 180_000).walk.secondsLeft)
        assertEquals(12, walk.briskMinutes)
    }

    @Test
    fun roundsStayInRangeAndAreFixedOnceStarted() {
        assertEquals(IntervalWalk.MAX_ROUNDS, IntervalWalk().withRounds(20).rounds)
        assertEquals(IntervalWalk.MIN_ROUNDS, IntervalWalk().withRounds(0).rounds)
        assertEquals(4, IntervalWalk(rounds = 4).start(t0).withRounds(6).rounds)
    }

    @Test
    fun theTickerWakesWhenTheSecondsChange() {
        val walk = IntervalWalk().start(t0)
        assertEquals(1_000L, walk.millisToNextSecond(t0))
        assertEquals(300L, walk.millisToNextSecond(t0 + 700))
        assertEquals(0L, walk.millisToNextSecond(t0 + 180_000))
    }
}
