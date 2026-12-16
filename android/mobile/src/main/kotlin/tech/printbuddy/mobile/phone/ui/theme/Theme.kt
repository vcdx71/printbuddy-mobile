package tech.printbuddy.mobile.phone.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext

/**
 * Accent presets matching Wear OS theme sync (`accentSeed` / `accentVariant` in
 * `WatchConfigCodec`). [CYAN] omits `watchAccentSeed` so the watch stays on its
 * built-in default cyan palette.
 */
enum class AccentPreset(
    val wireName: String,
    val seedColor: Color,
    val watchAccentSeed: Int?,
    val watchAccentVariant: String?,
) {
    CYAN(
        wireName = "cyan",
        seedColor = Color(0xFF00BCD4),
        watchAccentSeed = null,
        watchAccentVariant = null,
    ),
    GREEN(
        wireName = "green",
        seedColor = Color(0xFF00AE42),
        watchAccentSeed = 0xFF00AE42.toInt(),
        watchAccentVariant = "tonalSpot",
    ),
    BLUE(
        wireName = "blue",
        seedColor = Color(0xFF2E7DD7),
        watchAccentSeed = 0xFF2E7DD7.toInt(),
        watchAccentVariant = "tonalSpot",
    ),
    PURPLE(
        wireName = "purple",
        seedColor = Color(0xFF7E57C2),
        watchAccentSeed = 0xFF7E57C2.toInt(),
        watchAccentVariant = "tonalSpot",
    ),
    ORANGE(
        wireName = "orange",
        seedColor = Color(0xFFF57C00),
        watchAccentSeed = 0xFFF57C00.toInt(),
        watchAccentVariant = "tonalSpot",
    ),
    RED(
        wireName = "red",
        seedColor = Color(0xFFD32F2F),
        watchAccentSeed = 0xFFD32F2F.toInt(),
        watchAccentVariant = "tonalSpot",
    ),
    MONOCHROME(
        wireName = "monochrome",
        seedColor = Color(0xFF607D8B),
        watchAccentSeed = 0xFF607D8B.toInt(),
        watchAccentVariant = "monochrome",
    );

    companion object {
        fun fromWire(value: String?): AccentPreset =
            entries.firstOrNull { it.wireName.equals(value, ignoreCase = true) } ?: CYAN
    }
}

private val CyanDarkColorScheme = darkColorScheme(
    primary = Color(0xFF4DD0E1),
    onPrimary = Color(0xFF002022),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFFD2FAFF),
    secondary = Color(0xFFB1CBD0),
    onSecondary = Color(0xFF0F2529),
    secondaryContainer = Color(0xFF334B4F),
    onSecondaryContainer = Color(0xFFCCE7EC),
    tertiary = Color(0xFFBAC6EA),
    onTertiary = Color(0xFF141E36),
    tertiaryContainer = Color(0xFF3B4664),
    onTertiaryContainer = Color(0xFFDAE2FF),
    background = Color(0xFF0E1416),
    onBackground = Color(0xFFECEFF0),
    surface = Color(0xFF0E1416),
    onSurface = Color(0xFFECEFF0),
    surfaceVariant = Color(0xFF2B3437),
    onSurfaceVariant = Color(0xFFBFC8CA),
    surfaceContainerLowest = Color(0xFF090F11),
    surfaceContainerLow = Color(0xFF151C1F),
    surfaceContainer = Color(0xFF1B2225),
    surfaceContainerHigh = Color(0xFF242C2F),
    surfaceContainerHighest = Color(0xFF2E373B),
    outline = Color(0xFF899294),
    outlineVariant = Color(0xFF3F484A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF3B0907),
    errorContainer = Color(0xFF690005),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val CyanLightColorScheme = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9EEFFD),
    onPrimaryContainer = Color(0xFF001F24),
    secondary = Color(0xFF4A6267),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCDE7EC),
    onSecondaryContainer = Color(0xFF051F23),
    tertiary = Color(0xFF525E7D),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDAE2FF),
    onTertiaryContainer = Color(0xFF0E1B37),
    background = Color(0xFFF4FAFB),
    onBackground = Color(0xFF171D1E),
    surface = Color(0xFFF4FAFB),
    onSurface = Color(0xFF171D1E),
    surfaceVariant = Color(0xFFDBE4E6),
    onSurfaceVariant = Color(0xFF3F484A),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF5F6),
    surfaceContainer = Color(0xFFE9EFF0),
    surfaceContainerHigh = Color(0xFFE3E9EA),
    surfaceContainerHighest = Color(0xFFDDE4E5),
    outline = Color(0xFF6F797A),
    outlineVariant = Color(0xFFBFC8CA),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val MonochromeDarkColorScheme = CyanDarkColorScheme.copy(
    primary = Color(0xFFE2E2E2),
    onPrimary = Color(0xFF1B1B1B),
    primaryContainer = Color(0xFF474747),
    onPrimaryContainer = Color(0xFFF5F5F5),
    secondary = Color(0xFFC6C6C6),
    onSecondary = Color(0xFF1B1B1B),
    secondaryContainer = Color(0xFF3A3A3A),
    onSecondaryContainer = Color(0xFFEAEAEA),
)

private val MonochromeLightColorScheme = CyanLightColorScheme.copy(
    primary = Color(0xFF3B3B3B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E0E0),
    onPrimaryContainer = Color(0xFF1B1B1B),
    secondary = Color(0xFF5E5E5E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6E6E6),
    onSecondaryContainer = Color(0xFF1B1B1B),
)

private fun seededDarkColorScheme(seed: Color): ColorScheme {
    val primary = lerp(seed, Color.White, 0.5f)
    val primaryContainer = lerp(seed, Color.Black, 0.62f)
    val secondary = lerp(primary, Color(0xFFC8CFD0), 0.55f)
    val secondaryContainer = lerp(primaryContainer, Color(0xFF2E3436), 0.55f)
    return CyanDarkColorScheme.copy(
        primary = primary,
        onPrimary = Color(0xFF0B1416),
        primaryContainer = primaryContainer,
        onPrimaryContainer = lerp(seed, Color.White, 0.85f),
        secondary = secondary,
        onSecondary = Color(0xFF12181A),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = lerp(secondary, Color.White, 0.7f),
    )
}

private fun seededLightColorScheme(seed: Color): ColorScheme {
    val primary = lerp(seed, Color.Black, 0.35f)
    val primaryContainer = lerp(seed, Color.White, 0.8f)
    val secondary = lerp(primary, Color(0xFF5A6264), 0.5f)
    val secondaryContainer = lerp(primaryContainer, Color(0xFFE6EAEA), 0.5f)
    return CyanLightColorScheme.copy(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = primaryContainer,
        onPrimaryContainer = lerp(seed, Color.Black, 0.72f),
        secondary = secondary,
        onSecondary = Color.White,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = lerp(secondary, Color.Black, 0.65f),
    )
}

@Composable
fun PrintbuddyPhoneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accentPreset: AccentPreset = AccentPreset.CYAN,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        accentPreset == AccentPreset.CYAN ->
            if (darkTheme) CyanDarkColorScheme else CyanLightColorScheme
        accentPreset == AccentPreset.MONOCHROME ->
            if (darkTheme) MonochromeDarkColorScheme else MonochromeLightColorScheme
        else ->
            if (darkTheme) seededDarkColorScheme(accentPreset.seedColor)
            else seededLightColorScheme(accentPreset.seedColor)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
