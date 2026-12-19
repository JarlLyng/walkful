package com.iamjarl.walkful

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Whether Walkful Pro is unlocked, which Insights and the coach need. Pro is a one-time product
 * through Play Billing, which comes in its own milestone (#234). Until then a store build is never
 * Pro, and a debug build has a switch (src/debug/DebugPro.kt) to see both sides.
 */
object ProStatus {
    var isPro by mutableStateOf(false)
        private set

    fun load(context: Context) {
        isPro = DebugPro.load(context)
    }

    /** Debug builds only: flip Pro to check the locked and unlocked Insights. */
    fun setForDebug(context: Context, on: Boolean) {
        if (!DebugPro.AVAILABLE) return
        DebugPro.save(context, on)
        isPro = on
    }
}
