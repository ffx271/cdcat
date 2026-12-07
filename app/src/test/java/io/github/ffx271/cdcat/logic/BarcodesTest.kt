package io.github.ffx271.cdcat.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BarcodesTest {

    @Test
    fun ean13IsKeptAsIs() {
        assertEquals("5012345678900", Barcodes.canonical("5012345678900"))
    }

    @Test
    fun upcAIsPaddedToThirteenDigits() {
        assertEquals("0036000291452", Barcodes.canonical("036000291452"))
    }

    @Test
    fun badChecksumIsRejected() {
        assertNull(Barcodes.canonical("5012345678901"))
        assertNull(Barcodes.canonical("12345"))
    }

    @Test
    fun variantsIncludeTwelveDigitForm() {
        assertEquals(listOf("0036000291452", "036000291452"), Barcodes.variants("0036000291452"))
        assertEquals(listOf("5012345678900"), Barcodes.variants("5012345678900"))
    }

    @Test
    fun sameIgnoresLeadingZeros() {
        assertTrue(Barcodes.same("036000291452", "0036000291452"))
        assertFalse(Barcodes.same("036000291452", "5012345678900"))
        assertFalse(Barcodes.same(null, "5012345678900"))
    }
}
