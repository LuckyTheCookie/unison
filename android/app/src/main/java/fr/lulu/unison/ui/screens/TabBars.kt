package fr.lulu.unison.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import fr.lulu.unison.Tab
import fr.lulu.unison.ui.LocalReduceMotion
import fr.lulu.unison.ui.components.BarText
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.MorphingShape
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Radius
import fr.lulu.unison.ui.theme.TabBarStyle
import fr.lulu.unison.ui.theme.Type
import kotlin.math.roundToInt

/*
 * Les barres d'onglets de l'habillage Material 3, au choix dans Réglages > Apparence. Toutes ont la même hauteur :
 * en changer ne déplace pas le contenu.
 */

/** Hauteur des barres d'onglets de Material. */
internal val EXPRESSIVE_TABS = 64.dp

/** La barre d'onglets choisie ; [selected] vaut -1 hors des onglets. */
@Composable
internal fun ExpressiveTabs(style: TabBarStyle, selected: Int, onOpen: (Tab) -> Unit) = when (style) {
    TabBarStyle.STANDARD -> StandardTabs(selected, onOpen)
    TabBarStyle.PILL -> PillTabs(selected, onOpen)
    TabBarStyle.SPLIT -> SplitTabs(selected, onOpen)
}

/** Barre d'onglets de Material, posée comme une pilule sous le mini-lecteur. */
@Composable
private fun StandardTabs(selected: Int, onOpen: (Tab) -> Unit) {
    // Sans largeur ni hauteur imposées : la barre remplit la place d'elle-même, et une largeur minimale vaudrait pour chaque onglet.
    ShortNavigationBar(
        Modifier.clip(Radius.Panel), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, windowInsets = WindowInsets(0),
    ) {
        Tab.entries.forEachIndexed { i, tab ->
            ShortNavigationBarItem(
                selected = i == selected, onClick = { if (i != selected) onOpen(tab) },
                icon = { Glyph(if (i == selected) tab.fill else tab.line, tint = LocalContentColor.current, size = 24.dp) },
                label = { Text(stringResource(tab.label), style = Type.Caption, maxLines = 1) },
            )
        }
    }
}

/** L'onglet ouvert s'étire et montre son nom, les autres se tassent autour de leur icône. */
@Composable
private fun PillTabs(selected: Int, onOpen: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    TabStrip(
        Tab.entries, Tab.entries.getOrNull(selected), grown = 2.6f, namesStay = false,
        rest = TabColors(scheme.surfaceContainerHigh, scheme.onSurface), open = TabColors(scheme.primary, scheme.onPrimary),
        modifier = Modifier.fillMaxWidth(), onOpen = onOpen,
    )
}

/** Accueil et Bibliothèque dans une pilule ; la recherche à part, dans une forme qui s'ouvre quand on y est. */
@Composable
private fun SplitTabs(selected: Int, onOpen: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val open = Tab.entries.getOrNull(selected)
    Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(8.dp)) {
        TabStrip(
            listOf(Tab.Home, Tab.Library), open, grown = 1.1f, namesStay = true,
            rest = TabColors(scheme.surfaceContainerHighest, scheme.onSurfaceVariant), open = TabColors(scheme.secondaryContainer, scheme.onSecondaryContainer),
            modifier = Modifier.weight(1f), onOpen = onOpen,
        )
        val searching = open == Tab.Search
        val label = stringResource(Tab.Search.label)
        val container by animateColorAsState(if (searching) scheme.tertiary else scheme.primary, label = "recherche")
        val turn by animateFloatAsState(if (searching) 90f else 0f, if (LocalReduceMotion.current) snap() else spring(dampingRatio = 0.6f, stiffness = 90f), label = "tour")
        Box(
            Modifier.size(EXPRESSIVE_TABS).semantics(mergeDescendants = true) { role = Role.Tab; this.selected = searching; contentDescription = label }
                .pressable(scale = 0.92f) { if (!searching) onOpen(Tab.Search) },
            contentAlignment = Alignment.Center,
        ) {
            MorphingShape(if (searching) MaterialShapes.Sunny else MaterialShapes.Cookie9Sided, { container }, Modifier.size(EXPRESSIVE_TABS)) { turn }
            Glyph(if (searching) Tab.Search.fill else Tab.Search.line, tint = if (searching) scheme.onTertiary else scheme.onPrimary, size = 26.dp)
        }
    }
}

private val ICON = 24.dp
private val NAME_GAP = 8.dp
private val ITEM_PAD = 6.dp

/** Largeur en pixels d'un nom d'onglet, à la taille où [BarText] l'écrit. */
@Composable
private fun nameWidth(text: String, style: TextStyle, maxScale: Float): Float {
    var width = 0
    BarText(maxScale) { width = rememberTextMeasurer().measure(text, style, softWrap = false, maxLines = 1).size.width }
    return width.toFloat()
}

private class TabColors(val container: Color, val content: Color)

/**
 * Des onglets qui se partagent une pilule : celui qui est ouvert prend [grown] fois sa place ordinaire, la même pour
 * tous ou, si [namesStay], celle que demande son nom.
 */
@Composable
private fun TabStrip(
    tabs: List<Tab>, selected: Tab?, grown: Float, namesStay: Boolean, rest: TabColors, open: TabColors, modifier: Modifier, onOpen: (Tab) -> Unit,
) {
    val reduce = LocalReduceMotion.current
    val shares = tabs.map { tab ->
        animateFloatAsState(if (tab == selected) 1f else 0f, if (reduce) snap() else spring(dampingRatio = 0.62f, stiffness = 420f), label = "onglet")
    }
    // Deux noms côte à côte : au-delà, « Bibliothèque » serait coupé sur un petit écran.
    val maxScale = if (namesStay) 1.1f else 1.3f
    val nameStyle = if (namesStay) Type.Label.copy(fontWeight = FontWeight.Bold) else Type.Button
    val needs = if (namesStay) tabs.map { nameWidth(stringResource(it.label), nameStyle, maxScale) + with(LocalDensity.current) { (ICON + NAME_GAP + ITEM_PAD * 2).toPx() } } else null
    Layout(
        content = {
            tabs.forEachIndexed { i, tab ->
                TabItem(
                    tab, tab == selected, share = { shares[i].value },
                    name = { if (namesStay) 1f else shares[i].value.coerceIn(0f, 1f) }, nameStyle, maxScale, rest, open,
                ) { if (tab != selected) onOpen(tab) }
            }
        },
        modifier = modifier.height(EXPRESSIVE_TABS).clip(Radius.Pill).background(MaterialTheme.colorScheme.surfaceContainerHighest).selectableGroup(),
    ) { measurables, constraints ->
        val pad = 6.dp.roundToPx()
        val gap = 4.dp.toPx()
        val room = (constraints.maxWidth - 2 * pad - gap * (tabs.size - 1)).coerceAtLeast(0f)
        val weights = tabs.indices.map { i -> (needs?.get(i) ?: 1f) * lerp(1f, grown, shares[i].value) }
        val total = weights.sum()
        val height = EXPRESSIVE_TABS.roundToPx()
        var x = pad.toFloat()
        // Les bords sont arrondis au pixel, pas les largeurs : l'ensemble tombe toujours juste.
        val placed = measurables.mapIndexed { i, m ->
            val left = x.roundToInt()
            val right = (x + room * weights[i] / total).roundToInt()
            x += room * weights[i] / total + gap
            left to m.measure(Constraints.fixed((right - left).coerceAtLeast(0), height - 2 * pad))
        }
        layout(constraints.maxWidth, height) { placed.forEach { (left, item) -> item.place(left, pad) } }
    }
}

/** Un onglet : [share] dit à quel point il est ouvert, [name] combien de son nom se voit. */
@Composable
private fun TabItem(
    tab: Tab, on: Boolean, share: () -> Float, name: () -> Float, nameStyle: TextStyle, maxScale: Float, rest: TabColors, open: TabColors, onClick: () -> Unit,
) {
    val label = stringResource(tab.label)
    val content by animateColorAsState(if (on) open.content else rest.content, label = "encre")
    Layout(
        content = {
            Glyph(if (on) tab.fill else tab.line, Modifier.graphicsLayer { val s = 1f + 0.08f * share(); scaleX = s; scaleY = s }, tint = content, size = ICON)
            BarText(maxScale) {
                Text(
                    label, style = nameStyle, color = content, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {}.graphicsLayer { alpha = name() },
                )
            }
        },
        modifier = Modifier
            .semantics(mergeDescendants = true) { role = Role.Tab; selected = on; contentDescription = label }
            .pressable(scale = 0.94f, onClick = onClick)
            .graphicsLayer {
                shape = RoundedCornerShape(lerp(18f, 26f, share().coerceIn(0f, 1f)).dp)
                clip = true
            }
            .drawBehind { drawRect(lerp(rest.container, open.container, share().coerceIn(0f, 1f))) },
    ) { measurables, constraints ->
        val icon = measurables[0].measure(Constraints())
        val gap = NAME_GAP.roundToPx()
        val part = name()
        // Coupé par des points de suspension seulement une fois en place : pas pendant que l'onglet s'étire.
        val room = if (part < 1f) Constraints.Infinity else (constraints.maxWidth - icon.width - gap - (ITEM_PAD * 2).roundToPx()).coerceAtLeast(0)
        val text = measurables[1].measure(Constraints(maxWidth = room))
        val used = icon.width + ((gap + text.width) * part).roundToInt()
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (constraints.maxWidth - used) / 2
            icon.place(x, (constraints.maxHeight - icon.height) / 2)
            text.place(x + icon.width + gap, (constraints.maxHeight - text.height) / 2)
        }
    }
}

/** Le choix de la barre d'onglets : chacune est montrée en vrai, aux couleurs du moment. */
@Composable
internal fun TabBarChoice(style: TabBarStyle, onPick: (TabBarStyle) -> Unit) {
    Column(Modifier.selectableGroup(), Arrangement.spacedBy(12.dp)) {
        TabBarStyle.entries.forEach { s ->
            val on = s == style
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { role = Role.RadioButton; selected = on }.pressable(scale = 0.98f) { onPick(s) }
                    .border(if (on) 2.5.dp else 1.dp, if (on) Ink.Accent else Ink.FillStrong, Radius.Art).padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Ink.Canvas).padding(6.dp)) {
                    Box(Modifier.clearAndSetSemantics {}.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()) { ExpressiveTabs(s, selected = 0) {} }
                    // Les onglets de l'aperçu ne répondent pas : le toucher choisit la barre.
                    Box(Modifier.matchParentSize().clearAndSetSemantics {}.focusProperties { canFocus = false }.pressable { onPick(s) })
                }
                Text(stringResource(s.label), style = Type.Row, color = if (on) Ink.Primary else Ink.Secondary, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            }
        }
    }
}
