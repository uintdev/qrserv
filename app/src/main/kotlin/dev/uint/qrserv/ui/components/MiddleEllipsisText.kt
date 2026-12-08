package dev.uint.qrserv.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import java.text.BreakIterator

/**
 * Truncates [text] in the middle ("start…end"), keeping the longest candidate that fits
 * [maxWidthPx], found by binary search.
 */
fun middleEllipsis(text: String, maxWidthPx: Int, widthOf: (String) -> Int): String {
    if (widthOf(text) <= maxWidthPx) return text

    val boundaries = graphemeBoundaries(text)
    val clusterCount = if (boundaries != null) boundaries.size - 1 else text.length

    // Counts grapheme clusters, so cuts land on a boundary.
    fun offsetOf(cluster: Int): Int = boundaries?.get(cluster) ?: cluster

    fun candidate(keep: Int): String {
        if (keep <= 1) return "…"
        val prefixClusters = (keep + 1) / 2
        val suffixClusters = keep - prefixClusters
        var prefixEnd = offsetOf(prefixClusters)
        var suffixStart = offsetOf(clusterCount - suffixClusters)
        // Older ICU versions can split ZWJ sequences, so drop dangling joiners and stranded marks.
        while (prefixEnd > 0 && text[prefixEnd - 1] == '\u200D') prefixEnd--
        while (suffixStart < text.length && text[suffixStart].isStrandedMark()) suffixStart++
        return text.substring(0, prefixEnd) + "…" + text.substring(suffixStart)
    }

    var low = 0
    var high = clusterCount
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (widthOf(candidate(mid)) <= maxWidthPx) low = mid else high = mid - 1
    }
    return candidate(low)
}

/** A joiner, or a mark that attaches to the character before it. */
private fun Char.isStrandedMark(): Boolean = this == '\u200D' || when (Character.getType(this)) {
    Character.NON_SPACING_MARK.toInt(),
    Character.COMBINING_SPACING_MARK.toInt(),
    Character.ENCLOSING_MARK.toInt(),
    -> true
    else -> false
}

/** Creating a BreakIterator is costly and it isn't thread-safe, so one per thread. */
private val graphemeIterator = object : ThreadLocal<BreakIterator>() {
    override fun initialValue(): BreakIterator = BreakIterator.getCharacterInstance()
}

/**
 * Every grapheme-cluster boundary in [text], from 0 through its length, or null when every char is
 * its own cluster.
 */
private fun graphemeBoundaries(text: String): IntArray? {
    // Nothing below U+0300 combines, except CR LF.
    if (text.all { it.code < 0x0300 && it != '\r' }) return null

    val iterator = graphemeIterator.get() ?: BreakIterator.getCharacterInstance()
    iterator.setText(text)
    val boundaries = mutableListOf(0)
    while (true) {
        val next = iterator.next()
        if (next == BreakIterator.DONE) break
        boundaries.add(next)
    }
    return boundaries.toIntArray()
}

/** Like [middleEllipsis], but only shortens the base name, keeping the extension whole. */
fun middleEllipsisFilename(name: String, maxWidthPx: Int, widthOf: (String) -> Int): String {
    val dotIndex = name.lastIndexOf('.')
    // No extension, or a dotfile like ".gitignore".
    if (dotIndex <= 0) return middleEllipsis(name, maxWidthPx, widthOf)

    val base = name.substring(0, dotIndex)
    val extension = name.substring(dotIndex)
    val availableForBase = maxWidthPx - widthOf(extension)
    if (availableForBase <= 0) return middleEllipsis(name, maxWidthPx, widthOf)

    return middleEllipsis(base, availableForBase, widthOf) + extension
}

/** A zero-width space: where [MiddleEllipsisText] may break a line it wraps. */
const val WrapHint = "\u200B"

/** Fills each line with as many [parts] as [fits], or null if that takes more than [maxLines]. */
internal fun packLines(parts: List<String>, maxLines: Int, fits: (String) -> Boolean): List<String>? {
    val lines = mutableListOf<String>()
    for (part in parts) {
        val joined = lines.lastOrNull()?.plus(part)
        when {
            joined != null && fits(joined) -> lines[lines.lastIndex] = joined
            fits(part) -> lines += part
            else -> return null
        }
        if (lines.size > maxLines) return null
    }
    return lines
}

/** Correction rounds allowed before the text is shown regardless, so it can never stay hidden. */
private const val MaxOverflowCorrections = 6

@Composable
fun MiddleEllipsisText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign = TextAlign.Center,
    wrapLines: Int = 1,
    keepExtension: Boolean = true,
) {
    val textMeasurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.merge(TextStyle(fontSize = fontSize))

    // From onSizeChanged: incoming constraints don't match the real width inside some parents.
    var maxWidthPx by remember { mutableIntStateOf(0) }

    val wrapped = remember(text, maxWidthPx, style, textMeasurer, wrapLines) {
        fun lineWidth(line: String) = textMeasurer.measure(AnnotatedString(line), style = style, maxLines = 1, softWrap = false).size.width
        when {
            wrapLines <= 1 || maxWidthPx <= 0 || lineWidth(text) <= maxWidthPx -> null
            WrapHint in text -> packLines(text.split(WrapHint), wrapLines) { lineWidth(it) <= maxWidthPx }?.joinToString("\n")
            else -> text.takeUnless {
                textMeasurer.measure(
                    AnnotatedString(text),
                    style = style,
                    maxLines = wrapLines,
                    constraints = Constraints(maxWidth = maxWidthPx),
                ).hasVisualOverflow
            }
        }
    }
    if (wrapped != null) {
        Text(
            text = wrapped,
            style = style,
            maxLines = wrapLines,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
            modifier = modifier
                .fillMaxWidth()
                .onSizeChanged { maxWidthPx = it.width }
                .clearAndSetSemantics { this.text = AnnotatedString(text.replace(WrapHint, "")) },
        )
        return
    }
    // TextMeasurer doesn't always agree with the real layout, so overflow shrinks the budget.
    var overflowCorrectionPx by remember(text, maxWidthPx, textMeasurer) { mutableIntStateOf(0) }
    var corrections by remember(text, maxWidthPx, textMeasurer) { mutableIntStateOf(0) }
    var gaveUp by remember(text, maxWidthPx, textMeasurer) { mutableStateOf(false) }
    // Hidden until the string settles, so it doesn't visibly re-truncate.
    var layoutFits by remember(text) { mutableStateOf(false) }

    val plainText = text.replace(WrapHint, "")

    fun fitted(correctionPx: Int): String {
        val budget = maxWidthPx - correctionPx
        if (budget <= 0) return plainText
        val widthOf = { candidate: String ->
            textMeasurer.measure(AnnotatedString(candidate), style = style, maxLines = 1, softWrap = false).size.width
        }
        return if (keepExtension) middleEllipsisFilename(plainText, budget, widthOf) else middleEllipsis(plainText, budget, widthOf)
    }

    val displayText = remember(text, maxWidthPx, overflowCorrectionPx, style, textMeasurer, keepExtension) { fitted(overflowCorrectionPx) }
    Text(
        text = displayText,
        style = style,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        textAlign = textAlign,
        onTextLayout = { result ->
            layoutFits = !result.didOverflowWidth
            if (maxWidthPx > 0 && result.didOverflowWidth && !gaveUp) {
                // A little clipping beats a name that never appears.
                if (corrections >= MaxOverflowCorrections) {
                    gaveUp = true
                } else {
                    // Shrinks by the actual overflow; the extra term guarantees progress.
                    val overflowPx = if (result.lineCount > 0) {
                        (result.getLineRight(0) - maxWidthPx).toInt().coerceAtLeast(0)
                    } else {
                        0
                    }
                    var correctionPx = overflowCorrectionPx
                    var rounds = corrections
                    do {
                        correctionPx += overflowPx + 1 + rounds
                        rounds++
                    } while (rounds < MaxOverflowCorrections && fitted(correctionPx) == displayText)
                    if (fitted(correctionPx) == displayText) gaveUp = true
                    overflowCorrectionPx = correctionPx
                    corrections = rounds
                }
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (maxWidthPx > 0 && (layoutFits || gaveUp)) 1f else 0f }
            .onSizeChanged { maxWidthPx = it.width }
            .clearAndSetSemantics { this.text = AnnotatedString(text.replace(WrapHint, "")) },
    )
}
