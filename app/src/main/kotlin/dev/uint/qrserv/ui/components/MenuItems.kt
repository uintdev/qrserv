package dev.uint.qrserv.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableMenuItemColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.uint.qrserv.ui.theme.subtleContainerColor

@Composable
fun MenuCheckIcon() {
    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(MenuDefaults.LeadingIconSize))
}

@Composable
fun selectableMenuItemColors(): SelectableMenuItemColors {
    val colors = MaterialTheme.colorScheme
    return MenuDefaults.selectableItemColors(
        containerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
        selectedContainerColor = colors.secondaryContainer,
        selectedTextColor = colors.onSecondaryContainer,
        selectedLeadingIconColor = colors.onSecondaryContainer,
        selectedTrailingContentColor = colors.onSecondaryContainer,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MenuGroup(index: Int, count: Int, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenuGroup(
        shapes = MenuDefaults.groupShape(index, count),
        modifier = modifier,
        containerColor = subtleContainerColor(),
        shadowElevation = MenuDefaults.ShadowElevation,
        content = content,
    )
}
