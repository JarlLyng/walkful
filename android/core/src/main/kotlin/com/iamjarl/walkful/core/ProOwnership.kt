package com.iamjarl.walkful.core

/**
 * What Google Play's purchases mean for Walkful Pro, apart from the billing library so it can be
 * tested. The counterpart of the entitlement check in iOS's Store.swift.
 */
object ProOwnership {
    /** One purchase as Google Play reports it. */
    data class Seen(
        val products: List<String>,
        val purchased: Boolean,
        val pending: Boolean,
        val acknowledged: Boolean,
        val token: String,
    )

    data class Answer(val owns: Boolean, val pending: Boolean, val toAcknowledge: List<String>)

    /**
     * Pro is owned when a purchase that includes it is paid. A pending one (cash at a shop, a parent
     * who has to approve) opens nothing yet. A paid one must be acknowledged, or Google Play refunds
     * it after three days.
     */
    fun read(purchases: List<Seen>, productId: String): Answer {
        val pro = purchases.filter { productId in it.products }
        val paid = pro.filter { it.purchased }
        return Answer(
            owns = paid.isNotEmpty(),
            pending = paid.isEmpty() && pro.any { it.pending },
            toAcknowledge = paid.filter { !it.acknowledged }.map { it.token },
        )
    }
}
