package com.iamjarl.walkful

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * Whether Walkful Pro is unlocked, which Insights, the coach, the export and the share card's year
 * need. Google Play knows who owns Pro (StoreModel.kt). Its last answer is kept on the phone, so Pro
 * is open at once and without a connection. The file is outside the backup: a new phone asks Google
 * Play itself. A debug build also has a switch (src/debug/DebugPro.kt), to see both sides.
 */
object ProStatus {
    private const val FILE = "store"
    private const val KEY_OWNED = "ownsPro"

    var isPro by mutableStateOf(false)
        private set

    fun load(context: Context) {
        isPro = owned(context) || DebugPro.load(context)
    }

    /** What Google Play says now, a refund included. */
    fun setOwned(context: Context, owned: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putBoolean(KEY_OWNED, owned) }
        load(context)
    }

    /** Debug builds only: flip Pro to check the locked and unlocked sides. */
    fun setForDebug(context: Context, on: Boolean) {
        if (!DebugPro.AVAILABLE) return
        DebugPro.save(context, on)
        load(context)
    }

    private fun owned(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_OWNED, false)
}
