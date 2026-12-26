package com.th4rv4.zukinav.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SpaceCalcTest {
    @Test fun mileageProof() {
        assertEquals(29.844, SpaceCalc.mileage(767.0, 25.70)!!, 0.001)
    }
    @Test fun rangeProof() {
        assertEquals(330, SpaceCalc.rangeKm(12.0, 29.844, 28.0))
    }
    @Test fun petrolMoney() {
        assertEquals(100.0, SpaceCalc.petrolMoney(29.844, 29.844, 100.0), 0.001)
    }
}
