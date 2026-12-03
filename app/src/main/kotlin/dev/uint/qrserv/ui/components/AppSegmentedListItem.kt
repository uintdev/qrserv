package dev.uint.qrserv.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.SegmentedListItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import dev.uint.qrserv.ui.theme.leadingRowColors
import dev.uint.qrserv.ui.theme.pressedContainerColor

@Composable
fun AppSegmentedListItem(
    onClick: (() -> Unit)?,
    shapes: ListItemShapes,
    colors: @Composable () -> ListItemColors,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val rowColors = leadingRowColors(colors)
    if (onClick == null) {
        SegmentedListItem(
            shapes = shapes,
            modifier = modifier,
            enabled = enabled,
            leadingContent = leadingContent,
            overlineContent = overlineContent,
            supportingContent = supportingContent,
            trailingContent = trailingContent,
            colors = rowColors,
            content = content,
        )
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressedColors = rowColors.copy(
        containerColor = pressedContainerColor(interactionSource, rowColors.containerColor),
        contentColor = rowColors.contentColor,
    )
    if (selected != null) {
        SegmentedListItem(
            selected = selected,
            onClick = onClick,
            shapes = shapes,
            modifier = modifier,
            enabled = enabled,
            leadingContent = leadingContent,
            overlineContent = overlineContent,
            supportingContent = supportingContent,
            trailingContent = trailingContent,
            colors = pressedColors,
            interactionSource = interactionSource,
            content = content,
        )
        return
    }
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        modifier = modifier,
        enabled = enabled,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        leadingContent = leadingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        trailingContent = trailingContent,
        colors = pressedColors,
        interactionSource = interactionSource,
        content = content,
    )
}
