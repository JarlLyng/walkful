package com.iamjarl.walkful

import android.content.Context

/** Store builds have no Pro switch: Pro comes from Play Billing once it is built. See src/debug. */
object DebugPro {
    const val AVAILABLE = false

    fun load(context: Context): Boolean = false

    fun save(context: Context, on: Boolean) = Unit
}
