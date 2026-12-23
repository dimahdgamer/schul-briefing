package de.gayjetlag.schule.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NowBarGuideTest {
    private fun offer(samsung: Boolean = true, sdk: Int = 36, updated: Boolean = true, seen: Boolean = false, on: Boolean = false) =
        offerNowBar(samsung, sdk, updated, seen, on)

    @Test
    fun asksOneTimeAfterAnUpdateOnASamsungPhone() {
        assertTrue(offer())
        assertFalse(offer(samsung = false))
        assertFalse(offer(sdk = 35))
        assertFalse(offer(updated = false))
        assertFalse(offer(seen = true))
        assertFalse(offer(on = true))
    }
}
