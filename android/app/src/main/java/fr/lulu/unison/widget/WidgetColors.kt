package fr.lulu.unison.widget

import androidx.compose.ui.graphics.compositeOver
import android.content.res.ColorStateList
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorInt
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import fr.lulu.unison.R
import fr.lulu.unison.ui.theme.Look
import fr.lulu.unison.ui.theme.Symbols
import fr.lulu.unison.ui.theme.expressiveSkin

/** Les couleurs d'un widget en Material 3, tirées de la pochette en cours. Sans elles, c'est le dessin d'Unison. */
class WidgetColors(scheme: ColorScheme, private val boldIcons: Boolean) {
    @ColorInt val background = scheme.primaryContainer.toArgb()
    @ColorInt val text = scheme.onPrimaryContainer.toArgb()
    /** Opaque : le lanceur pose la teinte sur une forme blanche, qui se verrait au travers. */
    @ColorInt val decor = scheme.onPrimaryContainer.copy(alpha = 0.10f).compositeOver(scheme.primaryContainer).toArgb()
    @ColorInt val panel = scheme.surfaceContainer.toArgb()
    @ColorInt val onPanel = scheme.onSurface.toArgb()

    /** Fond et texte des tuiles, à tour de rôle. */
    val tiles: List<Pair<Int, Int>> = listOf(
        scheme.primaryContainer to scheme.onPrimaryContainer, scheme.tertiaryContainer to scheme.onTertiaryContainer,
        scheme.secondaryContainer to scheme.onSecondaryContainer, scheme.primary to scheme.onPrimary,
    ).map { (a: Color, b: Color) -> a.toArgb() to b.toArgb() }

    fun icon(id: Int) = if (boldIcons) Symbols.bold(id) else id

    companion object {
        /** null dans l'habillage d'Unison. */
        fun of(look: Look, seed: Int): WidgetColors? = if (look.material3) WidgetColors(expressiveSkin(seed).scheme, look.bold) else null
    }
}

internal fun RemoteViews.tintBackground(id: Int, @ColorInt color: Int) = setColorStateList(id, "setBackgroundTintList", ColorStateList.valueOf(color))

internal fun RemoteViews.tintIcon(id: Int, @ColorInt color: Int) = setInt(id, "setColorFilter", color)

/** Les couleurs du widget de lecture. Android ignore les vues absentes d'une mise en page. */
internal fun RemoteViews.paint(c: WidgetColors) {
    tintBackground(android.R.id.background, c.background)
    tintIcon(R.id.widget_decor, c.decor)
    for (id in intArrayOf(R.id.widget_title, R.id.widget_artist, R.id.widget_next_label)) setTextColor(id, c.text)
    for (id in intArrayOf(R.id.widget_prev, R.id.widget_next, R.id.widget_heart)) tintIcon(id, c.text)
    tintBackground(R.id.widget_play, c.text)
    tintIcon(R.id.widget_play, c.background)
    setViewVisibility(R.id.widget_decor, View.VISIBLE)
}
