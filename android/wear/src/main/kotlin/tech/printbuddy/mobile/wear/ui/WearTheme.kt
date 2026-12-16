package tech.printbuddy.mobile.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.dynamicColorScheme
import tech.printbuddy.mobile.wear.data.WatchThemeConfig
import tech.printbuddy.mobile.wear.data.WearState

/** Semantic non-brand status accents layered over the Wear M3 dark scheme. */
object WearStatusColors {
    val paused = Color(0xFFFFB300)
    val finished = Color(0xFF42A5F5)
    val offline = Color(0xFF9E9E9E)
    val idle = Color(0xFF90A4AE)
    val faultInk = Color(0xFFE57373)
    val destructiveContainer = Color(0xFFB3261E)
    val onDestructiveContainer = Color(0xFFFFFFFF)
}

fun WearState.colorIn(scheme: ColorScheme): Color = when (this) {
    WearState.PRINTING -> scheme.primary
    WearState.PAUSED -> WearStatusColors.paused
    WearState.FINISHED -> WearStatusColors.finished
    WearState.ERROR -> scheme.error
    WearState.OFFLINE -> WearStatusColors.offline
    WearState.IDLE -> WearStatusColors.idle
}

/**
 * Default Printbuddy Wear M3 dark color scheme anchored on `#00BCD4` cyan on a
 * pure `#000000` OLED background (Play WO-V13).
 */
private val PrintbuddyCyanScheme = ColorScheme(
    primary = Color(0xFF6FF6FF),
    primaryDim = Color(0xFF4DD0E1),
    primaryContainer = Color(0xFF004F58),
    onPrimary = Color(0xFF002022),
    onPrimaryContainer = Color(0xFFD2FAFF),
    secondary = Color(0xFFB1CBD0),
    secondaryDim = Color(0xFF95B0B5),
    secondaryContainer = Color(0xFF334B4F),
    onSecondary = Color(0xFF0F2529),
    onSecondaryContainer = Color(0xFFCCE7EC),
    tertiary = Color(0xFFBAC6EA),
    tertiaryDim = Color(0xFF9EAACE),
    tertiaryContainer = Color(0xFF3B4664),
    onTertiary = Color(0xFF141E36),
    onTertiaryContainer = Color(0xFFDAE2FF),
    surfaceContainerLow = Color(0xFF1B2021),
    surfaceContainer = Color(0xFF202526),
    surfaceContainerHigh = Color(0xFF2B3133),
    onSurface = Color(0xFFECEFF0),
    onSurfaceVariant = Color(0xFFBFC8CA),
    outline = Color(0xFF899294),
    outlineVariant = Color(0xFF3F484A),
    background = Color.Black,
    onBackground = Color(0xFFECEFF0),
    error = Color(0xFFFFB4AB),
    errorDim = Color(0xFFFF897D),
    errorContainer = Color(0xFF690005),
    onError = Color(0xFF3B0907),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val PrintbuddyMonochromeScheme = PrintbuddyCyanScheme.copy(
    primary = Color(0xFFE2E2E2),
    primaryDim = Color(0xFFC6C6C6),
    primaryContainer = Color(0xFF474747),
    onPrimary = Color(0xFF1B1B1B),
    onPrimaryContainer = Color(0xFFF5F5F5),
    secondary = Color(0xFFC6C6C6),
    secondaryDim = Color(0xFFABABAB),
    secondaryContainer = Color(0xFF3A3A3A),
    onSecondary = Color(0xFF1B1B1B),
    onSecondaryContainer = Color(0xFFEAEAEA),
)

private fun seededScheme(seedArgb: Int): ColorScheme {
    val seed = Color(seedArgb)
    val primary = lerp(seed, Color.White, 0.55f)
    val primaryDim = lerp(seed, Color.White, 0.35f)
    val primaryContainer = lerp(seed, Color.Black, 0.62f)
    val secondary = lerp(primary, Color(0xFFC8CFD0), 0.55f)
    val secondaryContainer = lerp(primaryContainer, Color(0xFF2E3436), 0.55f)
    return PrintbuddyCyanScheme.copy(
        primary = primary,
        primaryDim = primaryDim,
        primaryContainer = primaryContainer,
        onPrimary = Color(0xFF0B1416),
        onPrimaryContainer = lerp(seed, Color.White, 0.85f),
        secondary = secondary,
        secondaryDim = lerp(secondary, Color.Black, 0.15f),
        secondaryContainer = secondaryContainer,
        onSecondary = Color(0xFF12181A),
        onSecondaryContainer = lerp(secondary, Color.White, 0.7f),
    )
}

@Composable
fun PrintbuddyWearTheme(
    config: WatchThemeConfig,
    content: @Composable () -> Unit,
) {
    val dynamic = if (config.watchFace) dynamicColorScheme(LocalContext.current) else null
    val scheme = when {
        dynamic != null -> dynamic.copy(background = Color.Black)
        config.accentVariant.equals("monochrome", ignoreCase = true) -> PrintbuddyMonochromeScheme
        config.accentSeed != null -> seededScheme(config.accentSeed)
        else -> PrintbuddyCyanScheme
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
