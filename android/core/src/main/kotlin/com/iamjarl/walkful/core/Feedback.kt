package com.iamjarl.walkful.core

import java.net.URLEncoder

/**
 * The "Send feedback" mail in Settings, as the iOS app's Feedback (#182). Everything filled in here
 * sits in the draft for the person to read; nothing leaves the phone unless they send it.
 */
object Feedback {
    const val ADDRESS = "support@iamjarl.com"

    /** `mailto:` with the subject, and a body that leaves room to write above the versions. */
    fun mailUri(versionName: String, versionCode: Long, androidVersion: String): String {
        val subject = "Walkful $versionName feedback"
        val body = "\n\n\n---\nWalkful $versionName ($versionCode)\nAndroid $androidVersion\n"
        return "mailto:$ADDRESS?subject=${encode(subject)}&body=${encode(body)}"
    }

    // URLEncoder writes a space as +, which a mail app shows as a plus.
    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
}
