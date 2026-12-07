package dev.uint.qrserv.util

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

class FileSizeFormatterTest {

    @Before
    fun useUsLocale() {
        Locale.setDefault(Locale.US)
    }

    @Test
    fun megabytesAreIsolatedLeftToRight() {
        assertEquals("\u20664.77 MB\u2069", FileSizeFormatter.humanReadable(5_000_000))
    }

    @Test
    fun bytesHaveNoDecimals() {
        assertEquals("\u2066512 B\u2069", FileSizeFormatter.humanReadable(512))
    }

    @Test
    fun zeroIsIsolatedToo() {
        assertEquals("\u20660 B\u2069", FileSizeFormatter.humanReadable(0))
    }

    @Test
    fun usesTheGivenLocalesDecimalSeparator() {
        assertEquals("\u20664,77 MB\u2069", FileSizeFormatter.humanReadable(5_000_000, Locale.GERMANY))
    }

    @Test
    fun bytesUseTheLocalesDigitsLikeLargerSizes() {
        val persian = Locale.forLanguageTag("fa")
        assertEquals("\u2066\u06f5\u06f1\u06f2 B\u2069", FileSizeFormatter.humanReadable(512, persian))
        assertEquals("\u2066\u06f0 B\u2069", FileSizeFormatter.humanReadable(0, persian))
    }

    @Test
    fun theFileCountUsesTheLocalesDigits() {
        assertEquals("3/10", fileCountLabel(3, 10, Locale.US))
        assertEquals("\u06f3/\u06f1\u06f0", fileCountLabel(3, 10, Locale.forLanguageTag("fa")))
    }
}
