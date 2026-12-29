package fr.lulu.unison.ui.components

import androidx.compose.material3.toShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.lulu.unison.R
import fr.lulu.unison.model.Track
import fr.lulu.unison.ui.LocalDownloads
import fr.lulu.unison.ui.LocalReduceMotion
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Radius
import fr.lulu.unison.ui.theme.Space
import fr.lulu.unison.ui.theme.Type
import fr.lulu.unison.ui.theme.expressive

/*
 * Listes et panneaux en blocs segmentés de Material 3 Expressive : grands arrondis autour du bloc, petits entre deux
 * lignes voisines. Seul l'habillage Material s'en sert, sauf [Page], [SheetGroup] et [Choices], communs aux deux.
 */

/** Place d'une ligne dans son bloc : elle décide de ses arrondis. */
enum class Spot(val top: Boolean, val bottom: Boolean) {
    ONLY(true, true), FIRST(true, false), MIDDLE(false, false), LAST(false, true);

    companion object {
        fun of(index: Int, count: Int) = when {
            count <= 1 -> ONLY
            index <= 0 -> FIRST
            index >= count - 1 -> LAST
            else -> MIDDLE
        }
    }
}

/** Arrondi extérieur d'un bloc, et arrondi entre deux lignes. */
internal val SEGMENT_OUT = 28.dp
internal val SEGMENT_IN = 8.dp

/** Espace entre deux lignes d'un bloc. */
internal val SEGMENT_GAP = 3.dp

/** Geste de côté d'une ligne : la pastille [icon] se découvre, et l'action part au-delà du seuil. */
class Swipe(@DrawableRes val icon: Int, val label: String, val direction: Int, val danger: Boolean = false, val act: () -> Unit)

/** Une ligne d'un bloc. [lifted] : elle est saisie pour être déplacée, et devient une pilule. */
@Composable
internal fun SegmentRow(
    spot: Spot,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    swipe: Swipe? = null,
    lifted: Boolean = false,
    enabled: Boolean = true,
    minHeight: Dp = 68.dp,
    padding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val round = lifted || (pressed && !LocalReduceMotion.current)
    val inner by animateDpAsState(if (round) SEGMENT_OUT else SEGMENT_IN, spring(dampingRatio = 0.6f, stiffness = 700f), label = "coins")
    val top = if (spot.top) SEGMENT_OUT else inner
    val bottom = if (spot.bottom) SEGMENT_OUT else inner
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    val fill by animateColorAsState(color, label = "fond")
    val offset = remember { Animatable(0f) }
    val threshold = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }
    Box(modifier.fillMaxWidth()) {
        if (swipe != null) SwipeHint(swipe, offset, threshold, Modifier.matchParentSize())
        Row(
            Modifier.fillMaxWidth()
                .then(if (swipe != null) Modifier.swipeToAct(offset, threshold, swipe.label, swipe.act, swipe.direction) else Modifier)
                .then(if (lifted) Modifier.shadow(10.dp, shape) else Modifier)
                .clip(shape).background(fill)
                .then(
                    if (onClick == null) Modifier
                    else Modifier.combinedClickable(source, LocalIndication.current, enabled = enabled, onLongClick = onLongClick, onClick = onClick),
                )
                .heightIn(min = minHeight).padding(padding),
            verticalAlignment = Alignment.CenterVertically, content = content,
        )
    }
}

/** Ce que découvre une ligne qu'on glisse : une forme qui grandit, et qui se change en fleur quand le geste a porté. */
@Composable
private fun SwipeHint(swipe: Swipe, offset: Animatable<Float, *>, threshold: Float, modifier: Modifier) {
    val moving by remember { derivedStateOf { offset.value != 0f } }
    if (!moving) return
    val over by remember(threshold) { derivedStateOf { offset.value * swipe.direction >= threshold } }
    val scheme = MaterialTheme.colorScheme
    val fill = if (swipe.danger) scheme.error else scheme.primary
    Box(modifier.padding(horizontal = 12.dp), contentAlignment = if (swipe.direction > 0) Alignment.CenterStart else Alignment.CenterEnd) {
        Box(
            Modifier.size(52.dp).graphicsLayer { val p = (offset.value * swipe.direction / threshold).coerceIn(0f, 1f); scaleX = 0.4f + 0.6f * p; scaleY = scaleX; alpha = p },
            contentAlignment = Alignment.Center,
        ) {
            MorphingShape(if (over) MaterialShapes.Cookie9Sided else MaterialShapes.Circle, { fill }, Modifier.matchParentSize())
            Glyph(swipe.icon, tint = if (swipe.danger) scheme.onError else scheme.onPrimary, size = 24.dp)
        }
    }
}

/** [TrackRow] en Material : la ligne du titre en cours se remplit de couleur, et sa pochette prend sa forme du lecteur. */
@Composable
internal fun ExpressiveTrackRow(
    track: Track, onClick: () -> Unit, modifier: Modifier, spot: Spot, index: Int?, showCover: Boolean, current: Boolean, playing: Boolean, subtitle: String,
    onMore: (() -> Unit)?, onSwipe: (() -> Unit)?, trailing: @Composable (RowScope.() -> Unit)?, onLongClick: (() -> Unit)?, selected: Boolean?,
) {
    val scheme = MaterialTheme.colorScheme
    val (fill, on) = when {
        selected == true -> scheme.secondaryContainer to scheme.onSecondaryContainer
        current -> scheme.primaryContainer to scheme.onPrimaryContainer
        else -> scheme.surfaceContainerHigh to Ink.Primary
    }
    val soft = if (fill == scheme.surfaceContainerHigh) Ink.Secondary else on
    val playNext = stringResource(R.string.play_next)
    SegmentRow(
        spot, modifier, fill, onClick, onLongClick,
        swipe = if (onSwipe != null && selected == null) Swipe(R.drawable.ic_queue_line, playNext, 1, act = onSwipe) else null,
        padding = PaddingValues(start = 12.dp, end = if (onMore != null) 4.dp else 14.dp, top = 8.dp, bottom = 8.dp),
    ) {
        AnimatedVisibility(selected != null) { SelectionCheck(selected == true, Modifier.padding(end = 12.dp)) }
        if (index != null) Box(Modifier.width(38.dp).padding(end = 6.dp), contentAlignment = Alignment.Center) {
            if (current) PlayingBars(playing, color = on) else Text("$index", style = Type.Title, color = Ink.Accent, maxLines = 1)
        }
        if (showCover) {
            val shape = if (current) imageShape(track.id) else Radius.Control
            Box(contentAlignment = Alignment.Center) {
                Cover(track.cover, 50.dp, shape = shape)
                if (current && index == null) Box(Modifier.size(50.dp).clip(shape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                    PlayingBars(playing, color = Color.White)
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(track.title, style = Type.Row, color = on, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadBadge(LocalDownloads.current[track.id])
                if (track.explicit) ExplicitBadge()
                Text(subtitle, style = Type.Body, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) trailing()
        else {
            if (track.durationMs > 0) Text(formatTime(track.durationMs), style = Type.Time, color = soft, modifier = Modifier.padding(start = 10.dp))
            if (onMore != null && selected == null) IconBtn(R.drawable.ic_more_line, stringResource(R.string.more_options), onMore, size = 44.dp, iconSize = 22.dp, tint = soft)
        }
    }
}

/** Ligne à image, titre et détail, qui mène ailleurs : playlist, album, artiste, résultat de recherche. */
@Composable
internal fun ExpressiveLinkRow(title: String, subtitle: String, spot: Spot, onClick: () -> Unit, modifier: Modifier = Modifier, cover: @Composable () -> Unit) =
    SegmentRow(spot, modifier, onClick = onClick, minHeight = 76.dp, padding = PaddingValues(start = 12.dp, end = 16.dp, top = 9.dp, bottom = 9.dp)) {
        cover()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Row, color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Text(subtitle, style = Type.Body, color = Ink.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Glyph(R.drawable.ic_right_line, tint = Ink.Secondary, size = 20.dp)
    }

// --- Panneaux ---

/** Marge intérieure du panneau en cours, que [PanelCut] doit franchir pour aller d'un bord à l'autre. */
internal val LocalPanelPadding = compositionLocalOf { PaddingValues(0.dp) }

/**
 * Coupure entre deux parties d'un panneau, à la place du trait d'Unison : elle troue le panneau sur toute sa largeur,
 * avec les petits arrondis de chaque côté. Le panneau est dessiné dans un calque à part, voir [GlassPanel].
 */
@Composable
internal fun PanelCut(modifier: Modifier = Modifier) {
    val padding = LocalPanelPadding.current
    val direction = LocalLayoutDirection.current
    Box(modifier.fillMaxWidth().height(SEGMENT_GAP).drawBehind {
        val left = -padding.calculateLeftPadding(direction).toPx()
        val right = size.width + padding.calculateRightPadding(direction).toPx()
        val r = SEGMENT_IN.toPx()
        val round = CornerRadius(r)
        val hole = Path().apply { addRect(Rect(left, -r, right, size.height + r)) }
        val kept = Path().apply {
            addRoundRect(RoundRect(Rect(left, -4 * r, right, 0f), bottomLeft = round, bottomRight = round))
            addRoundRect(RoundRect(Rect(left, size.height, right, size.height + 4 * r), topLeft = round, topRight = round))
        }
        drawPath(Path.combine(PathOperation.Difference, hole, kept), Color.Black, blendMode = BlendMode.Clear)
    })
}

/** Lignes d'une feuille ou d'une liste courte, en un seul bloc en Material ; une simple colonne sinon. */
@Composable
fun SheetGroup(modifier: Modifier = Modifier, inset: Dp = 14.dp, content: @Composable ColumnScope.() -> Unit) {
    if (!expressive) return Column(modifier, content = content)
    Column(modifier.padding(horizontal = inset, vertical = 4.dp).clip(RoundedCornerShape(SEGMENT_OUT)), verticalArrangement = Arrangement.spacedBy(SEGMENT_GAP), content = content)
}

/** [SheetAction][fr.lulu.unison.ui.screens.SheetAction] en Material ; les grands arrondis viennent de [SheetGroup]. */
@Composable
internal fun ExpressiveSheetAction(@DrawableRes icon: Int, label: String, tint: Color, detail: String?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val chosen = tint == Ink.Accent
    val on = if (chosen) scheme.onSecondaryContainer else tint
    SegmentRow(Spot.MIDDLE, Modifier.semantics { role = Role.Button }, if (chosen) scheme.secondaryContainer else scheme.surfaceContainerHigh, onClick, minHeight = 58.dp, padding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
        Glyph(icon, tint = if (tint == Ink.Primary) Ink.Accent else on, size = 24.dp)
        Spacer(Modifier.width(16.dp))
        Text(label, style = Type.Row, color = on, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, style = Type.Label, color = Ink.Secondary, modifier = Modifier.padding(start = 10.dp))
    }
}

/** Une des actions les plus utiles d'un menu, voir [QuickActions]. [on] : déjà fait (titre en favori…). */
class QuickAction(@DrawableRes val icon: Int, val label: String, val on: Boolean = false, val onClick: () -> Unit)

/** Les actions les plus utiles d'un menu, en gros boutons collés ; celui qu'on presse s'arrondit. */
@Composable
internal fun QuickActions(actions: List<QuickAction>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Max).padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        actions.forEachIndexed { i, a ->
            val source = remember { MutableInteractionSource() }
            val pressed by source.collectIsPressedAsState()
            val inner by animateDpAsState(if (pressed && !LocalReduceMotion.current) SEGMENT_OUT else 12.dp, spring(dampingRatio = 0.55f, stiffness = 700f), label = "coins")
            val left = if (i == 0) SEGMENT_OUT else inner
            val right = if (i == actions.lastIndex) SEGMENT_OUT else inner
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(left, right, right, left)).background(if (a.on) scheme.primary else scheme.secondaryContainer)
                    .combinedClickable(source, LocalIndication.current, role = Role.Button, onClick = a.onClick).heightIn(min = 84.dp).padding(horizontal = 4.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                val on = if (a.on) scheme.onPrimary else scheme.onSecondaryContainer
                Glyph(a.icon, tint = on, size = 28.dp)
                Text(a.label, style = Type.Caption, color = on, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

// --- Choix, avancement, page ---

/** Un choix parmi quelques valeurs : des étiquettes côte à côte, ou les boutons connectés de Material. */
@Composable
fun <T> Choices(options: List<T>, selected: T, label: @Composable (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    if (!expressive) return Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { o -> Chip(label(o), o == selected, onClick = { onPick(o) }) } }
    ExactSize {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            options.forEachIndexed { i, o ->
                ToggleButton(
                    checked = o == selected, onCheckedChange = { onPick(o) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).semantics { role = Role.RadioButton },
                    shapes = when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    colors = ToggleButtonDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = Ink.Primary, checkedContainerColor = Ink.ButtonBg, checkedContentColor = Ink.ButtonText,
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) { Text(label(o), style = Type.Label, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** Avancement en vague ; [moving] : quelque chose avance vraiment, sinon la vague s'aplatit et ne redessine rien. */
@Composable
internal fun WavyBar(progress: Float, modifier: Modifier = Modifier, moving: Boolean = true, color: Color = Ink.Accent) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), spring(stiffness = 120f), label = "avancement")
    val flat = !moving || LocalReduceMotion.current
    LinearWavyProgressIndicator(
        { shown }, modifier.fillMaxWidth().height(14.dp), color = color, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        amplitude = { if (flat) 0f else 1f }, waveSpeed = waveSpeed(flat, 28.dp),
    )
}

/** Un écran à titre : la barre d'Unison, ou en Material un très grand titre qui se réduit quand la page défile. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    if (!expressive) return Column(modifier) { TopBar(title, onBack, actions = actions); content() }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Column(modifier.nestedScroll(scroll.nestedScrollConnection)) {
        LargeFlexibleTopAppBar(
            title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                if (onBack != null) IconBtn(
                    R.drawable.ic_left_line, stringResource(R.string.back), onBack, Modifier.padding(start = 8.dp, end = 4.dp), size = 48.dp,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer, background = MaterialTheme.colorScheme.secondaryContainer,
                )
            },
            actions = actions, windowInsets = WindowInsets(0), scrollBehavior = scroll,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent, titleContentColor = Ink.Primary),
        )
        content()
    }
}

/** Marges d'une ligne posée seule dans une liste : le bloc de Material, ou [classic] de chaque côté. */
fun Modifier.inBlock(classic: Dp = 0.dp): Modifier = when {
    expressive -> padding(start = Space.Gutter, end = Space.Gutter, bottom = SEGMENT_GAP)
    classic > 0.dp -> padding(horizontal = classic)
    else -> this
}

/** Une couleur à choisir : la retenue s'entoure et passe du rond au biscuit. */
@Composable
internal fun ColorChoice(color: Color, selected: Boolean, onPick: () -> Unit, modifier: Modifier = Modifier) {
    val grown by animateFloatAsState(if (selected) 1f else 0.8f, spring(dampingRatio = 0.5f, stiffness = 500f), label = "choix")
    Box(
        modifier.size(44.dp).pressable(onClick = onPick).graphicsLayer { scaleX = grown; scaleY = grown }
            .clip((if (selected) MaterialShapes.Cookie9Sided else MaterialShapes.Circle).toShape()).background(color),
        contentAlignment = Alignment.Center,
    ) { if (selected) Glyph(R.drawable.ic_check_line, tint = if (color.luminance() > 0.4f) Color.Black else Color.White, size = 24.dp) }
}

/** Pictogramme d'une ligne de réglages, dans une forme et une couleur du thème qui lui restent propres. */
@Composable
internal fun RowIcon(@DrawableRes icon: Int, key: String, size: Dp = 48.dp) {
    val c = MaterialTheme.colorScheme
    val (fill, on) = when (Math.floorMod(key.hashCode(), 4)) {
        0 -> c.primaryContainer to c.onPrimaryContainer
        1 -> c.tertiaryContainer to c.onTertiaryContainer
        2 -> c.secondaryContainer to c.onSecondaryContainer
        else -> c.primary to c.onPrimary
    }
    Box(Modifier.size(size).clip(shapeFor(key).toShape()).background(fill), contentAlignment = Alignment.Center) { Glyph(icon, tint = on, size = size * 0.5f) }
}
