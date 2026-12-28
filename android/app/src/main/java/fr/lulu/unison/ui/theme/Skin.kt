package fr.lulu.unison.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/** Les couleurs d'un habillage ; voir [Ink], par où les écrans les lisent. */
@Immutable
data class InkSet(
    val canvas: Color, val surface: Color, val elevated: Color, val panel: Color,
    val primary: Color, val secondary: Color, val tertiary: Color,
    val fillSubtle: Color, val fill: Color, val fillHover: Color, val fillStrong: Color, val hairline: Color,
    val glass: Color, val sheet: Color,
    val accent: Color, val onAccent: Color, val danger: Color,
    val buttonBg: Color, val buttonText: Color,
)

/** Les arrondis d'un habillage ; voir [Radius]. */
@Immutable
data class RadiusSet(
    val control: RoundedCornerShape, val item: RoundedCornerShape, val art: RoundedCornerShape,
    val panel: RoundedCornerShape, val sheet: RoundedCornerShape, val pill: RoundedCornerShape,
)

/** Les styles de texte d'un habillage ; voir [Type]. */
@Immutable
data class TypeSet(
    val caption: TextStyle, val body: TextStyle, val label: TextStyle, val row: TextStyle, val title: TextStyle,
    val heading: TextStyle, val section: TextStyle, val hero: TextStyle, val button: TextStyle,
    val playerTitle: TextStyle, val playerArtist: TextStyle, val lyric: TextStyle, val time: TextStyle,
)

/**
 * L'allure de toute l'app. [Classic] est l'identité d'Unison ; l'habillage Material 3, choisi dans les réglages,
 * tire ses couleurs de la pochette en cours (voir [expressiveSkin]). La police et les icônes se choisissent à part, voir [Look].
 */
@Immutable
class Skin(
    val expressive: Boolean, val ink: InkSet, val radius: RadiusSet, val type: TypeSet, val scheme: ColorScheme,
    val font: AppFont = AppFont.THEME, val boldIcons: Boolean = expressive,
) {
    companion object {
        val Classic = Skin(expressive = false, ink = ClassicInk, radius = ClassicRadius, type = ClassicType, scheme = classicScheme(ClassicInk))

        /**
         * L'habillage actif. Un état : ce qui lit [Ink], [Type] ou [Radius] pendant la composition ou le dessin se refait
         * quand il change. Écrit par [SkinController] seulement.
         */
        var current by mutableStateOf(Classic)
            internal set
    }
}

/** Vrai avec l'habillage Material 3. */
val expressive: Boolean get() = Skin.current.expressive
