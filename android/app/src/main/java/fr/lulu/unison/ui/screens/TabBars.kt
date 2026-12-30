package fr.lulu.unison.ui.screens

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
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
import fr.lulu.unison.R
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sign

/*
 * Les barres d'onglets de l'habillage Material 3, au choix dans Réglages > Apparence. Toutes ont la même hauteur :
 * en changer ne déplace pas le contenu.
 */

/** Hauteur des barres d'onglets de Material, et du mini-lecteur posé dessus. */
internal val EXPRESSIVE_TABS = 64.dp

/** Écart entre le mini-lecteur et la barre d'onglets. */
internal val DOCK_GAP = 8.dp

/**
 * Le repli de la pilule : quand la page défile vers le bas, la barre se réduit à l'onglet ouvert et le mini-lecteur
 * descend à côté. Elle se déplie dès qu'on remonte. À poser en `nestedScroll` autour des pages.
 */
@Stable
class DockFold(private val scope: CoroutineScope, private val slop: Float) : NestedScrollConnection {
    var enabled = false
        set(value) { field = value; if (!value) fold(false) }
    var reduce = false

    var folded by mutableStateOf(false)
        private set
    private val progress = Animatable(0f)

    /** 0 dépliée, 1 repliée. À lire à la mesure ou au dessin : elle change à chaque image. */
    val fraction: Float get() = progress.value.coerceIn(0f, 1f)

    /** Chemin parcouru dans le même sens depuis le dernier demi-tour. */
    private var run = 0f

    fun fold(on: Boolean) {
        run = 0f
        if (folded == on) return
        folded = on
        val to = if (on) 1f else 0f
        scope.launch { if (reduce) progress.snapTo(to) else progress.animateTo(to, spring(dampingRatio = 0.86f, stiffness = 420f)) }
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        // Tirer une page déjà tout en haut déplie aussi ; pousser une page trop courte pour défiler ne replie rien.
        val dy = if (consumed.y != 0f) consumed.y else available.y.coerceAtLeast(0f)
        if (dy == 0f) return Offset.Zero
        run = if (sign(dy) == sign(run)) run + dy else dy
        if (run > slop) fold(false) else if (run < -slop && enabled) fold(true)
        return Offset.Zero
    }
}

/** [allowed] faux : la barre reste dépliée. Elle l'est toujours avec TalkBack, où l'on ne voit pas la page défiler. */
@Composable
internal fun rememberDockFold(allowed: Boolean): DockFold {
    val scope = rememberCoroutineScope()
    val slop = with(LocalDensity.current) { 24.dp.toPx() }
    val fold = remember(slop) { DockFold(scope, slop) }
    val touchExploration = rememberTouchExploration()
    val reduce = LocalReduceMotion.current
    SideEffect {
        fold.reduce = reduce
        fold.enabled = allowed && !touchExploration
    }
    return fold
}

@Composable
private fun rememberTouchExploration(): Boolean {
    val manager = LocalContext.current.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return false
    var on by remember { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/** La place du mini-lecteur au-dessus des onglets ; repliés, ils partagent une seule ligne. */
@Composable
internal fun FoldingDock(fold: DockFold, mini: @Composable () -> Unit, tabs: @Composable () -> Unit) {
    Layout(content = { Box(propagateMinConstraints = true) { mini() }; Box(propagateMinConstraints = true) { tabs() } }) { measurables, constraints ->
        val f = fold.fraction
        val width = constraints.maxWidth
        val h = EXPRESSIVE_TABS.roundToPx()
        val gap = DOCK_GAP.roundToPx()
        val top = measurables[0].measure(Constraints.fixed(lerp(width, (width - h - gap).coerceAtLeast(0), f), h))
        val bar = measurables[1].measure(Constraints.fixed(lerp(width, h.coerceAtMost(width), f), h))
        val height = lerp(2 * h + gap, h, f)
        layout(width, height) {
            top.place(0, 0)
            bar.place(width - bar.width, height - h)
        }
    }
}

/** La barre d'onglets choisie ; [selected] vaut -1 hors des onglets. [fold] ne sert qu'à la pilule. */
@Composable
internal fun ExpressiveTabs(style: TabBarStyle, selected: Int, fold: DockFold?, onOpen: (Tab) -> Unit) = when (style) {
    TabBarStyle.STANDARD -> StandardTabs(selected, onOpen)
    TabBarStyle.PILL -> PillTabs(selected, fold, onOpen)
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
private fun PillTabs(selected: Int, fold: DockFold?, onOpen: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    TabStrip(
        Tab.entries, Tab.entries.getOrNull(selected), fold, grown = 2.6f, namesStay = false,
        rest = TabColors(scheme.surfaceContainerHigh, scheme.onSurface), open = TabColors(scheme.primary, scheme.onPrimary),
        modifier = Modifier.fillMaxWidth(), onOpen = onOpen,
    )
}

/** Accueil et Bibliothèque dans une pilule ; la recherche à part, dans une forme qui s'ouvre quand on y est. */
@Composable
private fun SplitTabs(selected: Int, onOpen: (Tab) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val open = Tab.entries.getOrNull(selected)
    Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(DOCK_GAP)) {
        TabStrip(
            listOf(Tab.Home, Tab.Library), open, fold = null, grown = 1.1f, namesStay = true,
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
 * Repliée, il ne reste que lui ; hors des onglets, celui d'où l'on vient.
 */
@Composable
private fun TabStrip(
    tabs: List<Tab>, selected: Tab?, fold: DockFold?, grown: Float, namesStay: Boolean, rest: TabColors, open: TabColors, modifier: Modifier, onOpen: (Tab) -> Unit,
) {
    val last = remember { arrayOf(tabs.first()) }
    if (selected != null && selected in tabs) last[0] = selected
    val kept = last[0]
    val folded = fold?.folded == true
    val reduce = LocalReduceMotion.current
    val shares = tabs.map { tab ->
        animateFloatAsState(if (tab == selected) 1f else 0f, if (reduce) snap() else spring(dampingRatio = 0.62f, stiffness = 420f), label = "onglet")
    }
    val unfold = stringResource(R.string.show_tabs)
    // Deux noms côte à côte : au-delà, « Bibliothèque » serait coupé sur un petit écran.
    val maxScale = if (namesStay) 1.1f else 1.3f
    val nameStyle = if (namesStay) Type.Label.copy(fontWeight = FontWeight.Bold) else Type.Button
    val needs = if (namesStay) tabs.map { nameWidth(stringResource(it.label), nameStyle, maxScale) + with(LocalDensity.current) { (ICON + NAME_GAP + ITEM_PAD * 2).toPx() } } else null
    Layout(
        content = {
            tabs.forEachIndexed { i, tab ->
                TabItem(
                    tab, tab == selected, share = { shares[i].value },
                    name = { (if (namesStay) 1f else shares[i].value.coerceIn(0f, 1f)) * (1f - (fold?.fraction ?: 0f)) },
                    shown = { if (tab == kept) 1f else 1f - (fold?.fraction ?: 0f) },
                    description = if (folded) unfold else stringResource(tab.label), enabled = !folded || tab == kept, nameStyle, maxScale, rest, open,
                ) { if (folded) fold.fold(false) else if (tab != selected) onOpen(tab) }
            }
        },
        modifier = modifier.height(EXPRESSIVE_TABS).clip(Radius.Pill).background(MaterialTheme.colorScheme.surfaceContainerHighest).selectableGroup(),
    ) { measurables, constraints ->
        val f = fold?.fraction ?: 0f
        val pad = 6.dp.roundToPx()
        val gap = lerp(4.dp.toPx(), 0f, f)
        val room = (constraints.maxWidth - 2 * pad - gap * (tabs.size - 1)).coerceAtLeast(0f)
        val weights = tabs.mapIndexed { i, tab -> (needs?.get(i) ?: 1f) * lerp(1f, grown, shares[i].value) * if (tab == kept) 1f else 1f - f }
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

/** Un onglet : [share] dit à quel point il est ouvert, [name] combien de son nom se voit, [shown] s'il reste après le repli. */
@Composable
private fun TabItem(
    tab: Tab, on: Boolean, share: () -> Float, name: () -> Float, shown: () -> Float, description: String, enabled: Boolean, nameStyle: TextStyle, maxScale: Float, rest: TabColors, open: TabColors, onClick: () -> Unit,
) {
    val content by animateColorAsState(if (on) open.content else rest.content, label = "encre")
    Layout(
        content = {
            Glyph(if (on) tab.fill else tab.line, Modifier.graphicsLayer { val s = 1f + 0.08f * share(); scaleX = s; scaleY = s }, tint = content, size = ICON)
            BarText(maxScale) {
                Text(
                    stringResource(tab.label), style = nameStyle, color = content, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {}.graphicsLayer { alpha = name() },
                )
            }
        },
        modifier = Modifier
            .then(if (enabled) Modifier.semantics(mergeDescendants = true) { role = Role.Tab; selected = on; contentDescription = description } else Modifier.clearAndSetSemantics {})
            .pressable(enabled = enabled, scale = 0.94f, onClick = onClick)
            .graphicsLayer {
                alpha = shown()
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
        val label = measurables[1].measure(Constraints(maxWidth = room))
        val used = icon.width + ((gap + label.width) * part).roundToInt()
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (constraints.maxWidth - used) / 2
            icon.place(x, (constraints.maxHeight - icon.height) / 2)
            label.place(x + icon.width + gap, (constraints.maxHeight - label.height) / 2)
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
                    Box(Modifier.clearAndSetSemantics {}.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()) { ExpressiveTabs(s, selected = 0, fold = null) {} }
                    // Les onglets de l'aperçu ne répondent pas : le toucher choisit la barre.
                    Box(Modifier.matchParentSize().clearAndSetSemantics {}.focusProperties { canFocus = false }.pressable { onPick(s) })
                }
                Text(stringResource(s.label), style = Type.Row, color = if (on) Ink.Primary else Ink.Secondary, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            }
        }
    }
}
