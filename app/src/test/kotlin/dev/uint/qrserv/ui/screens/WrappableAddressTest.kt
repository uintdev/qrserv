package dev.uint.qrserv.ui.screens

import dev.uint.qrserv.ui.components.WrapHint
import dev.uint.qrserv.ui.components.packLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WrappableAddressTest {

    private fun hinted(vararg parts: String) = parts.joinToString(WrapHint)

    private fun lines(address: String, maxChars: Int, maxLines: Int = 2) =
        packLines(wrappableHostWithPort(address).split(WrapHint), maxLines) { it.length <= maxChars }

    @Test
    fun ipv4MayBreakAfterEachDotAndBeforeThePort() {
        assertEquals(hinted("192.", "168.", "2.", "143", ":37969"), wrappableHostWithPort("192.168.2.143:37969"))
    }

    @Test
    fun ipv6MayBreakAfterEachColonAndBeforeThePort() {
        assertEquals(hinted("[fe80:", ":", "1]", ":8080"), wrappableHostWithPort("[fe80::1]:8080"))
    }

    @Test
    fun anAddressWithoutAPortIsLeftAlone() {
        assertEquals("localhost", wrappableHostWithPort("localhost"))
        assertEquals(":8080", wrappableHostWithPort(":8080"))
    }

    @Test
    fun thePortMovesToTheSecondLineWhenTheHostFits() {
        assertEquals(listOf("192.168.2.143", ":37969"), lines("192.168.2.143:37969", maxChars = 13))
    }

    @Test
    fun aHostTooLongForOneLineBreaksAfterADot() {
        assertEquals(listOf("192.168.2.", "143:37969"), lines("192.168.2.143:37969", maxChars = 11))
    }

    @Test
    fun anAddressNeedingMoreLinesIsNotPacked() {
        assertNull(lines("192.168.2.143:37969", maxChars = 6))
    }

    @Test
    fun aPartWiderThanALineIsNotPacked() {
        assertNull(lines("192.168.2.143:37969", maxChars = 4, maxLines = 5))
    }

    @Test
    fun packingFillsEachLineBeforeStartingTheNext() {
        assertEquals(listOf("ab", "cd", "e"), packLines(listOf("a", "b", "c", "d", "e"), maxLines = 3) { it.length <= 2 })
        assertEquals(listOf("abc"), packLines(listOf("a", "b", "c"), maxLines = 1) { it.length <= 3 })
    }
}
