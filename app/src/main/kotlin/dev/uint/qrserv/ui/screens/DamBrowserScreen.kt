package dev.uint.qrserv.ui.screens

import android.os.Build
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupMenuState
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ripple
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import android.widget.Toast
import dev.uint.qrserv.R
import dev.uint.qrserv.files.FileRepository
import dev.uint.qrserv.ui.components.MenuGroup
import dev.uint.qrserv.ui.components.PageLoadingIndicator
import dev.uint.qrserv.ui.components.AppSegmentedListItem
import dev.uint.qrserv.ui.components.BackNavigationIcon
import dev.uint.qrserv.ui.components.MenuCheckIcon
import dev.uint.qrserv.ui.components.MiddleEllipsisText
import dev.uint.qrserv.ui.components.StatusCard
import dev.uint.qrserv.ui.components.TonalIconButton
import dev.uint.qrserv.ui.components.rememberAppHaptics
import dev.uint.qrserv.ui.components.selectableMenuItemColors
import dev.uint.qrserv.ui.theme.reducedBottomInsetContentWindowInsets
import dev.uint.qrserv.ui.theme.subtleContainerColor
import dev.uint.qrserv.ui.theme.transparentTopAppBarColors
import dev.uint.qrserv.util.FileSizeFormatter
import dev.uint.qrserv.util.iconForFileName
import dev.uint.qrserv.viewmodel.QRServViewModel
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DamSortField(val labelRes: Int) {
    NAME(R.string.dam_browser_sort_name),
    SIZE(R.string.dam_browser_sort_size),
    TYPE(R.string.dam_browser_sort_type),
    CREATED(R.string.dam_browser_sort_created),
    MODIFIED(R.string.dam_browser_sort_modified),
}

private enum class DamSortOrder { ASCENDING, DESCENDING }

private class DamEntry(val file: File) {
    val name: String = file.name

    // Sort keys, made once here (off the main thread) rather than on every comparison.
    val nameKey: String = name.lowercase()
    val extensionKey: String = file.extension.lowercase()

    val isDirectory: Boolean
    val length: Long
    val lastModified: Long

    /** st_ctime: Android has no real creation time, and this is the closest stand-in. */
    val createdMillis: Long

    init {
        // One stat rather than a FUSE round trip per File getter.
        val stat = try {
            Os.stat(file.absolutePath)
        } catch (_: ErrnoException) {
            null
        }
        if (stat != null) {
            isDirectory = OsConstants.S_ISDIR(stat.st_mode)
            length = stat.st_size
            // Millisecond precision where available, as File.lastModified() gives.
            lastModified = if (Build.VERSION.SDK_INT >= 27) {
                stat.st_mtim.tv_sec * 1000L + stat.st_mtim.tv_nsec / 1_000_000
            } else {
                stat.st_mtime * 1000L
            }
            createdMillis = stat.st_ctime * 1000L
        } else {
            isDirectory = file.isDirectory
            length = file.length()
            lastModified = file.lastModified()
            createdMillis = lastModified
        }
    }
}

/** Null when there's no modified time, rather than 1970-01-01. */
private fun formattedModifiedDate(modified: Long): String? {
    if (modified <= 0L) return null
    val date = Instant.ofEpochMilli(modified).atZone(ZoneId.systemDefault()).toLocalDate()
    return date.format(DateTimeFormatter.ISO_LOCAL_DATE)
}

/** Folders always come first; the sort applies within folders and within files. */
private fun sortedDamEntries(entries: List<DamEntry>, sortField: DamSortField, sortOrder: DamSortOrder): List<DamEntry> {
    val fieldComparator: Comparator<DamEntry> = when (sortField) {
        DamSortField.NAME -> compareBy { it.nameKey }
        DamSortField.SIZE -> compareBy { it.length }
        DamSortField.TYPE -> compareBy { it.extensionKey }
        DamSortField.CREATED -> compareBy { it.createdMillis }
        DamSortField.MODIFIED -> compareBy { it.lastModified }
    }
    val orderedFieldComparator = if (sortOrder == DamSortOrder.DESCENDING) fieldComparator.reversed() else fieldComparator
    return entries.sortedWith(compareBy<DamEntry> { !it.isDirectory }.then(orderedFieldComparator))
}

@Composable
private fun DamSearchField(
    expanded: Boolean,
    alpha: State<Float>,
    state: TextFieldState,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var wasExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (expanded) {
            wasExpanded = true
            focusRequester.requestFocus()
            keyboardController?.show()
        } else if (wasExpanded) {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }
    Row(
        modifier = modifier
            .height(SearchPillHeight)
            .graphicsLayer { this.alpha = alpha.value.coerceIn(0f, 1f) }
            .clip(CircleShape)
            .background(subtleContainerColor())
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.weight(1f)) {
            if (state.text.isEmpty()) {
                Text(
                    stringResource(R.string.dam_browser_search_placeholder),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
            }
            BasicTextField(
                state = state,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            )
        }
        if (state.text.isNotEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(SearchPillHeight)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = null,
                        indication = ripple(focusRingShape = CircleShape),
                        role = Role.Button,
                    ) { state.clearText() },
            ) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.dam_browser_search_clear),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

@Composable
private fun DamSearchToggle(expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (expanded) R.string.dam_browser_search_close else R.string.dam_browser_search_placeholder)
    val interactionSource = remember { MutableInteractionSource() }
    ButtonGroup(
        overflowIndicator = {},
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        customItem(
            buttonGroupContent = {
                TonalIconButton(
                    onClick = onToggle,
                    modifier = Modifier.animateWidth(interactionSource, compressionLimit = 4.dp),
                    interactionSource = interactionSource,
                ) {
                    Crossfade(
                        targetState = expanded,
                        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                        label = "damSearchIcon",
                    ) { open ->
                        Icon(if (open) Icons.Filled.Close else Icons.Filled.Search, contentDescription = label)
                    }
                }
            },
            menuContent = {},
        )
    }
}

private val SearchPillHeight = 40.dp

private val SearchToggleGap = 12.dp

// As the menus open from 80% of their size.
private const val SearchClosedWidthFraction = 0.8f

// One side fades in once the other is this faint, so the two never overlap.
private const val SearchHandoffAlpha = 0.1f

private val DefaultSearchToggleWidth = 48.dp

@Composable
private fun DamIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
) {
    TonalIconButton(onClick = onClick, modifier = modifier, interactionSource = interactionSource) {
        Icon(icon, contentDescription = contentDescription)
    }
}

private class DamAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

@Composable
private fun DamActionGroup(actions: List<DamAction>, reservedEnd: Dp) {
    val interactionSources = remember(actions.size) { List(actions.size + 1) { MutableInteractionSource() } }
    val menuState = remember { ButtonGroupMenuState() }
    BoxWithConstraints {
        fun widthFor(count: Int) = DamActionWidth * count + DamActionGap * (count - 1).coerceAtLeast(0)
        val available = maxWidth - reservedEnd
        val visibleCount = if (widthFor(actions.size) <= available) {
            actions.size
        } else {
            (actions.size - 1 downTo 0).first { widthFor(it + 1) <= available || it == 0 }
        }
        val hidden = actions.drop(visibleCount)
        if (hidden.isEmpty() && menuState.isShowing) menuState.dismiss()
        ButtonGroup(
            overflowIndicator = {},
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.take(visibleCount).forEachIndexed { index, action ->
                customItem(
                    buttonGroupContent = {
                        DamIconButton(
                            onClick = action.onClick,
                            icon = action.icon,
                            contentDescription = action.label,
                            modifier = Modifier.animateWidth(interactionSources[index], compressionLimit = 4.dp),
                            interactionSource = interactionSources[index],
                        )
                    },
                    menuContent = {},
                )
            }
            if (hidden.isNotEmpty()) {
                customItem(
                    buttonGroupContent = {
                        Box {
                            ButtonGroupDefaults.OverflowIndicator(
                                menuState = menuState,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(),
                            )
                            DropdownMenuPopup(
                                expanded = menuState.isShowing,
                                onDismissRequest = { menuState.dismiss() },
                            ) {
                                MenuGroup(index = 0, count = 1) {
                                    hidden.forEachIndexed { index, action ->
                                        DropdownMenuItem(
                                            onClick = {
                                                menuState.dismiss()
                                                action.onClick()
                                            },
                                            text = { Text(action.label) },
                                            shape = MenuDefaults.itemShape(index, hidden.size).shape,
                                            leadingIcon = { Icon(action.icon, contentDescription = null) },
                                        )
                                    }
                                }
                            }
                        }
                    },
                    menuContent = {},
                )
            }
        }
    }
}

private val DamActionWidth = 48.dp

private val DamActionGap = 12.dp

@Composable
private fun DamSortControlsRow(
    sortField: DamSortField,
    onSortFieldSelected: (DamSortField) -> Unit,
    sortOrder: DamSortOrder,
    onToggleSortOrder: () -> Unit,
    onRefresh: () -> Unit,
    searchVisible: () -> Boolean,
    onToggleSearch: () -> Unit,
    searchState: TextFieldState,
    modifier: Modifier = Modifier,
) {
    val isSearchVisible = searchVisible()
    var fieldMenuExpanded by remember { mutableStateOf(false) }
    val motionScheme = MaterialTheme.motionScheme
    var searchSettled by remember { mutableStateOf(isSearchVisible) }
    val initial = if (isSearchVisible) 1f else 0f
    val progress = remember { Animatable(initial) }
    val fieldAlpha = remember { Animatable(initial) }
    val controlsAlpha = remember { Animatable(1f - initial) }
    LaunchedEffect(isSearchVisible) {
        if (isSearchVisible) {
            launch { controlsAlpha.animateTo(0f, motionScheme.fastEffectsSpec()) }
            snapshotFlow { controlsAlpha.value }.first { it <= SearchHandoffAlpha }
            launch { fieldAlpha.animateTo(1f, motionScheme.fastEffectsSpec()) }
            launch { progress.animateTo(1f, motionScheme.fastSpatialSpec()) }
            snapshotFlow { progress.value }.first { it >= 1f }
            searchSettled = true
        } else {
            searchSettled = false
            launch { progress.animateTo(0f, motionScheme.fastSpatialSpec()) }
            launch { fieldAlpha.animateTo(0f, motionScheme.fastEffectsSpec()) }
            snapshotFlow { fieldAlpha.value }.first { it <= SearchHandoffAlpha }
            controlsAlpha.animateTo(1f, motionScheme.fastEffectsSpec())
        }
    }
    val density = LocalDensity.current
    var toggleWidth by remember { mutableStateOf(DefaultSearchToggleWidth) }
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        val sortMaxWidth = maxWidth - DamActionWidth - DamActionGap - SearchToggleGap - toggleWidth
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        if (controlsAlpha.value > 0f) placeable.place(0, 0)
                    }
                }
                .graphicsLayer { alpha = controlsAlpha.value },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.widthIn(max = sortMaxWidth)) {
                FilledTonalButton(
                    onClick = { fieldMenuExpanded = true },
                    shapes = ButtonDefaults.shapes(),
                    // Less at the end, as the arrow glyph has its own inset.
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
                ) {
                    Text(
                        stringResource(sortField.labelRes),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenuPopup(
                    expanded = fieldMenuExpanded,
                    onDismissRequest = { fieldMenuExpanded = false },
                ) {
                    MenuGroup(index = 0, count = 1) {
                        val fields = DamSortField.entries
                        fields.forEachIndexed { index, field ->
                            SelectableDropdownMenuItem(
                                selected = field == sortField,
                                onClick = {
                                    fieldMenuExpanded = false
                                    onSortFieldSelected(field)
                                },
                                text = { Text(stringResource(field.labelRes)) },
                                shapes = MenuDefaults.itemShape(index, fields.size),
                                selectedLeadingIcon = { MenuCheckIcon() },
                                colors = selectableMenuItemColors(),
                            )
                        }
                    }
                }
            }
            Box(modifier = Modifier.weight(1f))
            DamActionGroup(
                listOf(
                    DamAction(Icons.Filled.Refresh, stringResource(R.string.dam_browser_refresh), onRefresh),
                    DamAction(
                        if (sortOrder == DamSortOrder.ASCENDING) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                        stringResource(
                            if (sortOrder == DamSortOrder.ASCENDING) {
                                R.string.dam_browser_sort_order_ascending
                            } else {
                                R.string.dam_browser_sort_order_descending
                            },
                        ),
                        onToggleSortOrder,
                    ),
                ),
                reservedEnd = SearchToggleGap + toggleWidth,
            )
            Spacer(Modifier.width(SearchToggleGap + toggleWidth))
        }
        DamSearchField(
            expanded = isSearchVisible && searchSettled,
            alpha = fieldAlpha.asState(),
            state = searchState,
            modifier = Modifier
                .padding(end = toggleWidth + SearchToggleGap)
                .layout { measurable, constraints ->
                    val fraction = SearchClosedWidthFraction + (1f - SearchClosedWidthFraction) * progress.value
                    val width = (constraints.maxWidth * fraction).roundToInt().coerceAtLeast(0)
                    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                    val slotWidth = width.coerceAtMost(constraints.maxWidth)
                    layout(slotWidth, placeable.height) {
                        if (isSearchVisible || fieldAlpha.value > 0f) placeable.placeRelative(slotWidth - width, 0)
                    }
                },
        )
        DamSearchToggle(
            expanded = isSearchVisible,
            onToggle = onToggleSearch,
            modifier = Modifier.onSizeChanged { toggleWidth = with(density) { it.width.toDp() } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DamBrowserScreen(
    viewModel: QRServViewModel,
    modifier: Modifier = Modifier,
    onFileChosen: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val repo = viewModel.directoryLister()
    val root = FileRepository.DIRECT_ACCESS_ROOT
    var currentPath by rememberSaveable { mutableStateOf(root) }

    var entries by remember { mutableStateOf<List<DamEntry>?>(null) }
    var showLoadingSpinner by remember { mutableStateOf(false) }
    var showRefreshBar by remember { mutableStateOf(false) }
    var loadedPath by remember { mutableStateOf<String?>(null) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    // Set by a pull, which shows its own indicator in place of the refresh bar.
    var pullRefreshStartedAt by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    // Kept across folders until the browser closes.
    var sortField by rememberSaveable { mutableStateOf(DamSortField.MODIFIED) }
    var sortOrder by rememberSaveable { mutableStateOf(DamSortOrder.DESCENDING) }
    var isSearchVisible by rememberSaveable { mutableStateOf(false) }
    val searchState = rememberTextFieldState()
    val searchQuery = searchState.text.toString().trim()
    // Sorted separately, so a keystroke only re-filters.
    val sortedEntries = remember(entries, sortField, sortOrder) {
        entries?.let { sortedDamEntries(it, sortField, sortOrder) }
    }
    val filteredSortedEntries = remember(sortedEntries, searchQuery) {
        sortedEntries?.let { list ->
            if (searchQuery.isBlank()) list else list.filter { it.name.contains(searchQuery, ignoreCase = true) }
        }
    }

    // True (after notifying + exiting) if permission was revoked and the caller should bail.
    fun cancelIfPermissionRevoked(): Boolean {
        if (viewModel.hasDirectAccessPermission()) return false
        viewModel.onDamPermissionRevoked()
        onCancel()
        return true
    }

    LaunchedEffect(currentPath, refreshTrigger) {
        if (cancelIfPermissionRevoked()) return@LaunchedEffect
        val path = currentPath
        if (loadedPath == path && entries != null) {
            var barShownAt: TimeSource.Monotonic.ValueTimeMark? = null
            val barDelay = launch {
                delay(LoadingIndicatorDelay)
                if (pullRefreshStartedAt == null) {
                    barShownAt = TimeSource.Monotonic.markNow()
                    showRefreshBar = true
                }
            }
            val refreshed = withContext(Dispatchers.IO) { repo.listDirectory(path).map(::DamEntry) }
            barDelay.cancel()
            (pullRefreshStartedAt ?: barShownAt)?.let { delay(LoadingIndicatorMinVisible - it.elapsedNow()) }
            entries = refreshed
            showRefreshBar = false
            pullRefreshStartedAt = null
            return@LaunchedEffect
        }
        showRefreshBar = false
        showLoadingSpinner = false
        var shownAt: TimeSource.Monotonic.ValueTimeMark? = null
        val spinnerDelay = launch {
            delay(LoadingIndicatorDelay)
            entries = null
            shownAt = TimeSource.Monotonic.markNow()
            showLoadingSpinner = true
        }
        val listed = withContext(Dispatchers.IO) { repo.listDirectory(path).map(::DamEntry) }
        spinnerDelay.cancel()
        shownAt?.let { delay(LoadingIndicatorMinVisible - it.elapsedNow()) }
        entries = listed
        loadedPath = path
        showLoadingSpinner = false
        pullRefreshStartedAt = null
    }

    fun goUpOrCancel() {
        val parent = File(currentPath).parent
        if (currentPath != root && parent != null) {
            currentPath = parent
        } else {
            onCancel()
        }
    }

    // Back goes up a folder; registered after the app's handler, so it takes priority.
    PredictiveBackHandler(enabled = currentPath != root) { progress ->
        try {
            progress.collect { }
            currentPath = File(currentPath).parent ?: root
        } catch (_: CancellationException) {
            // Canceled: stay in this folder.
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = reducedBottomInsetContentWindowInsets(),
        topBar = {
            TopAppBar(
                title = {
                    val pathText = "." + currentPath.removePrefix(root).ifEmpty { "/" }
                    val pathScrollState = rememberScrollState()
                    // Scrolled to the end, so the current folder stays visible.
                    LaunchedEffect(pathText) {
                        pathScrollState.scrollTo(pathScrollState.maxValue)
                    }
                    Text(
                        pathText,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        // Matches BackNavigationIcon's trailing spacer.
                        modifier = Modifier.padding(end = 12.dp).horizontalScroll(pathScrollState),
                    )
                },
                navigationIcon = { BackNavigationIcon(onClick = ::goUpOrCancel) },
                colors = transparentTopAppBarColors(),
                modifier = Modifier.padding(top = 4.dp),
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            DamSortControlsRow(
                sortField = sortField,
                onSortFieldSelected = { sortField = it },
                sortOrder = sortOrder,
                onToggleSortOrder = {
                    sortOrder = if (sortOrder == DamSortOrder.ASCENDING) DamSortOrder.DESCENDING else DamSortOrder.ASCENDING
                },
                onRefresh = { refreshTrigger++ },
                searchVisible = { isSearchVisible },
                onToggleSearch = {
                    isSearchVisible = !isSearchVisible
                    if (!isSearchVisible) searchState.clearText()
                },
                searchState = searchState,
            )
            val pullState = rememberPullToRefreshState()
            val pullRefreshing = pullRefreshStartedAt != null
            val haptics = rememberAppHaptics()
            val pullRefreshingNow by rememberUpdatedState(pullRefreshing)
            LaunchedEffect(pullState) {
                snapshotFlow { pullState.distanceFraction >= 1f }.distinctUntilChanged().collect { reached ->
                    if (reached && !pullRefreshingNow) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
            }
            PullToRefreshBox(
                isRefreshing = pullRefreshing,
                onRefresh = {
                    pullRefreshStartedAt = TimeSource.Monotonic.markNow()
                    refreshTrigger++
                },
                state = pullState,
                contentAlignment = Alignment.Center,
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pullState,
                        isRefreshing = pullRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                },
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                val motionScheme = MaterialTheme.motionScheme
                val slidePx = with(LocalDensity.current) { FolderSlideDistance.roundToPx() } *
                    if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
                AnimatedContent(
                    targetState = FolderSlot(if (filteredSortedEntries == null) null else loadedPath, filteredSortedEntries),
                    contentKey = { it.path },
                    contentAlignment = Alignment.Center,
                    transitionSpec = {
                        val from = initialState.path
                        val to = targetState.path
                        val direction = when {
                            from == null || to == null -> 0
                            to.startsWith("$from/") -> 1
                            from.startsWith("$to/") -> -1
                            else -> 0
                        }
                        if (direction == 0) {
                            fadeIn(motionScheme.defaultEffectsSpec()).togetherWith(fadeOut(motionScheme.fastEffectsSpec())).using(null)
                        } else {
                            (slideInHorizontally(motionScheme.defaultSpatialSpec()) { slidePx * direction } + fadeIn(motionScheme.defaultEffectsSpec()))
                                .togetherWith(
                                    slideOutHorizontally(motionScheme.defaultSpatialSpec()) { -slidePx * direction } +
                                        fadeOut(motionScheme.fastEffectsSpec()),
                                )
                                .using(null)
                        }
                    },
                    label = "damFolder",
                    modifier = Modifier.fillMaxSize(),
                ) { slot ->
                    val shown = slot.entries
                    when {
                        shown == null -> PullableCentered { if (showLoadingSpinner) PageLoadingIndicator() }
                        shown.isEmpty() -> PullableCentered {
                            if (searchQuery.isNotBlank()) {
                                StatusCard(
                                    icon = Icons.Filled.SearchOff,
                                    label = stringResource(R.string.dam_browser_search_noresults_label),
                                    message = stringResource(R.string.dam_browser_search_noresults_msg),
                                    morphIn = false,
                                )
                            } else {
                                StatusCard(
                                    icon = Icons.Filled.FolderOff,
                                    label = stringResource(R.string.dam_browser_empty_folder_label),
                                    message = stringResource(R.string.dam_browser_empty_folder_msg),
                                    morphIn = false,
                                )
                            }
                        }
                        else -> LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .clip(MaterialTheme.shapes.large),
                        ) {
                            itemsIndexed(shown, key = { _, entry -> entry.file.path }) { index, entry ->
                                val isDirectory = entry.isDirectory
                                AppSegmentedListItem(
                                    onClick = {
                                        if (slot.path == currentPath && !cancelIfPermissionRevoked()) {
                                            if (!entry.file.exists()) {
                                                val messageRes = if (isDirectory) {
                                                    R.string.dam_browser_folder_gone
                                                } else {
                                                    R.string.dam_browser_file_gone
                                                }
                                                Toast.makeText(context, messageRes, Toast.LENGTH_SHORT).show()
                                            } else if (isDirectory) {
                                                currentPath = entry.file.path
                                            } else {
                                                onFileChosen(entry.file.path)
                                            }
                                        }
                                    },
                                    supportingContent = {
                                        if (!isDirectory) {
                                            val sizeText = FileSizeFormatter.humanReadable(entry.length, LocalConfiguration.current.locales[0])
                                            val modifiedText = formattedModifiedDate(entry.lastModified)
                                            Text(if (modifiedText != null) "$sizeText · $modifiedText" else sizeText)
                                        }
                                    },
                                    leadingContent = {
                                        Icon(
                                            if (isDirectory) Icons.Filled.Folder else iconForFileName(entry.name),
                                            contentDescription = null,
                                            tint = if (isDirectory) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                LocalContentColor.current
                                            },
                                            modifier = Modifier.size(24.dp),
                                        )
                                    },
                                    shapes = ListItemDefaults.segmentedShapes(index, slot.entries.size),
                                    colors = { ListItemDefaults.segmentedColors(containerColor = subtleContainerColor()) },
                                ) {
                                    MiddleEllipsisText(
                                        text = entry.name,
                                        textAlign = TextAlign.Start,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
                RefreshBar(visible = showRefreshBar, modifier = Modifier.align(Alignment.TopCenter))
            }
        }
    }
}

private val LoadingIndicatorDelay = 300.milliseconds

// From Material's shared axis pattern.
private val FolderSlideDistance = 30.dp

// The outgoing folder keeps its list while the next slides in. Null path while loading.
private data class FolderSlot(val path: String?, val entries: List<DamEntry>?)

// Scrollable, so a pull to refresh also works without a list.
@Composable
private fun PullableCentered(content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val height = maxHeight
        Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(modifier = Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center, content = content)
        }
    }
}

private val LoadingIndicatorMinVisible = 500.milliseconds

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RefreshBar(visible: Boolean, modifier: Modifier = Modifier) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "damRefreshBar",
    )
    if (alpha > 0f) {
        LinearWavyProgressIndicator(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp)
                .graphicsLayer { this.alpha = alpha },
        )
    }
}

