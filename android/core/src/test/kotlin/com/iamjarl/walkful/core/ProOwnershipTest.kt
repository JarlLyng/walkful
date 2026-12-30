package com.iamjarl.walkful.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProOwnershipTest {
    private val pro = "pro"

    private fun seen(
        products: List<String> = listOf(pro),
        purchased: Boolean = true,
        pending: Boolean = false,
        acknowledged: Boolean = true,
        token: String = "t",
    ) = ProOwnership.Seen(products, purchased, pending, acknowledged, token)

    private fun read(vararg purchases: ProOwnership.Seen) = ProOwnership.read(purchases.toList(), pro)

    @Test fun noPurchasesOwnNothing() {
        assertEquals(ProOwnership.Answer(owns = false, pending = false, toAcknowledge = emptyList()), read())
    }

    @Test fun aPaidPurchaseOpensPro() {
        val answer = read(seen())
        assertTrue(answer.owns)
        assertTrue(answer.toAcknowledge.isEmpty())
    }

    @Test fun aNewPurchaseIsAcknowledged() {
        val answer = read(seen(acknowledged = false, token = "new"))
        assertTrue(answer.owns)
        assertEquals(listOf("new"), answer.toAcknowledge)
    }

    @Test fun aPendingPurchaseOpensNothingAndIsNotAcknowledged() {
        val answer = read(seen(purchased = false, pending = true, acknowledged = false))
        assertFalse(answer.owns)
        assertTrue(answer.pending)
        assertTrue(answer.toAcknowledge.isEmpty())
    }

    @Test fun aPaidPurchaseCountsOverAPendingOne() {
        val answer = read(seen(purchased = false, pending = true, acknowledged = false), seen())
        assertTrue(answer.owns)
        assertFalse(answer.pending)
    }

    @Test fun anotherProductOpensNothing() {
        val answer = read(seen(products = listOf("something.else"), acknowledged = false))
        assertFalse(answer.owns)
        assertTrue(answer.toAcknowledge.isEmpty())
    }

    @Test fun anUnknownStateOpensNothing() {
        assertFalse(read(seen(purchased = false)).owns)
    }
}
