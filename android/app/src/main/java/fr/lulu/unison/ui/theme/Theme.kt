package fr.lulu.unison.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import fr.lulu.unison.R

/**
 * Le chrome reste neutre (blanc ou noir à faible opacité) : c'est la pochette, à travers le fond animé,
 * qui donne sa couleur à l'écran.
 */
internal val ClassicInk = InkSet(
    canvas = Color(0xFF000000),
    surface = Color(0xFF0A0A0A),
    elevated = Color(0xFF141414),
    panel = Color(0xFF1A1A1A),
    primary = Color(0xFFFFFFFF),
    secondary = Color(0xB3FFFFFF),
    tertiary = Color(0x8CFFFFFF),
    fillSubtle = Color(0x0AFFFFFF),
    fill = Color(0x12FFFFFF),
    fillHover = Color(0x1AFFFFFF),
    fillStrong = Color(0x24FFFFFF),
    hairline = Color(0x14FFFFFF),
    glass = Color(0xC7161618),
    sheet = Color(0xF2121214),
    accent = Color(0xFFC9A5FF),
    onAccent = Color(0xFF000000),
    danger = Color(0xFFFF6B6B),
    buttonBg = Color(0xFFE6E6EA),
    buttonText = Color(0xFF000000),
)

/** Les couleurs de l'habillage actif. Lisibles partout, y compris dans un `draw` ou un `graphicsLayer`. */
object Ink {
    private val set get() = Skin.current.ink

    val Canvas get() = set.canvas
    val Surface get() = set.surface
    val Elevated get() = set.elevated
    val Panel get() = set.panel

    val Primary get() = set.primary
    val Secondary get() = set.secondary
    val Tertiary get() = set.tertiary

    val FillSubtle get() = set.fillSubtle
    val Fill get() = set.fill
    val FillHover get() = set.fillHover
    val FillStrong get() = set.fillStrong
    val Hairline get() = set.hairline

    /** Fond des surfaces en verre posées sur du contenu qui défile. */
    val Glass get() = set.glass
    val Sheet get() = set.sheet

    val Accent get() = set.accent

    /** Texte ou icône posés sur [Accent]. */
    val OnAccent get() = set.onAccent
    val Danger get() = set.danger

    /** Bouton principal : clair sur fond sombre. */
    val ButtonBg get() = set.buttonBg
    val ButtonText get() = set.buttonText
}

internal val ClassicRadius = RadiusSet(
    control = RoundedCornerShape(10.dp),
    item = RoundedCornerShape(12.dp),
    art = RoundedCornerShape(16.dp),
    panel = RoundedCornerShape(20.dp),
    sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    pill = RoundedCornerShape(50),
)

object Radius {
    private val set get() = Skin.current.radius

    val Control get() = set.control
    val Item get() = set.item
    val Art get() = set.art
    val Panel get() = set.panel
    val Sheet get() = set.sheet
    val Pill get() = set.pill
}

object Space {
    /** Marge entre le bord de l'écran et le contenu : la même pour les titres, les cartes et les listes. */
    val Gutter = 16.dp
}

object Motion {
    /** Courbe de sortie douce, commune à toutes les transitions. */
    val Ease = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    const val Fast = 160
    const val Page = 220
    const val Slow = 420
}

private fun variable(res: Int, vararg weights: Int) = FontFamily(
    weights.map { w -> Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w))) },
)

/** Inter pour l'interface, Montserrat pour le lecteur et les paroles (polices libres, licence OFL). */
val Inter = variable(R.font.inter, 400, 500, 600, 700)
val Montserrat = variable(R.font.montserrat, 400, 500, 600, 700, 800)

private fun inter(size: Int, weight: Int, line: Int, tracking: Float = 0f) = TextStyle(
    fontFamily = Inter, fontSize = size.sp, fontWeight = FontWeight(weight), lineHeight = line.sp, letterSpacing = tracking.em,
)

internal val ClassicType = TypeSet(
    caption = inter(12, 500, 16),
    body = inter(14, 400, 20),
    label = inter(14, 500, 18),
    row = inter(15, 500, 20),
    title = inter(17, 600, 22, -0.01f),
    heading = inter(20, 700, 26, -0.015f),
    section = inter(22, 700, 28, -0.02f),
    hero = inter(30, 700, 36, -0.025f),
    button = inter(15, 600, 20),
    playerTitle = TextStyle(fontFamily = Montserrat, fontSize = 22.sp, fontWeight = FontWeight(700), lineHeight = 28.sp),
    playerArtist = TextStyle(fontFamily = Montserrat, fontSize = 15.sp, fontWeight = FontWeight(500), lineHeight = 20.sp),
    lyric = TextStyle(fontFamily = Montserrat, fontSize = 26.sp, fontWeight = FontWeight(700), lineHeight = 34.sp),
    time = inter(12, 500, 16).copy(fontFeatureSettings = "tnum"),
)

object Type {
    private val set get() = Skin.current.type

    val Caption get() = set.caption
    val Body get() = set.body
    val Label get() = set.label
    val Row get() = set.row
    val Title get() = set.title
    val Heading get() = set.heading
    val Section get() = set.section
    val Hero get() = set.hero
    val Button get() = set.button

    val PlayerTitle get() = set.playerTitle
    val PlayerArtist get() = set.playerArtist
    val Lyric get() = set.lyric
    val Time get() = set.time
}

internal fun classicScheme(ink: InkSet): ColorScheme = darkColorScheme(
    primary = ink.accent,
    onPrimary = ink.onAccent,
    background = ink.canvas,
    onBackground = ink.primary,
    surface = ink.surface,
    onSurface = ink.primary,
    surfaceVariant = ink.elevated,
    onSurfaceVariant = ink.secondary,
    surfaceContainer = ink.elevated,
    surfaceContainerHigh = ink.panel,
    outline = ink.hairline,
    error = ink.danger,
)

@Composable
fun UnisonTheme(content: @Composable () -> Unit) {
    val skin = Skin.current
    // Les deux thèmes posent le même contenu : en changer dans les réglages garde la page ouverte.
    val body = remember(content) { movableContentOf { CompositionLocalProvider(LocalContentColor provides Ink.Primary, content = content) } }
    if (skin.expressive) {
        MaterialExpressiveTheme(colorScheme = skin.scheme, motionScheme = MotionScheme.expressive(), typography = remember(skin.font) { expressiveTypography(skin.font.family) }) { body() }
    } else {
        MaterialTheme(colorScheme = skin.scheme) { body() }
    }
}
