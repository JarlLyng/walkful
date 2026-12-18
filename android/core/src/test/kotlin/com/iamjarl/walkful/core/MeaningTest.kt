package com.iamjarl.walkful.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** The thresholds of Today's meaning line, as in the iOS app's TodayView. */
class MeaningTest {
    @Test fun thresholds() {
        assertEquals(Meaning.BEGIN, Meaning.forSteps(0))
        assertEquals(Meaning.ON_YOUR_WAY, Meaning.forSteps(1))
        assertEquals(Meaning.ON_YOUR_WAY, Meaning.forSteps(4_999))
        assertEquals(Meaning.BENEFITS, Meaning.forSteps(5_000))
        assertEquals(Meaning.BENEFITS, Meaning.forSteps(6_999))
        assertEquals(Meaning.ZONE, Meaning.forSteps(7_000))
        assertEquals(Meaning.ZONE, Meaning.forSteps(25_000))
    }
}
