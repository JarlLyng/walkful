package com.iamjarl.walkful.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** The iOS app's Tests/LongevityZoneTests.swift, case for case. */
class LongevityZoneTest {

    @Test fun testBaseZoneBelow4k() {
        assertEquals(LongevityZone.BASE, LongevityZone.forAverage(2_000))
        assertEquals(0.2, LongevityZone.position(2_000), 0.001)
    }

    @Test fun testBenefitsZone() {
        assertEquals(LongevityZone.BENEFITS, LongevityZone.forAverage(5_000))
    }

    @Test fun testStrongBenefitZone() {
        assertEquals(LongevityZone.STRONG, LongevityZone.forAverage(7_000))
        assertEquals(0.7, LongevityZone.position(7_000), 0.001)
    }

    @Test fun testPlateauZoneCapsPositionAtOne() {
        assertEquals(LongevityZone.PLATEAU, LongevityZone.forAverage(15_000))
        assertEquals(1.0, LongevityZone.position(15_000), 0.001)
    }

    @Test fun testZeroIsBaseZoneAtStart() {
        assertEquals(LongevityZone.BASE, LongevityZone.forAverage(0))
        assertEquals(0.0, LongevityZone.position(0), 0.001)
    }

    @Test fun edgesBelongToTheHigherZone() {
        assertEquals(LongevityZone.BASE, LongevityZone.forAverage(3_999))
        assertEquals(LongevityZone.BENEFITS, LongevityZone.forAverage(4_000))
        assertEquals(LongevityZone.STRONG, LongevityZone.forAverage(9_999))
        assertEquals(LongevityZone.PLATEAU, LongevityZone.forAverage(10_000))
    }
}
