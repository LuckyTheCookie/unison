package fr.lulu.unison.ui.theme

import androidx.annotation.StringRes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import fr.lulu.unison.R

/** Police de toute l'app ; [THEME] garde celles de l'habillage choisi. */
enum class AppFont(@param:StringRes val label: Int) {
    THEME(R.string.font_theme), INTER(R.string.font_inter), MONTSERRAT(R.string.font_montserrat),
    FLEX(R.string.font_google_sans_flex), BRICOLAGE(R.string.font_bricolage), PHONE(R.string.font_phone);

    /** Null pour [THEME] : chaque texte garde alors la sienne. */
    val family: FontFamily? get() = when (this) {
        THEME -> null
        INTER -> Inter
        MONTSERRAT -> Montserrat
        FLEX -> Flex
        BRICOLAGE -> BricolageText
        PHONE -> FontFamily.Default
    }
}

/** Barre d'onglets de l'habillage Material 3 ; celui d'Unison garde la sienne. */
enum class TabBarStyle(@param:StringRes val label: Int) { STANDARD(R.string.tab_bar_standard), PILL(R.string.tab_bar_pill), SPLIT(R.string.tab_bar_split) }

/** L'apparence choisie dans les réglages. [boldIcons] null : les icônes suivent l'habillage, grasses en Material 3. */
data class Look(val material3: Boolean = false, val font: AppFont = AppFont.THEME, val boldIcons: Boolean? = null) {
    val bold: Boolean get() = boldIcons ?: material3

    /** Le choix à enregistrer pour avoir des icônes grasses ou non : rien, si l'habillage les a déjà ainsi. */
    fun iconsFor(bold: Boolean): Boolean? = bold.takeIf { it != material3 }
}

/** L'habillage de [look] ; [seed] ne sert qu'à Material 3. */
fun skinFor(look: Look, seed: Int): Skin {
    val base = if (look.material3) expressiveSkin(seed) else Skin.Classic
    if (look.font == AppFont.THEME && look.bold == base.boldIcons) return base
    val type = look.font.family?.let(base.type::withFamily) ?: base.type
    return Skin(base.expressive, base.ink, base.radius, type, base.scheme, look.font, look.bold)
}

private fun TypeSet.withFamily(family: FontFamily): TypeSet {
    fun TextStyle.set() = copy(fontFamily = family)
    return TypeSet(
        caption.set(), body.set(), label.set(), row.set(), title.set(), heading.set(), section.set(), hero.set(), button.set(),
        playerTitle.set(), playerArtist.set(), lyric.set(), time.set(),
    )
}
