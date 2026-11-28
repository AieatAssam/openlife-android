package org.openlife.app.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * P1-21-R3: the certificate source is chosen by API level. `signingInfo` exists
 * from API 28; API 26-27 must read the legacy `signatures` array.
 */
class SigningPathTest {
    @Test
    fun apiTwentySixAndTwentySevenReadLegacySignatures() {
        assertEquals(SigningPath.LEGACY_SIGNATURES, signingPathFor(26))
        assertEquals(SigningPath.LEGACY_SIGNATURES, signingPathFor(27))
    }

    @Test
    fun apiTwentyEightAndLaterReadSigningInfo() {
        assertEquals(SigningPath.SIGNING_INFO, signingPathFor(28))
        assertEquals(SigningPath.SIGNING_INFO, signingPathFor(29))
        assertEquals(SigningPath.SIGNING_INFO, signingPathFor(30))
        assertEquals(SigningPath.SIGNING_INFO, signingPathFor(36))
    }
}
