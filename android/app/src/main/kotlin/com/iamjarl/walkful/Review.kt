package com.iamjarl.walkful

import android.app.Activity
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.CancellationException

/**
 * Google Play's own question about a review, shown over Walkful by Google Play. Google decides
 * whether it appears, and never says whether it did.
 */
object Review {
    /** Asks. False when Google Play couldn't be asked, so another day can try. */
    suspend fun ask(activity: Activity): Boolean = try {
        val manager = ReviewManagerFactory.create(activity)
        manager.launchReview(activity, manager.requestReview())
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // No Google Play, or no connection to it. Nothing about it is logged or sent.
        false
    }
}
