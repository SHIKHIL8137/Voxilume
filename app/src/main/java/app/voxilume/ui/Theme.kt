package app.voxilume.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.voxilume.R

private val Light = lightColorScheme(
    primary = Color(0xFF18181B), onPrimary = Color(0xFFFAFAFA),
    background = Color.White, onBackground = Color(0xFF09090B),
    surface = Color.White, onSurface = Color(0xFF09090B), onSurfaceVariant = Color(0xFF71717A),
    surfaceVariant = Color(0xFFF4F4F5), outline = Color(0xFF8E8E96), outlineVariant = Color(0xFFE4E4E7),
    tertiary = Color(0xFF047857), error = Color(0xFFDC2626),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFAFAFA), onPrimary = Color(0xFF18181B),
    background = Color(0xFF09090B), onBackground = Color(0xFFFAFAFA),
    surface = Color(0xFF09090B), onSurface = Color(0xFFFAFAFA), onSurfaceVariant = Color(0xFFA1A1AA),
    surfaceVariant = Color(0xFF1C1C1F), outline = Color(0xFF71717A), outlineVariant = Color(0xFF27272A),
    tertiary = Color(0xFF34D399), error = Color(0xFFF87171),
)

/** For words that say "the changed voice is live". The wave has its own colours. */
val ColorScheme.live get() = tertiary

/** 1 px lines around and between things. Controls use outline, which is strong enough to be seen by everyone. */
val ColorScheme.line get() = outlineVariant

val Corners = RoundedCornerShape(10.dp)

@OptIn(ExperimentalTextApi::class)
private val Geist = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold).map {
        Font(R.font.geist, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
    },
)

private val Type = Typography(
    displayMedium = TextStyle(fontFamily = Geist, fontSize = 42.sp, lineHeight = 46.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.6).sp),
    displaySmall = TextStyle(fontFamily = Geist, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.1).sp),
    headlineMedium = TextStyle(fontFamily = Geist, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp),
    titleMedium = TextStyle(fontFamily = Geist, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontFamily = Geist, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Geist, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = Geist, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
)

/** Without a background, for the pop-up. */
@Composable
fun Colours(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) =
    MaterialTheme(if (dark) Dark else Light, typography = Type, content = content)

@Composable
fun VoiceTheme(content: @Composable () -> Unit) = Colours { Surface(content = content) }
