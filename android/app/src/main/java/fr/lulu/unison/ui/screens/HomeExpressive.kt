package fr.lulu.unison.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.CarouselDefaults
import androidx.compose.material3.carousel.CarouselItemDrawInfo
import androidx.compose.material3.carousel.CarouselItemScope
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.library.Pick
import fr.lulu.unison.library.Recommend
import fr.lulu.unison.library.PlayContext
import fr.lulu.unison.model.Track
import fr.lulu.unison.ui.LocalReduceMotion
import fr.lulu.unison.Tab
import fr.lulu.unison.ui.components.Avatar
import fr.lulu.unison.ui.components.Cover
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.IconBtn
import fr.lulu.unison.ui.components.MorphingShape
import fr.lulu.unison.ui.components.Spinner
import fr.lulu.unison.ui.components.imageShape
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.components.rememberSpin
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Radius
import fr.lulu.unison.ui.theme.Space
import fr.lulu.unison.ui.theme.Type

/* L'accueil, version Material 3 Expressive : mêmes rangées et mêmes gestes que l'autre, dessinés autrement. */

/** En-tête : salutation géante, sur une grande forme qui tourne tant que la musique joue. */
@Composable
internal fun ExpressiveHomeHead(hello: String, name: String?, color: Int, shared: Boolean, playing: Boolean, onSettings: () -> Unit, onTogether: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val spin = rememberSpin(playing, periodMs = 60_000)
    Box(Modifier.fillMaxWidth()) {
        // Elle ne compte pas dans la hauteur de l'en-tête : le contenu garde sa place.
        Box(Modifier.align(Alignment.TopEnd).size(0.dp)) {
            MorphingShape(MaterialShapes.SoftBurst, { scheme.surfaceContainerHighest }, Modifier.offset(x = (-70).dp, y = 10.dp).requiredSize(330.dp)) { spin.value }
        }
        Column(Modifier.fillMaxWidth().padding(start = Space.Gutter, end = 10.dp, top = 12.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (name != null) Avatar(name, color, 52.dp, Modifier.pressable(scale = 0.92f, onClick = onSettings))
                Spacer(Modifier.weight(1f))
                IconBtn(
                    if (shared) R.drawable.ic_group_fill else R.drawable.ic_group_line, stringResource(R.string.listen_together), onTogether,
                    size = 48.dp, tint = if (shared) scheme.onPrimary else scheme.onSecondaryContainer, background = if (shared) scheme.primary else scheme.secondaryContainer,
                )
                IconBtn(R.drawable.ic_settings_line, stringResource(R.string.settings), onSettings, size = 48.dp, tint = scheme.onSecondaryContainer, background = scheme.secondaryContainer)
            }
            Text(hello, style = Type.Hero, color = Ink.Primary, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 26.dp, end = 24.dp))
        }
    }
}

/** Fond de l'heure et des icônes du système : il n'apparaît que lorsque la page défile dessous. */
@Composable
internal fun StatusBarScrim(height: Dp, list: LazyListState) = Box(
    Modifier.fillMaxWidth().height(height + 18.dp).graphicsLayer {
        alpha = if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / 40.dp.toPx()).coerceIn(0f, 1f)
    }.background(Brush.verticalGradient(0f to Ink.Canvas, 0.62f to Ink.Canvas.copy(alpha = 0.88f), 1f to Ink.Canvas.copy(alpha = 0f))),
)

private val Outer = 28.dp
private val Inner = 8.dp

/** Les raccourcis en un seul bloc : grands arrondis dehors, petits entre voisins ; la tuile pressée devient une pilule. */
@Composable
internal fun ExpressiveShortcuts(places: List<PlayContext>, onOpen: (PlayContext) -> Unit) {
    val rows = places.chunked(2)
    Column(Modifier.padding(horizontal = Space.Gutter, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        rows.forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEachIndexed { c, ctx ->
                    val top = r == 0
                    val bottom = r == rows.lastIndex
                    val left = c == 0
                    val right = c == row.lastIndex
                    key(ctx.key) { ShortcutKey(ctx, top && left, top && right, bottom && left, bottom && right, Modifier.weight(1f)) { onOpen(ctx) } }
                }
            }
        }
    }
}

@Composable
private fun ShortcutKey(ctx: PlayContext, topStart: Boolean, topEnd: Boolean, bottomStart: Boolean, bottomEnd: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val inner by animateDpAsState(if (pressed && !LocalReduceMotion.current) 34.dp else Inner, spring(dampingRatio = 0.6f, stiffness = 700f), label = "coins")
    fun corner(outer: Boolean) = maxOf(if (outer) Outer else Inner, inner)
    Surface(
        onClick, modifier.height(68.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, interactionSource = source,
        shape = RoundedCornerShape(corner(topStart), corner(topEnd), corner(bottomEnd), corner(bottomStart)),
    ) {
        Row(Modifier.padding(start = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PlaceCover(ctx, 48.dp, imageShape(ctx.key))
            Spacer(Modifier.width(10.dp))
            Text(ctx.title, style = Type.Label, color = Ink.Primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Un mix de l'accueil, prêt à être joué. */
internal class MixEntry(val key: String, val title: String, val subtitle: String, val covers: List<String>, val busy: Boolean = false, val onPlay: () -> Unit)

/** Part visible d'un élément de carrousel : 0 pour une simple tranche au bord, 1 en grand. */
private fun CarouselItemDrawInfo.openness(): Float = if (maxSize <= minSize) 1f else ((size - minSize) / (maxSize - minSize)).coerceIn(0f, 1f)

/** Le texte suit le bord visible de l'élément, et s'efface quand il n'y a plus la place de le lire. */
internal fun Modifier.followMask(info: CarouselItemDrawInfo) = graphicsLayer {
    translationX = info.maskRect.left
    alpha = ((info.openness() - 0.55f) / 0.35f).coerceIn(0f, 1f)
}

/** Les mixes en carrousel : le premier en grand, les suivants se déplient en arrivant. */
@Composable
internal fun MixCarousel(mixes: List<MixEntry>) {
    val haptics = LocalHapticFeedback.current
    val shown by rememberUpdatedState(mixes)
    // Remis au début quand la sélection change.
    key(mixes.map { it.key }) {
        HorizontalMultiBrowseCarousel(
            rememberCarouselState { shown.size }, preferredItemWidth = 268.dp, modifier = Modifier.fillMaxWidth().height(330.dp),
            itemSpacing = 8.dp, contentPadding = PaddingValues(horizontal = Space.Gutter),
        ) { i ->
            val mix = mixes.getOrNull(i) ?: return@HorizontalMultiBrowseCarousel
            val scheme = MaterialTheme.colorScheme
            CarouselCard(
                tr(R.string.play_title, mix.title), Modifier.pressable(enabled = !mix.busy, scale = 0.98f) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); mix.onPlay() },
                art = { PosterArt(mix.covers) },
            ) {
                Column(Modifier.weight(1f)) {
                    Text(mix.title, style = Type.Section, color = Ink.Primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(mix.subtitle, style = Type.Label, color = Ink.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(60.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(scheme.primary), contentAlignment = Alignment.Center) {
                    if (mix.busy) Spinner(size = 24.dp, color = scheme.onPrimary) else Glyph(R.drawable.ic_play_fill, tint = scheme.onPrimary, size = 28.dp)
                }
            }
        }
    }
}

/** Les découvertes, en carrousel plus petit : l'artiste, et de qui il est proche. */
@Composable
internal fun DiscoverCarousel(picks: List<Pick>, savedAt: Any?, onPlay: (Int) -> Unit, onLong: (Track) -> Unit) {
    val shown by rememberUpdatedState(picks)
    key(savedAt) {
        val state = rememberCarouselState { shown.size }
        HorizontalMultiBrowseCarousel(
            state, preferredItemWidth = 176.dp, modifier = Modifier.fillMaxWidth().height(212.dp), itemSpacing = 8.dp,
            flingBehavior = CarouselDefaults.multiBrowseFlingBehavior(state), contentPadding = PaddingValues(horizontal = Space.Gutter),
        ) { i ->
            val pick = picks.getOrNull(i) ?: return@HorizontalMultiBrowseCarousel
            val reason = Recommend.reason(pick.because)
            CarouselCard(
                tr(R.string.play_title_with_reason, pick.track.title, pick.track.artist, reason),
                Modifier.pressable(scale = 0.98f, onLongClick = { onLong(pick.track) }) { onPlay(i) },
                art = { PosterArt(listOf(pick.track.cover)) },
            ) {
                Column(Modifier.weight(1f)) {
                    Text(pick.track.artist, style = Type.Title, color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(reason, style = Type.Caption, color = Ink.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Une image de carrousel, son texte en bas sur un voile de la couleur du fond. */
@Composable
private fun CarouselItemScope.CarouselCard(label: String, click: Modifier, art: @Composable () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val info = carouselItemDrawInfo
    val veil = Ink.Canvas
    Box(Modifier.fillMaxSize().maskClip(Radius.Panel).background(Ink.Panel).clearAndSetSemantics { role = Role.Button; contentDescription = label }.then(click)) {
        art()
        Box(
            Modifier.fillMaxSize().graphicsLayer { alpha = info.openness() }
                .background(Brush.verticalGradient(0.4f to Color.Transparent, 0.74f to veil.copy(alpha = 0.82f), 1f to veil.copy(alpha = 0.96f))),
        )
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().followMask(info).padding(16.dp), verticalAlignment = Alignment.Bottom, content = content)
    }
}

/** Les titres du moment en listes segmentées : une colonne par page, un seul bloc par colonne. */
@Composable
internal fun HotSegments(tracks: List<Track>, rows: Int, seed: Int, currentId: String?, onPlay: (Int) -> Unit, onLong: (Track) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val columns = remember(tracks, rows) { tracks.chunked(rows) }
    LazyRow(state = rowState(seed), contentPadding = PaddingValues(horizontal = Space.Gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(columns, key = { _, c -> c.first().id }) { c, column ->
            Column(Modifier.width(306.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                column.forEachIndexed { r, t ->
                    val current = t.id == currentId
                    SegmentedListItem(
                        onClick = { onPlay(c * rows + r) }, onLongClick = { onLong(t) }, shapes = ListItemDefaults.segmentedShapes(r, column.size),
                        colors = ListItemDefaults.segmentedColors(containerColor = if (current) scheme.primaryContainer else scheme.surfaceContainerHigh),
                        leadingContent = { Cover(t.cover, 48.dp, shape = if (current) imageShape(t.id) else Radius.Control) },
                        supportingContent = {
                            Text(t.artist, style = Type.Label, color = if (current) scheme.onPrimaryContainer else Ink.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                    ) { Text(t.title, style = Type.Row, color = if (current) scheme.onPrimaryContainer else Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

/** Barre d'onglets de Material, posée comme une pilule sous le mini-lecteur ; [selected] vaut -1 hors des onglets. */
@Composable
internal fun ExpressiveTabs(selected: Int, onOpen: (Tab) -> Unit) {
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

/** Hauteur de la barre d'onglets de Material. */
internal val EXPRESSIVE_TABS = 64.dp
