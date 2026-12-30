package com.iamjarl.walkful.core

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases of the iOS app's FeedbackTests (#182). */
class FeedbackTest {
    private val uri = Feedback.mailUri("1.0", 3, "16")

    @Test fun theMailGoesToSupportWithTheVersionsFilledIn() {
        assertEquals("mailto", URI(uri).scheme)
        // getSchemeSpecificPart decodes the percent escapes.
        assertEquals(
            "support@iamjarl.com?subject=Walkful 1.0 feedback&body=\n\n\n---\nWalkful 1.0 (3)\nAndroid 16\n",
            URI(uri).schemeSpecificPart,
        )
    }

    /** Spaces and line breaks must be percent-encoded, or the mail app drops the body. */
    @Test fun theUriIsFullyEncoded() {
        assertFalse(uri.contains(" "))
        assertFalse(uri.contains("\n"))
        assertFalse(uri.contains("+"))
        assertTrue(uri.startsWith("mailto:support@iamjarl.com?subject=Walkful%201.0%20feedback"))
    }
}
