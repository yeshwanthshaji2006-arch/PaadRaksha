package `in`.paadraksha.app.ui

import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import `in`.paadraksha.app.R
import `in`.paadraksha.app.explain.AppLanguage

/*
 * PaadRaksha design system: the ONE place for colour, type, spacing, shape and motion tokens.
 * Screens use these tokens, never raw numbers. Palette: cool off-white background, deep teal
 * primary, one orange accent for the action to take, amber for Monitor, red only for Refer.
 */

/** Spacing grid: 4 / 8 / 16 / 24 / 32 dp. Screen gutters 16 dp, gaps between blocks 16 or 24 dp. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp
    /** Minimum touch target. */
    val touch = 48.dp
}

/** Corner radii. */
object Radius {
    val s = 12.dp
    val m = 16.dp
    val l = 24.dp
}

/** Motion: short and calm (200–300 ms); none at all when the system turns animations off. */
object Motion {
    const val SHORT = 200
    const val MEDIUM = 250
    const val LONG = 300
}

/** True when the person has turned animations off (Settings › Accessibility › Remove animations). */
@Composable
fun reducedMotion(): Boolean {
    val ctx = LocalContext.current
    return runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
}

/** A tween of [ms], or an instant change under reduced motion. */
@Composable
fun <T> calm(ms: Int = Motion.MEDIUM): FiniteAnimationSpec<T> = if (reducedMotion()) snap() else tween(ms)

/** Deck colours. Text colours are chosen for ≥ 4.5:1 contrast on their backgrounds (see STATUS.md). */
object Brand {
    val Teal = Color(0xFF006C5C)  // >= 5:1 as text on Background and under white text
    val DeepTeal = Color(0xFF103D41)
    val Orange = Color(0xFFE8962E)  // fills only, always with Ink text (white on orange is 2.4:1)
    val Amber = Color(0xFF8A5200)   // orange-family TEXT colour, 5.6:1 on Background
    val Red = Color(0xFFA63025)  // >= 5:1 as text on Background and under white text
    val Background = Color(0xFFF7F8F5)
    val Ink = Color(0xFF182C30)
    val Sand = Color(0xFFE1ECEE)
    val CardBorder = Color(0xFFD3E2DE)
    val Divider = Color(0xFFE1ECED)
    val TealSoft = Color(0xFFDDF3EB)
    val OrangeSoft = Color(0xFFFCE8C7)
    val RedSoft = Color(0xFFFCE9E4)
    val AmberSoft = Color(0xFFFFF1D6)
}

private val shapes = Shapes(
    small = RoundedCornerShape(Radius.s),
    medium = RoundedCornerShape(Radius.m),
    large = RoundedCornerShape(Radius.l),
)

// Bundled Noto fonts (SIL OFL 1.1, licenses/NOTO-FONTS-OFL.txt), so Tamil and Devanagari render the same on every phone.
private val notoSans = FontFamily(Font(R.font.noto_sans_regular, FontWeight.Normal), Font(R.font.noto_sans_bold, FontWeight.Bold), Font(R.font.noto_sans_bold, FontWeight.SemiBold))
private val notoSerif = FontFamily(Font(R.font.noto_serif_bold, FontWeight.Bold), Font(R.font.noto_serif_bold, FontWeight.SemiBold), Font(R.font.noto_serif_bold, FontWeight.Normal))
private val notoTamil = FontFamily(Font(R.font.noto_sans_tamil_regular, FontWeight.Normal), Font(R.font.noto_sans_tamil_bold, FontWeight.Bold), Font(R.font.noto_sans_tamil_bold, FontWeight.SemiBold))
private val notoDevanagari = FontFamily(Font(R.font.noto_sans_devanagari_regular, FontWeight.Normal), Font(R.font.noto_sans_devanagari_bold, FontWeight.Bold), Font(R.font.noto_sans_devanagari_bold, FontWeight.SemiBold))

private val colors = lightColorScheme(
    primary = Brand.Teal,
    onPrimary = Color.White,
    secondary = Brand.Orange,
    onSecondary = Brand.Ink,
    tertiary = Brand.DeepTeal,
    error = Brand.Red,
    background = Brand.Background,
    onBackground = Brand.Ink,
    surface = Color.White,
    onSurface = Brand.Ink,
    surfaceVariant = Brand.Sand,
    onSurfaceVariant = Brand.DeepTeal,
)

/** Headings and controls share Noto Sans across scripts. Body: Noto Sans of the script. */
fun typographyFor(lang: AppLanguage): Typography {
    val body = when (lang) { AppLanguage.TA -> notoTamil; AppLanguage.HI -> notoDevanagari; AppLanguage.EN -> notoSans; else -> FontFamily.SansSerif }
    val head = body
    // Tamil words are long: slightly smaller headings and more line height so they wrap cleanly.
    val k = if (lang == AppLanguage.TA) 0.9f else 1f
    return Typography(
        headlineLarge = TextStyle(fontFamily = head, fontSize = (34 * k).sp, fontWeight = FontWeight.Bold, lineHeight = (44 * k).sp),
        headlineMedium = TextStyle(fontFamily = head, fontSize = (28 * k).sp, fontWeight = FontWeight.Bold, lineHeight = (37 * k).sp),
        headlineSmall = TextStyle(fontFamily = head, fontSize = (24 * k).sp, fontWeight = FontWeight.Bold, lineHeight = (32 * k).sp),
        titleLarge = TextStyle(fontFamily = body, fontSize = (21 * k).sp, fontWeight = FontWeight.SemiBold, lineHeight = (31 * k).sp),
        titleMedium = TextStyle(fontFamily = body, fontSize = (19 * k).sp, fontWeight = FontWeight.SemiBold, lineHeight = (28 * k).sp),
        titleSmall = TextStyle(fontFamily = body, fontSize = (17 * k).sp, fontWeight = FontWeight.SemiBold, lineHeight = (24 * k).sp),
        bodyLarge = TextStyle(fontFamily = body, fontSize = 18.sp, lineHeight = 27.sp),
        bodyMedium = TextStyle(fontFamily = body, fontSize = 16.sp, lineHeight = 24.sp),
        bodySmall = TextStyle(fontFamily = body, fontSize = 15.sp, lineHeight = 22.sp),
        labelLarge = TextStyle(fontFamily = body, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 26.sp),
    )
}

@Composable
fun PaadRakshaTheme(language: AppLanguage = AppLanguage.EN, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors, typography = typographyFor(language), shapes = shapes, content = content)
