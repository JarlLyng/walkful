package com.iamjarl.walkful

/** Store builds have no sample writer: Walkful only reads Health Connect. See src/debug. */
object SampleSteps {
    const val AVAILABLE = false

    fun permissions(health: Health): Set<String> = emptySet()

    suspend fun write(health: Health) = Unit
}
