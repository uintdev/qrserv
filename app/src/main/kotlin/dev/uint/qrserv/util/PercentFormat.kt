package dev.uint.qrserv.util

import java.text.NumberFormat
import java.util.Locale

/** A whole percentage in the locale's form, e.g. "7%", "%7" or "7 %". */
fun percentFormat(locale: Locale): (Int) -> String {
    val format = NumberFormat.getPercentInstance(locale)
    return { percent -> format.format(percent / 100.0) }
}

fun fileCountLabel(current: Int, total: Int, locale: Locale): String = String.format(locale, "%d/%d", current, total)
