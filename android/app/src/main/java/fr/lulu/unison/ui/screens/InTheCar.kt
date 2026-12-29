package fr.lulu.unison.ui.screens

import fr.lulu.unison.ui.components.SEGMENT_GAP
import fr.lulu.unison.ui.components.Spot
import fr.lulu.unison.ui.components.SegmentRow
import fr.lulu.unison.ui.components.ShapedIcon
import fr.lulu.unison.ui.theme.expressive
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.lulu.unison.R
import fr.lulu.unison.i18n.trn
import fr.lulu.unison.model.QueueItem
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.session.Cmd
import fr.lulu.unison.session.LinkStatus
import fr.lulu.unison.ui.AppViewModel
import fr.lulu.unison.ui.components.Cover
import fr.lulu.unison.ui.components.GlassButton
import fr.lulu.unison.ui.components.GlassPanel
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.IconBtn
import fr.lulu.unison.ui.components.PrimaryButton
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Radius
import fr.lulu.unison.ui.theme.Type

/** Nombre de favoris qu'un passager ajoute d'un coup. */
private const val FAVORITES = 20

/** Titres à suivre montrés ici ; toute la file est dans le lecteur. */
private const val NEXT = 5

/** Écran d'un passager : ce qu'il peut faire, et rien de ce qui est réservé au téléphone de la voiture. */
@Composable
fun InTheCar(vm: AppViewModel, hostName: String, onAdd: () -> Unit) {
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val status by vm.linkStatus.collectAsStateWithLifecycle()
    val listenHere by vm.listenHere.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (expressive) ShapedIcon(R.drawable.ic_car_fill, 92.dp) else Box(Modifier.size(56.dp).clip(CircleShape).background(Ink.Accent), contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_car_fill, tint = Ink.OnAccent, size = 30.dp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.youre_in_someones_car, hostName), style = Type.Heading, color = Ink.Primary)
            val others = snap.members.filter { !it.isHost && it.id != vm.myId }.joinToString { it.name }
            val line = when (val s = status) {
                LinkStatus.Connected -> if (others.isEmpty()) stringResource(R.string.connected) else stringResource(R.string.riding_with, others)
                is LinkStatus.Reconnecting -> stringResource(R.string.reconnecting_attempt, s.attempt)
                is LinkStatus.Lost -> s.reason
            }
            Text(line, style = Type.Body, color = if (status is LinkStatus.Lost) Ink.Danger else Ink.Secondary)
        }
    }
    snap.anchor.item?.let { item ->
        Spacer(Modifier.height(12.dp))
        GlassPanel(Modifier.fillMaxWidth(), padding = PaddingValues(12.dp)) {
            RideRow(item, snap, vm, cover = 56.dp) { IconBtn(R.drawable.ic_next_fill, stringResource(R.string.skip_to_next), { vm.send(Cmd.Skip) }, size = 52.dp, iconSize = 30.dp) }
        }
    }
    Spacer(Modifier.height(16.dp))
    PrimaryButton(stringResource(R.string.add_a_track), onAdd, Modifier.fillMaxWidth(), icon = R.drawable.ic_add_line)
    // Un fichier du téléphone ne se lit que sur ce téléphone.
    val picks = remember(favorites) { favorites.filterNot { it.id.startsWith("local:") }.take(FAVORITES) }
    if (picks.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        GlassButton(trn(R.plurals.add_my_first_favorites, picks.size), { vm.addAllToQueue(picks) }, Modifier.fillMaxWidth(), icon = R.drawable.ic_heart_fill)
    }
    if (snap.queue.isNotEmpty()) {
        Text(stringResource(R.string.up_next), style = Type.Heading, color = Ink.Primary, modifier = Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp))
        val next = snap.queue.take(NEXT)
        next.forEachIndexed { i, item ->
            val row = @Composable {
                RideRow(item, snap, vm, cover = if (expressive) 54.dp else 46.dp) {
                    if (item.addedBy == vm.myId) IconBtn(R.drawable.ic_close_line, stringResource(R.string.remove_from_queue), { vm.send(Cmd.Remove(item.uid)) }, tint = Ink.Tertiary)
                }
            }
            if (expressive) SegmentRow(Spot.of(i, next.size), Modifier.padding(bottom = SEGMENT_GAP)) { row() } else Box(Modifier.padding(horizontal = 4.dp, vertical = 7.dp)) { row() }
        }
    }
    Spacer(Modifier.height(20.dp))
    GlassPanel(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        Row(Modifier.fillMaxWidth().pressable(scale = 0.99f) { vm.setListenHere(!listenHere) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(if (listenHere) R.drawable.ic_headphone_fill else R.drawable.ic_headphone_line, tint = Ink.Primary, size = 22.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.listen_on_this_phone), style = Type.Row, color = Ink.Primary)
                Text(stringResource(R.string.with_headphones_for_example), style = Type.Caption, color = Ink.Tertiary)
            }
            Toggle(listenHere)
        }
    }
    Spacer(Modifier.height(20.dp))
    GlassButton(stringResource(R.string.leave_the_car), { leaving = true }, Modifier.fillMaxWidth(), icon = R.drawable.ic_exit_line, tint = Ink.Danger)
    if (leaving) Confirm(stringResource(R.string.leave_someones_car, hostName), stringResource(R.string.leave_the_car_detail), stringResource(R.string.leave), onDismiss = { leaving = false }) { leaving = false; vm.leave() }
}

@Composable
private fun RideRow(item: QueueItem, snap: SessionSnapshot, vm: AppViewModel, cover: Dp, action: @Composable () -> Unit) {
    val by = when (item.addedBy) {
        vm.myId -> stringResource(R.string.added_by_you)
        QueueItem.AUTO -> stringResource(R.string.radio)
        else -> snap.member(item.addedBy)?.let { stringResource(R.string.added_by, it.name) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Cover(item.track.cover, cover, shape = Radius.Control)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.track.title, style = Type.Row, color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(item.track.artist, by).joinToString(" • "), style = Type.Body, color = Ink.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        action()
    }
}
