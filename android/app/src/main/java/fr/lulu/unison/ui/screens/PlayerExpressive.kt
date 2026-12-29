package fr.lulu.unison.ui.screens

import fr.lulu.unison.ui.components.BarText
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.IconToggleButtonShapes
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.model.RepeatMode
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.model.Track
import fr.lulu.unison.session.Cmd
import fr.lulu.unison.ui.AppViewModel
import fr.lulu.unison.ui.LocalDownloads
import fr.lulu.unison.ui.LocalReduceMotion
import fr.lulu.unison.ui.components.Cover
import fr.lulu.unison.ui.components.DownloadBadge
import fr.lulu.unison.ui.components.ExactSize
import fr.lulu.unison.ui.components.ExpressivePlayButton
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.IconBtn
import fr.lulu.unison.ui.components.MorphingShape
import fr.lulu.unison.ui.components.PlayPauseIcon
import fr.lulu.unison.ui.components.RollingText
import fr.lulu.unison.ui.components.imageShape
import fr.lulu.unison.ui.components.rememberSpin
import fr.lulu.unison.ui.components.waveSpeed
import fr.lulu.unison.ui.kawarp.rememberPowerSave
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Type

/* Le lecteur, version Material 3 Expressive : mêmes commandes et mêmes gestes que l'autre, dessinés autrement. */

/** Les grandes formes du décor, derrière la pochette : plus piquantes qu'elle, pour qu'on les distingue. */
private val DecorShapes by lazy {
    listOf(MaterialShapes.SoftBurst, MaterialShapes.VerySunny, MaterialShapes.Cookie12Sided, MaterialShapes.Burst, MaterialShapes.SoftBoom, MaterialShapes.Clover8Leaf)
}

/** Décor du lecteur : deux formes géantes qui tournent en sens contraire et se transforment à chaque titre. */
@Composable
internal fun PlayerDecor(track: Track?, playing: Boolean, animated: Boolean, art: ArtPlace, visible: () -> Float) {
    val key = track?.id.orEmpty().hashCode()
    val spin = rememberSpin(playing && animated, periodMs = 60_000)
    val scheme = MaterialTheme.colorScheme
    val back = animateColorAsState(scheme.primaryContainer, tween(700), label = "grande forme")
    val front = animateColorAsState(scheme.tertiaryContainer, tween(700), label = "petite forme")
    val density = LocalDensity.current
    val side = with(density) { art.art.width.toDp() }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = visible(); val s = 0.7f + 0.3f * visible(); scaleX = s; scaleY = s }) {
        @Composable
        fun place(size: Dp, dx: Dp, dy: Dp) = Modifier.graphicsLayer {
            translationX = art.art.center.x - size.toPx() / 2 + dx.toPx()
            translationY = art.art.center.y - size.toPx() / 2 + dy.toPx()
        }.size(size)
        // Un peu remontée, pour ne pas passer derrière le titre ; l'autre reste en haut, loin du cœur et du menu.
        Box(place(side * 1.2f, 0.dp, side * -0.08f)) { MorphingShape(DecorShapes[key.mod(DecorShapes.size)], { back.value }, Modifier.fillMaxSize()) { -spin.value } }
        Box(place(side * 0.44f, side * 0.40f, side * -0.42f)) { MorphingShape(DecorShapes[(key / 7 + 3).mod(DecorShapes.size)], { front.value }, Modifier.fillMaxSize()) { spin.value * 2 } }
    }
}

/** Barre de progression ondulée : la vague avance avec la musique, s'aplatit en pause et sous le doigt. */
@Composable
internal fun WavySeek(fraction: () -> Float, playing: Boolean, dragging: Boolean) {
    val calm = LocalReduceMotion.current || rememberPowerSave()
    val flat by rememberUpdatedState(!playing || dragging || calm)
    val now by rememberUpdatedState(fraction)
    val grip by animateFloatAsState(if (dragging) 1f else 0f, if (calm) snap() else spring(dampingRatio = 0.45f, stiffness = 500f), label = "poignée")
    val scheme = MaterialTheme.colorScheme
    val stroke = with(LocalDensity.current) { Stroke(8.dp.toPx(), cap = StrokeCap.Round) }
    // Gardés d'une composition à l'autre : une lambda neuve relancerait la vague.
    val progress = remember { { now() } }
    val amplitude = remember { { p: Float -> if (flat || p <= 0.01f || p >= 0.99f) 0f else 1f } }
    Box(Modifier.fillMaxWidth().height(36.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        LinearWavyProgressIndicator(
            progress = progress, modifier = Modifier.fillMaxWidth().height(20.dp),
            color = scheme.primary, trackColor = scheme.surfaceContainerHighest, stroke = stroke, trackStroke = stroke,
            gapSize = 8.dp, stopSize = 4.dp, amplitude = amplitude, wavelength = 44.dp, waveSpeed = waveSpeed(flat, 26.dp),
        )
        Canvas(Modifier.fillMaxSize()) {
            val w = (6.dp + 2.dp * grip).toPx()
            val h = (26.dp + 10.dp * grip).toPx()
            val x = (size.width * now()).coerceIn(w / 2, size.width - w / 2)
            // Le trait garde un espace net de chaque côté de la poignée, comme le curseur Material.
            drawRoundRect(Ink.Canvas, Offset(x - w / 2 - 4.dp.toPx(), (size.height - h) / 2), Size(w + 8.dp.toPx(), h), CornerRadius(w))
            drawRoundRect(scheme.primary, Offset(x - w / 2, (size.height - h) / 2), Size(w, h), CornerRadius(w))
        }
    }
}

private val KeyHeight = 92.dp

/** Les cinq commandes en un groupe de boutons : celui qu'on presse s'élargit, ses voisins s'écrasent. */
@Composable
internal fun ExpressiveTransport(vm: AppViewModel, snap: SessionSnapshot, buffering: Boolean, modifier: Modifier = Modifier) {
    val has = snap.anchor.item != null
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val sources = remember { List(5) { MutableInteractionSource() } }
    val round = RoundedCornerShape(50)
    val pressed = RoundedCornerShape(18.dp)
    val modeColors = IconButtonDefaults.filledIconToggleButtonColors(
        containerColor = scheme.surfaceContainerHigh, contentColor = scheme.onSurfaceVariant,
        checkedContainerColor = scheme.tertiary, checkedContentColor = scheme.onTertiary,
    )
    val skipColors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer)

    val shuffle = stringResource(if (snap.shuffle) R.string.turn_off_shuffle else R.string.turn_on_shuffle)
    val repeat = stringResource(R.string.repeat)
    val previous = stringResource(R.string.previous)
    val next = stringResource(R.string.next_track_button)
    val play = stringResource(if (snap.anchor.playing) R.string.pause else R.string.play_button_description)
    ExactSize {
        ButtonGroup(
            overflowIndicator = {}, modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp), expandedRatio = 0.22f,
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            @Composable
            fun mode(icon: Int, label: String, on: Boolean, source: MutableInteractionSource, m: Modifier, onClick: () -> Unit) = FilledIconToggleButton(
                checked = on, onCheckedChange = { haptics.performHapticFeedback(if (on) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn); onClick() },
                shapes = IconToggleButtonShapes(round, pressed, RoundedCornerShape(20.dp)), modifier = m.height(KeyHeight).semantics { contentDescription = label },
                colors = modeColors, interactionSource = source,
            ) { Glyph(icon, tint = if (on) scheme.onTertiary else scheme.onSurfaceVariant, size = 24.dp) }

            @Composable
            fun skip(icon: Int, label: String, source: MutableInteractionSource, m: Modifier, onClick: () -> Unit) = FilledTonalIconButton(
                onClick, shapes = IconButtonShapes(round, pressed), modifier = m.height(KeyHeight).semantics { contentDescription = label },
                enabled = has, colors = skipColors, interactionSource = source,
            ) { Glyph(icon, tint = scheme.onSecondaryContainer, size = 36.dp) }

            customItem({ mode(R.drawable.ic_shuffle_line, shuffle, snap.shuffle, sources[0], Modifier.weight(0.72f).animateWidth(sources[0]), vm::toggleShuffle) }, {})
            customItem({ skip(R.drawable.ic_prev_fill, previous, sources[1], Modifier.weight(1f).animateWidth(sources[1])) { vm.send(Cmd.Previous) } }, {})
            customItem({
                // La touche dominante : ronde à l'arrêt, elle devient un carré arrondi quand la musique part.
                FilledIconToggleButton(
                    checked = snap.anchor.playing, onCheckedChange = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); vm.togglePlay() },
                    shapes = IconToggleButtonShapes(round, pressed, RoundedCornerShape(30.dp)), enabled = has || snap.queue.isNotEmpty(),
                    modifier = Modifier.weight(1.6f).animateWidth(sources[2]).height(KeyHeight).semantics { contentDescription = play },
                    colors = IconButtonDefaults.filledIconToggleButtonColors(
                        containerColor = scheme.primary, contentColor = scheme.onPrimary, checkedContainerColor = scheme.primary, checkedContentColor = scheme.onPrimary,
                    ),
                    interactionSource = sources[2],
                ) { PlayPauseIcon(snap.anchor.playing, buffering, scheme.onPrimary, 52.dp) }
            }, {})
            customItem({ skip(R.drawable.ic_next_fill, next, sources[3], Modifier.weight(1f).animateWidth(sources[3])) { vm.send(Cmd.Skip) } }, {})
            customItem({
                mode(
                    if (snap.repeat == RepeatMode.ONE) R.drawable.ic_repeat_one_line else R.drawable.ic_repeat_line, repeat,
                    snap.repeat != RepeatMode.OFF, sources[4], Modifier.weight(0.72f).animateWidth(sources[4]),
                ) { vm.cycleRepeat(snap.repeat) }
            }, {})
        }
    }
}

/** Passe au mode de répétition suivant, et le dit. */
internal fun AppViewModel.cycleRepeat(from: RepeatMode) {
    val next = from.next()
    send(Cmd.SetRepeat(next))
    toast(when (next) { RepeatMode.OFF -> tr(R.string.repeat_off); RepeatMode.ALL -> tr(R.string.repeat_queue); RepeatMode.ONE -> tr(R.string.repeat_this_track) })
}

/** Un des boutons connectés du bas du lecteur ; [index] sur [count] règle ses coins. */
@Composable
internal fun ExpressivePlayerTab(@DrawableRes icon: Int, label: String, active: Boolean, index: Int, count: Int, modifier: Modifier, onClick: () -> Unit) = ExactSize {
    val scheme = MaterialTheme.colorScheme
    ToggleButton(
        checked = active, onCheckedChange = { onClick() }, modifier = modifier.height(60.dp),
        shapes = when (index) {
            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
            count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
        },
        colors = ToggleButtonDefaults.colors(
            containerColor = scheme.surfaceContainerHigh, contentColor = scheme.onSurfaceVariant,
            checkedContainerColor = scheme.primary, checkedContentColor = scheme.onPrimary,
        ),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
    ) {
        val color = if (active) scheme.onPrimary else scheme.onSurfaceVariant
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Glyph(icon, tint = color, size = 22.dp)
            Spacer(Modifier.height(2.dp))
            BarText { RollingText(label, style = Type.Caption, color = color, maxLines = 1) }
        }
    }
}

/** Mini-lecteur : pilule pleine aux couleurs de la pochette, qui tourne dans sa forme ; la progression ondule autour du bouton. */
@Composable
internal fun ExpressiveMiniPlayer(vm: AppViewModel, track: Track, onOpen: Modifier) {
    val player by vm.player.collectAsStateWithLifecycle()
    val playing by vm.playing.collectAsStateWithLifecycle()
    val riding by vm.riding.collectAsStateWithLifecycle()
    val covers by vm.playerCovers.collectAsStateWithLifecycle()
    val position = rememberPositionState(vm, 250)
    val duration by rememberUpdatedState(rememberDuration(vm))
    val spin = rememberSpin(playing, periodMs = 16_000)
    val scheme = MaterialTheme.colorScheme
    val ink = scheme.onPrimaryContainer
    val calm = LocalReduceMotion.current || rememberPowerSave()
    Row(Modifier.fillMaxSize().then(onOpen).padding(start = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        // Le calque tourne, l'image tourne d'autant en sens inverse : seule la forme bouge.
        val shape = imageShape(track.id)
        Box(Modifier.size(50.dp).graphicsLayer { rotationZ = spin.value; this.shape = shape; clip = true }, contentAlignment = Alignment.Center) {
            Box(Modifier.graphicsLayer { rotationZ = -spin.value; scaleX = 1.2f; scaleY = 1.2f }) { Cover(covers.of(track).orEmpty(), 50.dp, shape = RoundedCornerShape(0.dp)) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BarText { Text(track.title, style = Type.Title, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            BarText { Row(verticalAlignment = Alignment.CenterVertically) {
                if (player.error == null) DownloadBadge(LocalDownloads.current[track.id])
                Text(player.error ?: track.artist, style = Type.Label, color = if (player.error != null) scheme.error else ink.copy(alpha = 0.86f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            } }
        }
        // Passager d'une voiture : la pause est au téléphone de la voiture.
        if (!riding) Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
            val progress = remember { { if (duration > 0) (position.value.toFloat() / duration).coerceIn(0f, 1f) else 0f } }
            val flat by rememberUpdatedState(!playing || calm)
            val amplitude = remember { { _: Float -> if (flat) 0f else 1f } }
            CircularWavyProgressIndicator(
                progress = progress, modifier = Modifier.size(54.dp).clearAndSetSemantics {}, amplitude = amplitude,
                color = ink, trackColor = ink.copy(alpha = 0.24f), waveSpeed = waveSpeed(flat, WavyProgressIndicatorDefaults.CircularWavelength),
            )
            ExpressivePlayButton(
                playing, player.buffering && playing, stringResource(if (playing) R.string.pause else R.string.play_button_description), vm::togglePlay, Modifier.size(38.dp), 24.dp, container = ink, icon = scheme.primaryContainer,
            )
        }
        IconBtn(R.drawable.ic_next_fill, stringResource(R.string.next_track_button), { vm.send(Cmd.Skip) }, iconSize = 28.dp, tint = ink)
    }
}

/** D'où vient la musique, dans une pastille pleine. */
internal fun Modifier.originPill(color: Color): Modifier = clip(RoundedCornerShape(50)).background(color)
