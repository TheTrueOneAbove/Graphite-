package app.ember.launcher.ui.theme

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils

val LocalReduceMotion = compositionLocalOf { false }

/**
 * Every UI animation is a critically damped spring: it can be retargeted mid-flight without a jump and never
 * overshoots. With the system's "remove animations" setting on, motion becomes a short cross-fade timing instead of a spring.
 */
@Composable
fun <T> motion(stiffness: Float = 420f): FiniteAnimationSpec<T> =
  if (LocalReduceMotion.current) tween(120) else spring(dampingRatio = 1f, stiffness = stiffness)

val Seeds = listOf(0xFFFF7043, 0xFF66BB6A, 0xFF42A5F5, 0xFFAB47BC, 0xFFEC407A, 0xFFFFCA28).map { it.toInt() }

@Composable
fun EmberTheme(themeMode: Int, dynamic: Boolean, seed: Int, amoled: Boolean, content: @Composable () -> Unit) {
  val ctx = LocalContext.current
  val dark = when (themeMode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
  val scheme = remember(dark, dynamic, seed, amoled) {
    val base = if (dynamic && Build.VERSION.SDK_INT >= 31) (if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx))
    else schemeFromSeed(seed, dark)
    if (dark && amoled) base.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
      surfaceContainerLow = Color(0xFF0A0A0A), surfaceContainer = Color(0xFF111111), surfaceContainerHigh = Color(0xFF171717), surfaceContainerHighest = Color(0xFF1E1E1E)) else base
  }
  val reduce = remember { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
  CompositionLocalProvider(LocalReduceMotion provides reduce) {
    MaterialTheme(colorScheme = scheme, typography = EmberTypography, content = content)
  }
}

/** Material You is Android 12+ only; this derives a full scheme from one seed colour for older devices and custom accents. */
fun schemeFromSeed(seed: Int, dark: Boolean): ColorScheme {
  val hsl = FloatArray(3).also { ColorUtils.colorToHSL(seed, it) }
  fun c(dh: Float, s: Float, l: Float) = Color(ColorUtils.HSLToColor(floatArrayOf((hsl[0] + dh + 360f) % 360f, s, l)))
  return if (dark) darkColorScheme(
    primary = c(0f, .85f, .72f), onPrimary = c(0f, .8f, .14f), primaryContainer = c(0f, .55f, .26f), onPrimaryContainer = c(0f, .9f, .9f),
    secondary = c(20f, .35f, .72f), onSecondary = c(20f, .4f, .14f), secondaryContainer = c(20f, .28f, .26f), onSecondaryContainer = c(20f, .5f, .9f),
    tertiary = c(70f, .45f, .72f), onTertiary = c(70f, .5f, .14f), tertiaryContainer = c(70f, .3f, .26f), onTertiaryContainer = c(70f, .5f, .9f),
    background = c(0f, .12f, .08f), onBackground = c(0f, .1f, .9f), surface = c(0f, .12f, .08f), onSurface = c(0f, .1f, .9f),
    surfaceVariant = c(0f, .1f, .24f), onSurfaceVariant = c(0f, .1f, .78f), outline = c(0f, .06f, .55f), outlineVariant = c(0f, .08f, .28f),
    surfaceContainerLowest = c(0f, .12f, .05f), surfaceContainerLow = c(0f, .12f, .10f), surfaceContainer = c(0f, .12f, .12f),
    surfaceContainerHigh = c(0f, .12f, .15f), surfaceContainerHighest = c(0f, .12f, .18f),
  ) else lightColorScheme(
    primary = c(0f, .7f, .40f), onPrimary = Color.White, primaryContainer = c(0f, .9f, .90f), onPrimaryContainer = c(0f, .8f, .12f),
    secondary = c(20f, .35f, .40f), onSecondary = Color.White, secondaryContainer = c(20f, .5f, .90f), onSecondaryContainer = c(20f, .5f, .12f),
    tertiary = c(70f, .4f, .38f), onTertiary = Color.White, tertiaryContainer = c(70f, .5f, .88f), onTertiaryContainer = c(70f, .5f, .12f),
    background = c(0f, .25f, .98f), onBackground = c(0f, .1f, .1f), surface = c(0f, .25f, .98f), onSurface = c(0f, .1f, .1f),
    surfaceVariant = c(0f, .25f, .90f), onSurfaceVariant = c(0f, .1f, .30f), outline = c(0f, .06f, .50f), outlineVariant = c(0f, .15f, .80f),
    surfaceContainerLowest = Color.White, surfaceContainerLow = c(0f, .3f, .96f), surfaceContainer = c(0f, .25f, .94f),
    surfaceContainerHigh = c(0f, .2f, .92f), surfaceContainerHighest = c(0f, .18f, .90f),
  )
}

/** Large text is tracked tighter and leaded tighter, small text slightly looser: one fixed value is wrong at some size. */
private val base = Typography()
val EmberTypography = Typography(
  displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.02).em, lineHeight = 1.1.em),
  headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.015).em, lineHeight = 1.15.em),
  headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
  titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.005).em),
  titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
  labelSmall = base.labelSmall.copy(letterSpacing = 0.04.em),
  bodySmall = base.bodySmall.copy(letterSpacing = 0.02.em),
)

val Mono = TextStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp)
