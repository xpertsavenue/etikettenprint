package de.etiketten.studio

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Design system "Xprts Ave" (claude.ai/artifact/QCi9dsXpo3PTta7WLBHk9S), values copied from its tokens.json.
// Shapes are not overridden: its radius tokens (4/8/12/16/28) are exactly the Material 3 defaults.

private val XaLight = lightColorScheme(
    primary = Color(0xFF006C51), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF9DF4D1), onPrimaryContainer = Color(0xFF00513C),
    secondary = Color(0xFF466558), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC8EADA), onSecondaryContainer = Color(0xFF2E4D41),
    tertiary = Color(0xFF785900), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDF9D), onTertiaryContainer = Color(0xFF5B4300),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF93000A),
    background = Color(0xFFF6FAF6), onBackground = Color(0xFF181D1A),
    surface = Color(0xFFF6FAF6), onSurface = Color(0xFF181D1A),
    surfaceVariant = Color(0xFFDFE3DF), onSurfaceVariant = Color(0xFF3E4944),
    surfaceDim = Color(0xFFD7DBD7), surfaceBright = Color(0xFFF6FAF6),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF1F5F0),
    surfaceContainer = Color(0xFFEBEFEB), surfaceContainerHigh = Color(0xFFE5E9E5),
    surfaceContainerHighest = Color(0xFFDFE3DF),
    outline = Color(0xFF6E7A74), outlineVariant = Color(0xFFBEC9C2),
    inverseSurface = Color(0xFF2D312F), inverseOnSurface = Color(0xFFEEF2ED),
    inversePrimary = Color(0xFF81D7B6), scrim = Color(0xFF000000),
)

private val XaDark = darkColorScheme(
    primary = Color(0xFF81D7B6), onPrimary = Color(0xFF003829),
    primaryContainer = Color(0xFF00513C), onPrimaryContainer = Color(0xFF9DF4D1),
    secondary = Color(0xFFACCEBE), onSecondary = Color(0xFF17362B),
    secondaryContainer = Color(0xFF2E4D41), onSecondaryContainer = Color(0xFFC8EADA),
    tertiary = Color(0xFFF2BF48), onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFF5B4300), onTertiaryContainer = Color(0xFFFFDF9D),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF101412), onBackground = Color(0xFFDFE3DF),
    surface = Color(0xFF101412), onSurface = Color(0xFFDFE3DF),
    surfaceVariant = Color(0xFF313633), onSurfaceVariant = Color(0xFFBEC9C2),
    surfaceDim = Color(0xFF101412), surfaceBright = Color(0xFF363A38),
    surfaceContainerLowest = Color(0xFF0B0F0D), surfaceContainerLow = Color(0xFF181D1A),
    surfaceContainer = Color(0xFF1C211E), surfaceContainerHigh = Color(0xFF262B28),
    surfaceContainerHighest = Color(0xFF313633),
    outline = Color(0xFF88938D), outlineVariant = Color(0xFF3E4944),
    inverseSurface = Color(0xFFDFE3DF), inverseOnSurface = Color(0xFF2D312F),
    inversePrimary = Color(0xFF006C51), scrim = Color(0xFF000000),
)

/** Logo green: launcher icon and marketing only, never for controls (use colorScheme.primary). */
val BrandGreen = Color(0xFF016E53)

/** The label is physical paper with black ink: it stays white in both themes. */
val LabelPaper = Color.White

@OptIn(ExperimentalTextApi::class)
private fun overpass(w: FontWeight) =
    Font(R.font.overpass_variable, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))

/** Overpass (highway-sign face) for display, headline and title-large; everything else stays Roboto. */
private val Overpass = FontFamily(overpass(FontWeight.SemiBold), overpass(FontWeight.Bold))

private val XaType = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = Overpass, fontWeight = FontWeight.Bold),
        displayMedium = displayMedium.copy(fontFamily = Overpass, fontWeight = FontWeight.Bold),
        displaySmall = displaySmall.copy(fontFamily = Overpass, fontWeight = FontWeight.Bold),
        headlineLarge = headlineLarge.copy(fontFamily = Overpass, fontWeight = FontWeight.Bold),
        headlineMedium = headlineMedium.copy(fontFamily = Overpass, fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontFamily = Overpass, fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontFamily = Overpass, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    )
}

/** 4-dp grid of the design system (space-1 … space-8). */
object Space {
    val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp
    val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp; val s8 = 64.dp
}

/** Fixed brand scheme (no dynamic color), dark mode follows the system. */
@Composable
fun XprtsAveTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) XaDark else XaLight, typography = XaType, content = content)
