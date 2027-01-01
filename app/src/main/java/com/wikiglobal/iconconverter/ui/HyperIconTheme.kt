package com.wikiglobal.iconconverter.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import android.content.Context
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

private val AppleLightColors = lightColorScheme(
    primary = Color(0xFF2859C9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3ECFB),
    onPrimaryContainer = Color(0xFF0B2A5B),
    secondary = Color(0xFF5856D6),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7E9F7),
    onSecondaryContainer = Color(0xFF232A4D),
    background = Color(0xFFF4F6F9),
    onBackground = Color(0xFF16151A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF16151A),
    surfaceVariant = Color(0xFFEDF0F4),
    onSurfaceVariant = Color(0xFF626B78),
    outline = Color(0xFFC3CBD6),
    outlineVariant = Color(0xFFDCE2EA),
    error = Color(0xFFBA221A),
    onError = Color.White,
)

private val AppleDarkColors = darkColorScheme(
    primary = Color(0xFF82B7FF),
    onPrimary = Color(0xFF002F65),
    primaryContainer = Color(0xFF173A5E),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = Color(0xFF7D7AFF),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF35334F),
    onSecondaryContainer = Color(0xFFE6E5FF),
    background = Color.Black,
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF1C1C1E),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF2C2C2E),
    onSurfaceVariant = Color(0xFFAEAEB2),
    outline = Color(0xFF636366),
    outlineVariant = Color(0xFF3A3A3C),
    error = Color(0xFFFF8177),
    onError = Color(0xFF5F0700),
)

private val AppleTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.8).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 23.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

private val AppleShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

internal enum class Appearance(val label: String) { APPLE("苹果"), MONET("莫奈") }

internal class AppearanceStore(context: Context) {
    private val prefs = context.getSharedPreferences("interface-style", Context.MODE_PRIVATE)
    fun read() = Appearance.entries.firstOrNull { it.name == prefs.all["style"] } ?: Appearance.APPLE
    fun save(style: Appearance) = prefs.edit().putString("style", style.name).apply()
}

internal val LocalAppearance = compositionLocalOf { Appearance.APPLE }
internal val LocalChooseAppearance = staticCompositionLocalOf<(Appearance) -> Unit> { {} }
internal val monetUI: Boolean @Composable get() = LocalAppearance.current == Appearance.MONET

@Composable
internal fun interfacePalette(style: Appearance, dark: Boolean) = when {
    style == Appearance.APPLE -> if (dark) AppleDarkColors else AppleLightColors
    Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(LocalContext.current)
        else dynamicLightColorScheme(LocalContext.current)
    dark -> darkColorScheme(primary = Color(0xFFA1D6BF), onPrimary = Color(0xFF003827),
        primaryContainer = Color(0xFF19503E), onPrimaryContainer = Color(0xFFBDF2DB),
        secondaryContainer = Color(0xFF364B41), onSecondaryContainer = Color(0xFFCDE8D9),
        surfaceContainer = Color(0xFF1E2621), surface = Color(0xFF101511), background = Color(0xFF101511), surfaceVariant = Color(0xFF3F4943))
    else -> lightColorScheme(primary = Color(0xFF246652), onPrimary = Color.White,
        primaryContainer = Color(0xFFACF1D4), onPrimaryContainer = Color(0xFF002116),
        secondaryContainer = Color(0xFFD1E8DC), onSecondaryContainer = Color(0xFF0C2019),
        surfaceContainer = Color(0xFFE7F0EA), surface = Color(0xFFF6FBF7), background = Color(0xFFF6FBF7), surfaceVariant = Color(0xFFDCE5DF))
}

@Composable
fun HyperIconTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val store = remember(context) { AppearanceStore(context) }
    var style by remember(store) { mutableStateOf(store.read()) }
    val choose: (Appearance) -> Unit = remember(store) { { next ->
        if (style != next) {
            store.save(next)
            style = next
        }
    } }
    CompositionLocalProvider(LocalAppearance provides style, LocalChooseAppearance provides choose) {
        MaterialTheme(
            colorScheme = interfacePalette(style, darkTheme),
            typography = if (monetUI) Typography() else AppleTypography,
            shapes = if (monetUI) Shapes(medium = RoundedCornerShape(26.dp), large = RoundedCornerShape(32.dp)) else AppleShapes,
            content = content,
        )
    }
}
