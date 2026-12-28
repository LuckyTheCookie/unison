package fr.lulu.unison.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeVibrant
import fr.lulu.unison.R

// --- Polices (licence OFL) ---

/** Bricolage Grotesque, pour les grands titres : [width] de 75 (étroite) à 100. */
private fun bricolage(width: Float, optical: Float, vararg weights: Int) = FontFamily(
    weights.map { w ->
        Font(
            R.font.bricolage_grotesque, FontWeight(w),
            variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(width), FontVariation.Setting("opsz", optical)),
        )
    },
)

/** Google Sans Flex, pour le reste : [width] de 75 à 151, [round] arrondit les bouts des lettres (0 à 100). */
private fun flex(width: Float, round: Float, vararg weights: Int) = FontFamily(
    weights.map { w ->
        Font(
            R.font.google_sans_flex, FontWeight(w),
            variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(width), FontVariation.Setting("ROND", round)),
        )
    },
)

val Bricolage = bricolage(100f, 48f, 200, 300, 400, 500, 600, 700, 800)
/** La même, dessinée pour les petits textes. */
val BricolageText = bricolage(100f, 14f, 200, 300, 400, 500, 600, 700, 800)
val Flex = flex(100f, 100f, 400, 500, 600, 700, 800)

/** Plus large, pour les boutons et ce qui est choisi. */
val FlexWide = flex(112f, 100f, 500, 600, 700, 800, 900)

private fun big(size: Int, line: Int, weight: Int = 800, tracking: Float = -0.02f) =
    TextStyle(fontFamily = Bricolage, fontSize = size.sp, fontWeight = FontWeight(weight), lineHeight = line.sp, letterSpacing = tracking.em)

private fun text(size: Int, weight: Int, line: Int, family: FontFamily = Flex) =
    TextStyle(fontFamily = family, fontSize = size.sp, fontWeight = FontWeight(weight), lineHeight = line.sp)

internal val ExpressiveType = TypeSet(
    caption = text(12, 500, 16),
    body = text(14, 400, 20),
    label = text(14, 600, 18),
    row = text(16, 600, 21),
    title = text(18, 700, 23, FlexWide),
    heading = big(23, 27),
    section = big(27, 31),
    hero = big(42, 44, tracking = -0.03f),
    button = text(15, 700, 20, FlexWide),
    playerTitle = big(34, 38, tracking = -0.03f),
    playerArtist = text(17, 600, 22),
    lyric = big(30, 36),
    time = text(13, 700, 16).copy(fontFeatureSettings = "tnum"),
)

/** L'échelle typographique des composants Material : Bricolage en grand, Google Sans Flex en petit, ou [chosen] partout. */
internal fun expressiveTypography(chosen: FontFamily?): Typography {
    val base = Typography(fontFamily = chosen ?: Flex)
    fun TextStyle.brand(weight: Int = 800) = copy(fontFamily = chosen ?: Bricolage, fontWeight = FontWeight(weight), letterSpacing = (-0.02f).em)
    fun TextStyle.strong() = copy(fontFamily = chosen ?: FlexWide, fontWeight = FontWeight(700))
    return base.copy(
        displayLarge = base.displayLarge.brand(), displayMedium = base.displayMedium.brand(), displaySmall = base.displaySmall.brand(),
        headlineLarge = base.headlineLarge.brand(), headlineMedium = base.headlineMedium.brand(), headlineSmall = base.headlineSmall.brand(),
        titleLarge = base.titleLarge.brand(700),
        labelLarge = base.labelLarge.strong(), labelMedium = base.labelMedium.strong(),
    )
}

internal val ExpressiveRadius = RadiusSet(
    control = RoundedCornerShape(16.dp),
    item = RoundedCornerShape(20.dp),
    art = RoundedCornerShape(32.dp),
    panel = RoundedCornerShape(32.dp),
    sheet = RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp),
    pill = RoundedCornerShape(50),
)

// --- Couleurs ---

/** Violet d'Unison : la teinte quand rien ne joue, ou quand la pochette est en noir et blanc. */
const val UNISON_SEED = 0xFF8E4DFF.toInt()

/** L'habillage Material 3 tiré d'une couleur [seed] (ARGB) : palette vive de Material, toujours sombre. */
fun expressiveSkin(seed: Int): Skin {
    val s = SchemeVibrant(listOf(Hct.fromInt(seed)), isDark = true, contrastLevel = 0.0, specVersion = ColorSpec.SpecVersion.SPEC_2025)
    val scheme = darkColorScheme(
        primary = Color(s.primary), onPrimary = Color(s.onPrimary), primaryContainer = Color(s.primaryContainer), onPrimaryContainer = Color(s.onPrimaryContainer),
        inversePrimary = Color(s.inversePrimary),
        secondary = Color(s.secondary), onSecondary = Color(s.onSecondary), secondaryContainer = Color(s.secondaryContainer), onSecondaryContainer = Color(s.onSecondaryContainer),
        tertiary = Color(s.tertiary), onTertiary = Color(s.onTertiary), tertiaryContainer = Color(s.tertiaryContainer), onTertiaryContainer = Color(s.onTertiaryContainer),
        background = Color(s.background), onBackground = Color(s.onBackground), surface = Color(s.surface), onSurface = Color(s.onSurface),
        surfaceVariant = Color(s.surfaceVariant), onSurfaceVariant = Color(s.onSurfaceVariant), surfaceTint = Color(s.surfaceTint),
        inverseSurface = Color(s.inverseSurface), inverseOnSurface = Color(s.inverseOnSurface),
        error = Color(s.error), onError = Color(s.onError), errorContainer = Color(s.errorContainer), onErrorContainer = Color(s.onErrorContainer),
        outline = Color(s.outline), outlineVariant = Color(s.outlineVariant), scrim = Color(s.scrim),
        surfaceBright = Color(s.surfaceBright), surfaceDim = Color(s.surfaceDim), surfaceContainer = Color(s.surfaceContainer),
        surfaceContainerHigh = Color(s.surfaceContainerHigh), surfaceContainerHighest = Color(s.surfaceContainerHighest),
        surfaceContainerLow = Color(s.surfaceContainerLow), surfaceContainerLowest = Color(s.surfaceContainerLowest),
    )
    return Skin(expressive = true, ink = expressiveInk(scheme), radius = ExpressiveRadius, type = ExpressiveType, scheme = scheme)
}

/** Les rôles de Material, sous les noms de l'app : les écrans non redessinés prennent ainsi les couleurs de la pochette. */
private fun expressiveInk(c: ColorScheme) = InkSet(
    canvas = c.surface,
    surface = c.surfaceContainerLow,
    elevated = c.surfaceContainer,
    panel = c.surfaceContainerHigh,
    primary = c.onSurface,
    secondary = c.onSurfaceVariant,
    tertiary = c.onSurfaceVariant.copy(alpha = 0.86f),
    fillSubtle = c.surfaceContainerLow,
    fill = c.surfaceContainer,
    fillHover = c.surfaceContainerHigh,
    fillStrong = c.surfaceContainerHighest,
    hairline = c.outlineVariant.copy(alpha = 0.5f),
    glass = c.surfaceContainerHigh,
    sheet = c.surfaceContainerLow,
    accent = c.primary,
    onAccent = c.onPrimary,
    danger = c.error,
    buttonBg = c.primary,
    buttonText = c.onPrimary,
)
