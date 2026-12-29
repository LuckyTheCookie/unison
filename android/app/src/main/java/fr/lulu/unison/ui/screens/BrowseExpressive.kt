package fr.lulu.unison.ui.screens

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import coil3.compose.AsyncImage
import fr.lulu.unison.R
import fr.lulu.unison.i18n.trackCountLabel
import fr.lulu.unison.library.SmartPlaylist
import fr.lulu.unison.model.Track
import fr.lulu.unison.ui.LocalReduceMotion
import fr.lulu.unison.ui.components.Cover
import fr.lulu.unison.ui.components.ExactSize
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.IconBtn
import fr.lulu.unison.ui.components.MetaChip
import fr.lulu.unison.ui.components.MorphingShape
import fr.lulu.unison.ui.components.PrimaryButton
import fr.lulu.unison.ui.components.Spinner
import fr.lulu.unison.ui.components.imageShape
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.components.rememberSpin
import fr.lulu.unison.ui.components.shapeFor
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Radius
import fr.lulu.unison.ui.theme.Space
import fr.lulu.unison.ui.theme.Type

/* Recherche, bibliothèque, albums, playlists et artistes, version Material 3 Expressive. */

/** Titre géant d'un onglet, sur une grande forme posée derrière. */
@Composable
internal fun ExpressiveTabHead(title: String, shape: RoundedPolygon, actions: @Composable RowScope.() -> Unit = {}) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.align(Alignment.TopEnd).size(0.dp)) {
            MorphingShape(shape, { scheme.surfaceContainerHigh }, Modifier.offset(x = (-80).dp, y = (-20).dp).requiredSize(280.dp))
        }
        Row(Modifier.fillMaxWidth().padding(start = Space.Gutter, end = Space.Gutter, top = 22.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = Type.Hero.copy(fontSize = Type.Hero.fontSize * 1.18f, lineHeight = Type.Hero.lineHeight * 1.18f), color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            actions()
        }
    }
}

// --- Recherche ---

/** Le premier titre trouvé, en grand : c'est presque toujours lui qu'on cherche. */
@Composable
internal fun TopResult(track: Track, current: Boolean, playing: Boolean, onPlay: () -> Unit, onMore: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val spin = rememberSpin(current && playing, periodMs = 24_000)
    Box(
        Modifier.padding(horizontal = Space.Gutter, vertical = 6.dp).fillMaxWidth().clip(Radius.Panel).background(scheme.primaryContainer)
            .pressable(scale = 0.98f, onLongClick = onMore, onClick = onPlay).semantics { role = Role.Button },
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(124.dp), contentAlignment = Alignment.Center) {
                MorphingShape(MaterialShapes.Sunny, { scheme.primary }, Modifier.matchParentSize()) { spin.value }
                Cover(track.cover, 96.dp, shape = imageShape(track.id))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, style = Type.Section, color = scheme.onPrimaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(track.artist, style = Type.Label, color = scheme.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconBtn(R.drawable.ic_play_fill, stringResource(R.string.play), onPlay, Modifier.width(76.dp), size = 48.dp, iconSize = 28.dp, tint = scheme.onPrimary, background = scheme.primary)
                    IconBtn(R.drawable.ic_more_line, stringResource(R.string.more_options), onMore, size = 48.dp, tint = scheme.primaryContainer, background = scheme.onPrimaryContainer)
                }
            }
        }
    }
}

// --- Bibliothèque ---

/** Le mix de toute la bibliothèque : une carte pleine, son bouton dans une forme qui tourne pendant la préparation. */
@Composable
internal fun ExpressiveMixCard(mixing: Boolean, onPlay: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    val spin = rememberSpin(mixing, periodMs = 4_000)
    Box(
        Modifier.padding(horizontal = Space.Gutter, vertical = 6.dp).fillMaxWidth().clip(Radius.Panel).background(scheme.primary)
            .pressable(enabled = !mixing, scale = 0.98f) { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onPlay() }.semantics { role = Role.Button },
    ) {
        Box(Modifier.align(Alignment.CenterEnd).size(0.dp)) {
            MorphingShape(MaterialShapes.Flower, { scheme.primaryContainer }, Modifier.offset(x = (-50).dp).requiredSize(220.dp)) { spin.value }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 132.dp).padding(horizontal = 20.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 40.dp)) {
                Text(stringResource(R.string.mix), style = Type.Hero, color = scheme.onPrimary)
                Text(stringResource(R.string.your_favorites_playlists_and_albums), style = Type.Label, color = scheme.onPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(72.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(scheme.onPrimaryContainer), contentAlignment = Alignment.Center) {
                if (mixing) Spinner(size = 28.dp, color = scheme.primaryContainer) else Glyph(R.drawable.ic_play_fill, tint = scheme.primaryContainer, size = 34.dp)
            }
        }
    }
}

/** Une des quatre grandes listes de la bibliothèque. */
internal class Shelf(@DrawableRes val icon: Int, val title: String, val detail: String, val shape: RoundedPolygon, val onClick: () -> Unit)

/** Favoris, historique, téléchargements et fichiers : quatre tuiles en un bloc, chacune sa couleur et sa forme. */
@Composable
internal fun Shelves(shelves: List<Shelf>) {
    val c = MaterialTheme.colorScheme
    val colors = listOf(
        Triple(c.primaryContainer, c.onPrimaryContainer, c.primary to c.onPrimary), Triple(c.tertiaryContainer, c.onTertiaryContainer, c.tertiary to c.onTertiary),
        Triple(c.secondaryContainer, c.onSecondaryContainer, c.secondary to c.onSecondary), Triple(c.surfaceContainerHighest, c.onSurface, c.onSurface to c.surface),
    )
    Column(Modifier.padding(horizontal = Space.Gutter, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        shelves.chunked(2).forEachIndexed { r, row ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEachIndexed { i, s ->
                    val (fill, on, mark) = colors[(r * 2 + i) % colors.size]
                    val source = remember { MutableInteractionSource() }
                    val pressed by source.collectIsPressedAsState()
                    val inner by animateDpAsState(if (pressed && !LocalReduceMotion.current) 40.dp else 10.dp, spring(dampingRatio = 0.55f, stiffness = 600f), label = "coins")
                    fun corner(outer: Boolean) = maxOf(if (outer) 32.dp else 10.dp, inner)
                    val top = r == 0
                    val left = i == 0
                    Surface(
                        s.onClick, Modifier.weight(1f).fillMaxHeight().heightIn(min = 136.dp), color = fill, interactionSource = source,
                        shape = RoundedCornerShape(corner(top && left), corner(top && !left), corner(!top && !left), corner(!top && left)),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Box(Modifier.size(56.dp).clip(s.shape.toShape()).background(mark.first), contentAlignment = Alignment.Center) { Glyph(s.icon, tint = mark.second, size = 28.dp) }
                            Column(Modifier.padding(top = 10.dp)) {
                                // En très grand texte, un mot trop long rétrécit au lieu d'être coupé.
                                val large = LocalDensity.current.fontScale > 1.3f
                                Text(s.title, style = if (large) Type.Title.copy(fontSize = Type.Title.fontSize * 0.72f, lineHeight = Type.Title.lineHeight * 0.8f) else Type.Title, color = on, maxLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis)
                                Text(s.detail, style = Type.Caption, color = on, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Les playlists intelligentes en carrousel, chacune dans une couleur du thème. */
@Composable
internal fun SmartCarousel(lists: List<Pair<SmartPlaylist, Int>>, onOpen: (SmartPlaylist) -> Unit) {
    val shown by rememberUpdatedState(lists)
    val c = MaterialTheme.colorScheme
    val colors = listOf(c.tertiary to c.onTertiary, c.primaryContainer to c.onPrimaryContainer, c.secondaryContainer to c.onSecondaryContainer)
    key(lists.map { it.first }) {
        HorizontalMultiBrowseCarousel(
            rememberCarouselState { shown.size }, preferredItemWidth = 188.dp, modifier = Modifier.fillMaxWidth().height(172.dp),
            itemSpacing = 8.dp, contentPadding = PaddingValues(horizontal = Space.Gutter),
        ) { i ->
            val (kind, count) = shown.getOrNull(i) ?: return@HorizontalMultiBrowseCarousel
            val (fill, on) = colors[i % colors.size]
            val title = stringResource(kind.title)
            val label = "$title, ${trackCountLabel(count)}"
            val info = carouselItemDrawInfo
            Box(Modifier.fillMaxSize().maskClip(Radius.Panel).background(fill).clearAndSetSemantics { role = Role.Button; contentDescription = label }.pressable(scale = 0.98f) { onOpen(kind) }) {
                Glyph(kind.icon, Modifier.align(Alignment.TopEnd).offset(x = 18.dp, y = (-10).dp), tint = on.copy(alpha = 0.16f), size = 130.dp)
                Column(Modifier.align(Alignment.BottomStart).followMask(info).padding(16.dp)) {
                    Text(title, style = Type.Heading, color = on, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(trackCountLabel(count), style = Type.Label, color = on, maxLines = 1)
                }
            }
        }
    }
}

/** « Nouvelle playlist », et « Importer » sur le côté du même bouton. */
@Composable
internal fun PlaylistButtons(onNew: () -> Unit, onImport: () -> Unit) = SplitButtonLayout(
    modifier = Modifier.padding(start = Space.Gutter, bottom = 12.dp),
    leadingButton = {
        SplitButtonDefaults.LeadingButton(onNew, Modifier.heightIn(min = 52.dp)) {
            Glyph(R.drawable.ic_add_line, tint = Ink.ButtonText, size = 24.dp)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.new_playlist), style = Type.Button)
        }
    },
    trailingButton = {
        val label = stringResource(R.string.import_a_library)
        SplitButtonDefaults.TrailingButton(onImport, Modifier.heightIn(min = 52.dp).semantics { contentDescription = label }) { Glyph(R.drawable.ic_import_line, tint = Ink.ButtonText, size = 24.dp) }
    },
)

// --- Albums, playlists, listes ---

/**
 * En-tête d'une liste : sa pochette dans une forme, sur une autre plus grande qui tourne quand cette liste joue, un
 * titre géant, un énorme bouton lecture et ses voisins collés. [cover] reçoit une forme à remplir, pas un carré.
 */
@Composable
internal fun ExpressiveCollectionHeader(
    title: String, subtitle: String, chips: List<String>, turning: Boolean, canPlay: Boolean, onPlay: () -> Unit, onShuffle: () -> Unit,
    onSubtitleClick: (() -> Unit)? = null, cover: @Composable () -> Unit, extra: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val spin = rememberSpin(turning, periodMs = 40_000)
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.Gutter), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(272.dp), contentAlignment = Alignment.Center) {
            MorphingShape(MaterialShapes.SoftBurst, { scheme.primaryContainer }, Modifier.matchParentSize()) { spin.value }
            // Un peu agrandie : les coins ronds de la pochette d'origine restent hors de la forme.
            Box(Modifier.size(214.dp).clip(imageShape(title)), contentAlignment = Alignment.Center) { Box(Modifier.graphicsLayer { scaleX = 1.24f; scaleY = 1.24f }) { cover() } }
        }
        Text(title, style = Type.Hero, color = Ink.Primary, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 14.dp))
        if (subtitle.isNotBlank()) Text(
            subtitle, style = Type.Title, color = if (onSubtitleClick != null) Ink.Accent else Ink.Secondary, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp).then(if (onSubtitleClick != null) Modifier.pressable(onClick = onSubtitleClick) else Modifier),
        )
        if (chips.isNotEmpty()) Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips.forEach { MetaChip(it) } }
        PlayRow(canPlay, onPlay, onShuffle, Modifier.padding(top = 20.dp, bottom = 20.dp), extra)
    }
}

/** L'énorme bouton lecture, « aléatoire » collé à lui, puis les autres actions. */
@Composable
private fun PlayRow(canPlay: Boolean, onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier, extra: @Composable () -> Unit) =
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.LeadingButton(
                    onPlay, Modifier.heightIn(min = 76.dp), enabled = canPlay, shapes = SplitButtonDefaults.leadingButtonShapesFor(76.dp), contentPadding = PaddingValues(horizontal = 30.dp, vertical = 10.dp),
                ) {
                    Glyph(R.drawable.ic_play_fill, tint = androidx.compose.material3.LocalContentColor.current, size = 34.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.play_all), style = Type.Heading, maxLines = 1)
                }
            },
            trailingButton = {
                val label = stringResource(R.string.shuffle_play)
                SplitButtonDefaults.TrailingButton(
                    onShuffle, Modifier.heightIn(min = 76.dp).semantics { contentDescription = label }, enabled = canPlay, shapes = SplitButtonDefaults.trailingButtonShapesFor(76.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary),
                    contentPadding = PaddingValues(horizontal = 24.dp),
                ) { Glyph(R.drawable.ic_shuffle_line, tint = androidx.compose.material3.LocalContentColor.current, size = 30.dp) }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { extra() }
    }

// --- Artiste ---

/** En-tête d'un artiste : sa photo en très grand dans une forme, son nom par-dessus, et « Suivre » qui change de forme. */
@Composable
internal fun ExpressiveArtistHead(name: String, photo: String?, listeners: String, following: Boolean, turning: Boolean, topInset: androidx.compose.ui.unit.Dp, onFollow: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val spin = rememberSpin(turning, periodMs = 50_000)
    val haptics = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().padding(top = topInset), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(372.dp).clipToBounds(), contentAlignment = Alignment.Center) {
            MorphingShape(MaterialShapes.VerySunny, { scheme.primaryContainer }, Modifier.requiredSize(364.dp)) { spin.value }
            Box(Modifier.size(286.dp).clip(shapeFor(name).toShape()).background(Ink.FillStrong)) {
                AsyncImage(photo, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Text(
            name, style = Type.Hero.copy(fontSize = Type.Hero.fontSize * 1.4f, lineHeight = Type.Hero.lineHeight * 1.32f), color = Ink.Primary, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = Space.Gutter),
        )
        if (listeners.isNotBlank()) Text(listeners, style = Type.Label, color = Ink.Secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = Space.Gutter, vertical = 4.dp))
        ExactSize {
            ToggleButton(
                checked = following, onCheckedChange = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onFollow() }, modifier = Modifier.padding(top = 12.dp).heightIn(min = 56.dp),
                shapes = ToggleButtonDefaults.shapesFor(56.dp),
                colors = ToggleButtonDefaults.colors(containerColor = scheme.primary, contentColor = scheme.onPrimary, checkedContainerColor = scheme.secondaryContainer, checkedContentColor = scheme.onSecondaryContainer),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 10.dp),
            ) {
                Glyph(if (following) R.drawable.ic_check_line else R.drawable.ic_user_add_line, tint = androidx.compose.material3.LocalContentColor.current, size = 24.dp)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(if (following) R.string.following else R.string.follow), style = Type.Button)
            }
        }
    }
}
