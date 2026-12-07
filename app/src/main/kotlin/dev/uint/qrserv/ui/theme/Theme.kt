package dev.uint.qrserv.ui.theme

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.LocalRippleThemeConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.RippleDefaults
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import dev.uint.qrserv.R
import dev.uint.qrserv.data.ThemeMode
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds

private val AppFontFamily = FontFamily(
    Font(R.font.nunito_variable, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.nunito_variable, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.nunito_variable, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.nunito_variable, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

private fun Typography.withFontFamily(fontFamily: FontFamily) = copy(
    displayLarge = displayLarge.copy(fontFamily = fontFamily),
    displayMedium = displayMedium.copy(fontFamily = fontFamily),
    displaySmall = displaySmall.copy(fontFamily = fontFamily),
    headlineLarge = headlineLarge.copy(fontFamily = fontFamily),
    headlineMedium = headlineMedium.copy(fontFamily = fontFamily),
    headlineSmall = headlineSmall.copy(fontFamily = fontFamily),
    titleLarge = titleLarge.copy(fontFamily = fontFamily),
    titleMedium = titleMedium.copy(fontFamily = fontFamily),
    titleSmall = titleSmall.copy(fontFamily = fontFamily),
    bodyLarge = bodyLarge.copy(fontFamily = fontFamily),
    bodyMedium = bodyMedium.copy(fontFamily = fontFamily),
    bodySmall = bodySmall.copy(fontFamily = fontFamily),
    labelLarge = labelLarge.copy(fontFamily = fontFamily),
    labelMedium = labelMedium.copy(fontFamily = fontFamily),
    labelSmall = labelSmall.copy(fontFamily = fontFamily),
    displayLargeEmphasized = displayLargeEmphasized.copy(fontFamily = fontFamily),
    displayMediumEmphasized = displayMediumEmphasized.copy(fontFamily = fontFamily),
    displaySmallEmphasized = displaySmallEmphasized.copy(fontFamily = fontFamily),
    headlineLargeEmphasized = headlineLargeEmphasized.copy(fontFamily = fontFamily),
    headlineMediumEmphasized = headlineMediumEmphasized.copy(fontFamily = fontFamily),
    headlineSmallEmphasized = headlineSmallEmphasized.copy(fontFamily = fontFamily),
    titleLargeEmphasized = titleLargeEmphasized.copy(fontFamily = fontFamily),
    titleMediumEmphasized = titleMediumEmphasized.copy(fontFamily = fontFamily),
    titleSmallEmphasized = titleSmallEmphasized.copy(fontFamily = fontFamily),
    bodyLargeEmphasized = bodyLargeEmphasized.copy(fontFamily = fontFamily),
    bodyMediumEmphasized = bodyMediumEmphasized.copy(fontFamily = fontFamily),
    bodySmallEmphasized = bodySmallEmphasized.copy(fontFamily = fontFamily),
    labelLargeEmphasized = labelLargeEmphasized.copy(fontFamily = fontFamily),
    labelMediumEmphasized = labelMediumEmphasized.copy(fontFamily = fontFamily),
    labelSmallEmphasized = labelSmallEmphasized.copy(fontFamily = fontFamily),
)

private val LightColors = lightColorScheme(
    primary = BrandAccent,
    onPrimary = Color.White,
    secondary = BrandAccentSoft,
    background = BrandCanvasLight,
    surface = BrandCardLight,
    surfaceVariant = BrandCardLight,
    error = BrandError,
)

private val DarkColors = darkColorScheme(
    primary = BrandAccent,
    secondary = BrandAccentSoft,
    background = BrandCanvasDark,
    surface = BrandCardDark,
    surfaceVariant = BrandCardDark,
    error = BrandError,
)

private val AppTypography = Typography().withFontFamily(AppFontFamily).let { base ->
    base.copy(
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        bodyMedium = base.bodyMedium.copy(fontSize = 14.sp),
    )
}

/** App theme: dynamic color on Android 12+, the brand palette before that. */
@Composable
fun QRServTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val targetColors = appColorScheme(LocalContext.current, darkTheme, dynamicColor)
    val lastShown = remember { ShownColors() }
    val fromColors = remember(darkTheme) { lastShown.colors }
    val fade = remember(darkTheme) { ThemeFade(if (fromColors == null) 1f else 0f) }
    var settlingCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(fade) {
        if (fade.fraction >= 1f) return@LaunchedEffect
        settlingCount++
        try {
            fade.run()
        } finally {
            settlingCount--
        }
    }
    val fading = fromColors != null && fade.fraction < 1f
    val colorScheme = if (fading) fromColors.lerpTo(targetColors, fade.fraction) else targetColors
    val rowColorScheme = if (fading) fromColors.lerpTo(targetColors, fade.lead) else null
    SideEffect { lastShown.colors = colorScheme }

    // Components' own color animations would otherwise trail the palette as it changes.
    val motionScheme = if (settlingCount > 0) InstantEffectsMotionScheme else ExpressiveMotionScheme

    CompositionLocalProvider(
        LocalRippleThemeConfiguration provides RippleDefaults.InsetFocusRingThemeConfiguration,
        LocalRowColorScheme provides rowColorScheme,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = motionScheme,
            typography = AppTypography,
            content = content,
        )
    }
}

/**
 * Material's list items apply a new color a frame late, so during a theme fade they're given the
 * next frame's palette.
 */
@Composable
fun leadingRowColors(colors: @Composable () -> ListItemColors): ListItemColors {
    val lead = LocalRowColorScheme.current ?: return colors()
    var resolved: ListItemColors? = null
    MaterialTheme(
        colorScheme = lead,
        motionScheme = MaterialTheme.motionScheme,
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
    ) {
        resolved = colors()
    }
    return resolved ?: colors()
}

private val LocalRowColorScheme = compositionLocalOf<ColorScheme?> { null }

private class ThemeFade(initial: Float) {
    var fraction by mutableFloatStateOf(initial)
    var lead by mutableFloatStateOf(initial)

    suspend fun run() {
        val start = withFrameNanos { it }
        var previous = start
        lead = at(DefaultFrameInterval)
        while (fraction < 1f) {
            val now = withFrameNanos { it }
            val frameInterval = (now - previous).nanoseconds
            previous = now
            val elapsed = (now - start).nanoseconds
            fraction = at(elapsed)
            lead = at(elapsed + frameInterval)
        }
    }

    private fun at(elapsed: Duration): Float =
        ThemeFadeEasing.transform((elapsed / ThemeFadeDuration).toFloat().coerceIn(0f, 1f))
}

private val ThemeFadeDuration = 300.milliseconds

private val ThemeFadeEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private val DefaultFrameInterval = 1.seconds / 60

private class ShownColors {
    var colors: ColorScheme? = null
}

private fun appColorScheme(context: Context, dark: Boolean, dynamicColor: Boolean): ColorScheme {
    val base = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> DarkColors
        else -> LightColors
    }
    return if (dark) {
        base.copy(
            surface = lerp(base.surface, Color.Black, 0.12f),
            surfaceVariant = lerp(base.surfaceVariant, Color.Black, 0.12f),
            errorContainer = BrandErrorContainerDark,
        )
    } else {
        base.copy(background = base.surfaceContainer)
    }
}

private fun ColorScheme.lerpTo(end: ColorScheme, fraction: Float) = copy(
    primary = lerp(primary, end.primary, fraction),
    onPrimary = lerp(onPrimary, end.onPrimary, fraction),
    primaryContainer = lerp(primaryContainer, end.primaryContainer, fraction),
    onPrimaryContainer = lerp(onPrimaryContainer, end.onPrimaryContainer, fraction),
    inversePrimary = lerp(inversePrimary, end.inversePrimary, fraction),
    secondary = lerp(secondary, end.secondary, fraction),
    onSecondary = lerp(onSecondary, end.onSecondary, fraction),
    secondaryContainer = lerp(secondaryContainer, end.secondaryContainer, fraction),
    onSecondaryContainer = lerp(onSecondaryContainer, end.onSecondaryContainer, fraction),
    tertiary = lerp(tertiary, end.tertiary, fraction),
    onTertiary = lerp(onTertiary, end.onTertiary, fraction),
    tertiaryContainer = lerp(tertiaryContainer, end.tertiaryContainer, fraction),
    onTertiaryContainer = lerp(onTertiaryContainer, end.onTertiaryContainer, fraction),
    background = lerp(background, end.background, fraction),
    onBackground = lerp(onBackground, end.onBackground, fraction),
    surface = lerp(surface, end.surface, fraction),
    onSurface = lerp(onSurface, end.onSurface, fraction),
    surfaceVariant = lerp(surfaceVariant, end.surfaceVariant, fraction),
    onSurfaceVariant = lerp(onSurfaceVariant, end.onSurfaceVariant, fraction),
    surfaceTint = lerp(surfaceTint, end.surfaceTint, fraction),
    inverseSurface = lerp(inverseSurface, end.inverseSurface, fraction),
    inverseOnSurface = lerp(inverseOnSurface, end.inverseOnSurface, fraction),
    error = lerp(error, end.error, fraction),
    onError = lerp(onError, end.onError, fraction),
    errorContainer = lerp(errorContainer, end.errorContainer, fraction),
    onErrorContainer = lerp(onErrorContainer, end.onErrorContainer, fraction),
    outline = lerp(outline, end.outline, fraction),
    outlineVariant = lerp(outlineVariant, end.outlineVariant, fraction),
    scrim = lerp(scrim, end.scrim, fraction),
    surfaceBright = lerp(surfaceBright, end.surfaceBright, fraction),
    surfaceDim = lerp(surfaceDim, end.surfaceDim, fraction),
    surfaceContainer = lerp(surfaceContainer, end.surfaceContainer, fraction),
    surfaceContainerHigh = lerp(surfaceContainerHigh, end.surfaceContainerHigh, fraction),
    surfaceContainerHighest = lerp(surfaceContainerHighest, end.surfaceContainerHighest, fraction),
    surfaceContainerLow = lerp(surfaceContainerLow, end.surfaceContainerLow, fraction),
    surfaceContainerLowest = lerp(surfaceContainerLowest, end.surfaceContainerLowest, fraction),
    primaryFixed = lerp(primaryFixed, end.primaryFixed, fraction),
    primaryFixedDim = lerp(primaryFixedDim, end.primaryFixedDim, fraction),
    onPrimaryFixed = lerp(onPrimaryFixed, end.onPrimaryFixed, fraction),
    onPrimaryFixedVariant = lerp(onPrimaryFixedVariant, end.onPrimaryFixedVariant, fraction),
    secondaryFixed = lerp(secondaryFixed, end.secondaryFixed, fraction),
    secondaryFixedDim = lerp(secondaryFixedDim, end.secondaryFixedDim, fraction),
    onSecondaryFixed = lerp(onSecondaryFixed, end.onSecondaryFixed, fraction),
    onSecondaryFixedVariant = lerp(onSecondaryFixedVariant, end.onSecondaryFixedVariant, fraction),
    tertiaryFixed = lerp(tertiaryFixed, end.tertiaryFixed, fraction),
    tertiaryFixedDim = lerp(tertiaryFixedDim, end.tertiaryFixedDim, fraction),
    onTertiaryFixed = lerp(onTertiaryFixed, end.onTertiaryFixed, fraction),
    onTertiaryFixedVariant = lerp(onTertiaryFixedVariant, end.onTertiaryFixedVariant, fraction),
)

/** Cards and dialogs: slightly lighter than the background in dark theme, the lowest container in light. */
@Composable
fun subtleContainerColor(): Color {
    val background = MaterialTheme.colorScheme.background
    return if (background.luminance() < 0.5f) {
        lerp(background, Color.White, 0.06f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
    }
}

private val ExpressiveMotionScheme = MotionScheme.expressive()

private object InstantEffectsMotionScheme : MotionScheme by ExpressiveMotionScheme {
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

@Composable
fun recessedGroupColor(): Color {
    val background = MaterialTheme.colorScheme.background
    return if (background.luminance() < 0.5f) lerp(background, Color.White, 0.12f) else background
}

@Composable
fun pressedContainerColor(interactionSource: InteractionSource, rest: Color): Color {
    val pressed by interactionSource.collectIsPressedAsState()
    val colors = MaterialTheme.colorScheme
    val pressAmount by animateFloatAsState(
        targetValue = if (pressed && colors.background.luminance() >= 0.5f) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "pressedContainer",
    )
    return lerp(rest, colors.surfaceContainerHigh, pressAmount)
}

/**
 * System bar and cutout insets, with a small fixed bottom gap in place of a gesture bar's. A navigation
 * bar with buttons still counts in full. The sides use the larger of the two, so centered content
 * stays centered.
 */
@Composable
fun reducedBottomInsetContentWindowInsets(): WindowInsets {
    val combined = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val buttonBar = WindowInsets.tappableElement.only(WindowInsetsSides.Bottom)
    return remember(combined, buttonBar) {
        SymmetricNoBottomInsets(combined).add(WindowInsets(top = 8.dp, bottom = 16.dp)).add(buttonBar)
    }
}

private class SymmetricNoBottomInsets(private val insets: WindowInsets) : WindowInsets {
    private fun horizontal(density: Density, layoutDirection: LayoutDirection) = maxOf(
        insets.getLeft(density, layoutDirection),
        insets.getRight(density, layoutDirection),
    )

    override fun getLeft(density: Density, layoutDirection: LayoutDirection) = horizontal(density, layoutDirection)

    override fun getTop(density: Density) = insets.getTop(density)

    override fun getRight(density: Density, layoutDirection: LayoutDirection) = horizontal(density, layoutDirection)

    override fun getBottom(density: Density) = 0

    override fun equals(other: Any?) = other is SymmetricNoBottomInsets && other.insets == insets

    override fun hashCode() = insets.hashCode()
}

/** Transparent, so the bar shows the screen's background rather than a panel of its own. */
@Composable
fun transparentTopAppBarColors(): TopAppBarColors =
    TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)

/** Lightens the dialog's dim; call from anywhere in the dialog's content. */
@Composable
fun ReducedDialogScrim() {
    val view = LocalView.current
    SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0.4f)
    }
}

/** The device's actual current dark/light setting, independent of any per-Activity override. */
fun isSystemActuallyInDarkTheme(): Boolean {
    val uiMode = Resources.getSystem().configuration.uiMode
    return (uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
}

fun ThemeMode.resolveIsDark(systemInDarkTheme: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemInDarkTheme
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}
