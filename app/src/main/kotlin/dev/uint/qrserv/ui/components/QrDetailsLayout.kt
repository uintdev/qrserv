package dev.uint.qrserv.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val DetailsCardMaxWidth = 360.dp

private val CaptionGap = 16.dp
private val TightCaptionGap = 8.dp
private val TightGap = 16.dp
private val WidePadding = 16.dp
private val NarrowPadding = 24.dp

/**
 * Places the QR code and its details card stacked, or side by side in wide windows. Everything
 * else is measured first, with its real text, and the QR code takes the space that's left, between
 * [minQrSize] and [maxQrSize], so long translations shrink the QR code instead of pushing content
 * off screen. If [details] doesn't fit beside a full-size QR code, [compactDetails] is used instead
 * when given. The layout only scrolls if nothing fits.
 *
 * [wideEndClearance] keeps wide layouts clear of anything along the end edge, such as the FAB
 * column. Content stays centered on the whole window when it fits clear of that edge on both sides.
 */
@Composable
fun QrDetailsLayout(
    isWideScreen: Boolean,
    wideEndClearance: Dp,
    bottomClearance: Dp,
    gap: Dp,
    qr: @Composable (size: Dp) -> Unit,
    details: @Composable () -> Unit,
    compactDetails: (@Composable () -> Unit)? = null,
    caption: (@Composable () -> Unit)? = null,
    maxQrSize: Dp = 176.dp,
    minQrSize: Dp = 112.dp,
) {
    val scrollState = rememberScrollState()
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportWidth = constraints.maxWidth
        val viewportHeight = constraints.maxHeight
        SubcomposeLayout(modifier = Modifier.verticalScroll(scrollState)) { _ ->
            val padTop = (if (isWideScreen) 8.dp else NarrowPadding).roundToPx()
            val padBottom = (if (isWideScreen) 8.dp else maxOf(NarrowPadding, bottomClearance)).roundToPx()
            val padStart = (if (isWideScreen) WidePadding else NarrowPadding).roundToPx()
            val padEnd = (if (isWideScreen) maxOf(WidePadding, wideEndClearance) else NarrowPadding).roundToPx()
            val availWidth = (viewportWidth - padStart - padEnd).coerceAtLeast(0)
            val availHeight = (viewportHeight - padTop - padBottom).coerceAtLeast(0)
            val maxQr = maxQrSize.roundToPx()
            val minQr = minQrSize.roundToPx()
            val fullGap = gap.roundToPx()
            val tightGap = minOf(fullGap, TightGap.roundToPx())

            val detailsConstraints = Constraints(
                maxWidth = if (isWideScreen) (availWidth - tightGap - minQr).coerceAtLeast(0) else availWidth,
            )
            val regular = subcompose("details", details).first().measure(detailsConstraints)

            val captionMaxWidth = if (isWideScreen) {
                (availWidth - regular.width - tightGap).coerceIn(minOf(minQr, availWidth), maxQr + 104.dp.roundToPx())
            } else {
                minOf(availWidth, maxQr + 48.dp.roundToPx())
            }
            val captionPlaceable = caption?.let { subcompose("caption", it).first().measure(Constraints(maxWidth = captionMaxWidth)) }
            val captionW = captionPlaceable?.width ?: 0

            fun qrFor(d: Placeable, gapPx: Int, captionGapPx: Int): Int {
                val captionH = captionPlaceable?.let { it.height + captionGapPx } ?: 0
                return if (isWideScreen) {
                    val besideWidth = availWidth - d.width - gapPx
                    if (captionW > besideWidth || d.height > availHeight) -1 else minOf(availHeight - captionH, besideWidth)
                } else {
                    availHeight - d.height - gapPx - captionH
                }
            }

            val fullCaptionGap = CaptionGap.roundToPx()
            val tightCaptionGap = TightCaptionGap.roundToPx()
            val detailsPlaceable = if (compactDetails != null && qrFor(regular, fullGap, fullCaptionGap) < maxQr) {
                subcompose("compactDetails", compactDetails).first().measure(detailsConstraints)
            } else {
                regular
            }
            val roomy = qrFor(detailsPlaceable, fullGap, fullCaptionGap) >= maxQr
            val usedGap = if (roomy) fullGap else tightGap
            val captionGap = if (roomy) fullCaptionGap else tightCaptionGap
            val qrPx = qrFor(detailsPlaceable, usedGap, captionGap).coerceIn(minQr, maxQr)

            val qrPlaceable = subcompose("qr") { qr(qrPx.toDp()) }.first().measure(Constraints())

            val captionHeight = captionPlaceable?.let { it.height + captionGap } ?: 0
            val qrColumnWidth = maxOf(qrPlaceable.width, captionW)
            val qrColumnHeight = qrPlaceable.height + captionHeight

            val contentWidth: Int
            val contentHeight: Int
            if (isWideScreen) {
                contentWidth = qrColumnWidth + usedGap + detailsPlaceable.width
                contentHeight = maxOf(qrColumnHeight, detailsPlaceable.height)
            } else {
                contentWidth = maxOf(qrColumnWidth, detailsPlaceable.width)
                contentHeight = qrColumnHeight + usedGap + detailsPlaceable.height
            }

            val layoutHeight = maxOf(viewportHeight, contentHeight + padTop + padBottom)
            val top = padTop + ((layoutHeight - padTop - padBottom - contentHeight) / 2).coerceAtLeast(0)
            val left = if (isWideScreen && contentWidth > viewportWidth - 2 * padEnd) {
                padStart + ((availWidth - contentWidth) / 2).coerceAtLeast(0)
            } else {
                ((viewportWidth - contentWidth) / 2).coerceAtLeast(0)
            }

            layout(viewportWidth, layoutHeight) {
                if (isWideScreen) {
                    val qrTop = top + (contentHeight - qrColumnHeight) / 2
                    val detailsTop = top + (contentHeight - detailsPlaceable.height) / 2
                    qrPlaceable.placeRelative(left + (qrColumnWidth - qrPlaceable.width) / 2, qrTop)
                    captionPlaceable?.placeRelative(left + (qrColumnWidth - captionW) / 2, qrTop + qrPlaceable.height + captionGap)
                    detailsPlaceable.placeRelative(left + qrColumnWidth + usedGap, detailsTop)
                } else {
                    val centerX = viewportWidth / 2
                    qrPlaceable.placeRelative(centerX - qrPlaceable.width / 2, top)
                    captionPlaceable?.placeRelative(centerX - captionW / 2, top + qrPlaceable.height + captionGap)
                    detailsPlaceable.placeRelative(centerX - detailsPlaceable.width / 2, top + qrColumnHeight + usedGap)
                }
            }
        }
    }
}
