package fr.lulu.unison.ui.screens

import androidx.compose.material3.toShape
import androidx.compose.material3.MaterialShapes
import fr.lulu.unison.ui.components.imageShape
import androidx.compose.material3.MaterialTheme
import fr.lulu.unison.ui.theme.expressive
import android.content.Intent
import android.content.res.Configuration
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.lulu.unison.BuildConfig
import fr.lulu.unison.R
import fr.lulu.unison.auto.CarRow
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.i18n.trn
import fr.lulu.unison.model.QueueItem
import fr.lulu.unison.model.TransportKind
import fr.lulu.unison.session.Cmd
import fr.lulu.unison.ui.AppViewModel
import fr.lulu.unison.ui.Busy
import fr.lulu.unison.ui.components.Avatar
import fr.lulu.unison.ui.components.Cover
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.IconBtn
import fr.lulu.unison.ui.components.PlayPauseButton
import fr.lulu.unison.ui.components.Spinner
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Radius
import fr.lulu.unison.ui.theme.Type
import kotlinx.coroutines.launch

/*
 * En Material 3 : mêmes places et mêmes tailles, couleurs de la pochette, fond toujours noir. Rien ne bouge pour
 * décorer : on ne distrait pas un conducteur.
 */

/** Aucun bouton n'est plus petit : ils se touchent sans viser, le téléphone posé sur un support. */
private val TOUCH = 76.dp
private val BIG = 92.dp
private val PLAY = 116.dp
private val Tile = RoundedCornerShape(24.dp)

/**
 * Le mode voiture : fond noir, écran toujours allumé, très gros boutons. Ni paroles, ni clavier, ni longue liste.
 * [onShare] passe par l'activité, qui demande d'abord les autorisations.
 */
@Composable
fun CarModeScreen(vm: AppViewModel, onShare: (TransportKind) -> Unit) {
    var inviting by rememberSaveable { mutableStateOf(false) }
    val wide = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    BackHandler { if (inviting) inviting = false else vm.setCarMode(false) }
    // Il capte aussi les touches : rien de l'app en dessous ne réagit.
    Box(Modifier.keepScreenOn().fillMaxSize().background(Color.Black).pointerInput(Unit) {}.windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (inviting) CarInvitation(vm, wide, onClose = { inviting = false })
        else {
            val pager = rememberPagerState { 2 }
            val scope = rememberCoroutineScope()
            fun turn(page: Int) { scope.launch { pager.animateScrollToPage(page) } }
            Column(Modifier.fillMaxSize()) {
                HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                    if (page == 0) CarPlayer(vm, wide, onInvite = {
                        inviting = true
                        if (vm.joinInfo.value == null) onShare(if (BuildConfig.FOSS) TransportKind.LAN else TransportKind.NEARBY)
                    })
                    else CarShortcuts(vm, wide, onPlayed = { turn(0) })
                }
                Dots(pager.currentPage) { turn(1 - pager.currentPage) }
            }
        }
    }
    val busy by vm.busy.collectAsStateWithLifecycle()
    (busy as? Busy.Failed)?.let { Alert(stringResource(R.string.that_didnt_work), it.message, onDismiss = { inviting = false; vm.dismissBusy() }) }
}

/** En petite fenêtre, sur le GPS : la pochette seule. Android ajoute les boutons quand on la touche. */
@Composable
fun CarCorner(vm: AppViewModel) {
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val covers by vm.playerCovers.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        Cover(covers.of(snap.anchor.item?.track), maxOf(maxWidth, maxHeight), shape = RectangleShape)
    }
}

@Composable
private fun Dots(page: Int, onTurn: () -> Unit) {
    val label = stringResource(if (page == 0) R.string.car_shortcuts else R.string.back_to_player)
    Row(
        Modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = label; role = Role.Button }.pressable(scale = 1f, onClick = onTurn),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(2) { Box(Modifier.size(width = if (it == page) 24.dp else 10.dp, height = 10.dp).clip(Radius.Pill).background(if (it == page) Ink.Primary else Ink.FillStrong)) }
    }
}

@Composable
private fun Round(icon: Int, label: String, size: Dp, iconSize: Dp, tint: Color = Ink.Primary, strong: Boolean = false, onClick: () -> Unit) =
    if (expressive) MaterialTheme.colorScheme.let { c ->
        IconBtn(icon, label, onClick, size = size, iconSize = iconSize, tint = if (strong) c.onPrimaryContainer else if (tint == Ink.Primary) c.onSurface else tint, background = if (strong) c.primaryContainer else c.surfaceContainerHighest)
    } else IconBtn(icon, label, onClick, size = size, iconSize = iconSize, tint = tint, background = Ink.Fill)

@Composable
private fun Header(content: @Composable () -> Unit, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { content() }
        Round(R.drawable.ic_close_line, stringResource(R.string.close), 64.dp, 28.dp, onClick = onClose)
    }
}

@Composable
private fun CarPlayer(vm: AppViewModel, wide: Boolean, onInvite: () -> Unit) {
    if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        CarCover(vm, Modifier.weight(0.42f).fillMaxHeight())
        Spacer(Modifier.width(28.dp))
        Column(Modifier.weight(0.58f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Header({ CarTitle(vm, TextAlign.Start) }) { vm.setCarMode(false) }
            Controls(vm, onInvite)
        }
    } else Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Header({ CarPill(vm, onInvite) }) { vm.setCarMode(false) }
        // La pochette prend ce qui reste : avec une grande police, c'est elle qui rétrécit, pas les boutons.
        CarCover(vm, Modifier.weight(1f).fillMaxWidth().padding(vertical = 14.dp))
        CarTitle(vm, TextAlign.Center)
        Controls(vm, onInvite, spread = false)
    }
}

@Composable
private fun ColumnScope.Controls(vm: AppViewModel, onInvite: () -> Unit, spread: Boolean = true) {
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val favorites by vm.favoriteIds.collectAsStateWithLifecycle()
    val track = snap.anchor.item?.track
    if (spread) Spacer(Modifier.weight(1f)) else Spacer(Modifier.height(20.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        Round(R.drawable.ic_prev_fill, stringResource(R.string.previous), BIG, 44.dp, strong = true) { vm.send(Cmd.Previous) }
        PlayPauseButton(
            snap.anchor.playing, buffering = player.buffering && snap.anchor.playing, onClick = vm::togglePlay,
            modifier = Modifier.size(PLAY).background(if (expressive) Ink.Accent else Ink.Primary, if (expressive) MaterialShapes.Cookie9Sided.toShape() else CircleShape), iconSize = 58.dp,
            tint = if (expressive) Ink.OnAccent else Color.Black,
            enabled = track != null || snap.queue.isNotEmpty(),
        )
        Round(R.drawable.ic_next_fill, stringResource(R.string.next_track_button), BIG, 44.dp, strong = true) { vm.send(Cmd.Skip) }
    }
    if (spread) Spacer(Modifier.weight(1f)) else Spacer(Modifier.height(20.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally)) {
        val fav = track != null && track.id in favorites
        Round(
            if (fav) R.drawable.ic_heart_fill else R.drawable.ic_heart_line, stringResource(if (fav) R.string.remove_from_favorites else R.string.add_to_favorites),
            TOUCH, 34.dp, tint = if (fav) Ink.Accent else Ink.Primary,
        ) { track?.let(vm::toggleFavorite) }
        Mic(vm)
        Round(R.drawable.ic_user_add_line, stringResource(R.string.invite), TOUCH, 34.dp, onClick = onInvite)
    }
    Spacer(Modifier.height(8.dp))
}

/** La reconnaissance vocale du téléphone écoute et rend un texte : Unison n'a pas besoin du micro. */
@Composable
private fun Mic(vm: AppViewModel) {
    val context = LocalContext.current
    val ask = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            // La langue choisie pour l'app peut différer de celle du téléphone.
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, context.resources.configuration.locales[0].toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PROMPT, tr(R.string.car_say_what))
    }
    if (remember { ask.resolveActivity(context.packageManager) } == null) return
    var wasPlaying by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        vm.playSpoken(result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull(), wasPlaying)
    }
    Round(R.drawable.ic_mic_fill, stringResource(R.string.car_ask), TOUCH, 34.dp) {
        wasPlaying = vm.snapshot.value.anchor.playing
        runCatching { launcher.launch(ask) }
    }
}

@Composable
private fun CarCover(vm: AppViewModel, modifier: Modifier) {
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val covers by vm.playerCovers.collectAsStateWithLifecycle()
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight, 420.dp)
        if (side >= 72.dp) Cover(covers.of(snap.anchor.item?.track), side, shape = if (expressive) imageShape(snap.anchor.item?.track?.id.orEmpty()) else Tile)
    }
}

@Composable
private fun CarTitle(vm: AppViewModel, align: TextAlign) {
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val player by vm.player.collectAsStateWithLifecycle()
    val item = snap.anchor.item
    Column(Modifier.fillMaxWidth()) {
        Text(
            item?.track?.title ?: stringResource(R.string.nothing_is_playing), style = Type.PlayerTitle.copy(fontSize = 30.sp, lineHeight = 36.sp),
            color = Ink.Primary, textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(),
        )
        val by = item?.addedBy?.takeIf { snap.shared && it != QueueItem.AUTO }?.let { snap.member(it)?.name }?.let { stringResource(R.string.added_by, it) }
        val error = player.error
        Text(
            error ?: listOfNotNull(item?.track?.artist, by).joinToString(" • "), style = Type.PlayerArtist.copy(fontSize = 19.sp, lineHeight = 26.sp),
            color = if (error != null) Ink.Danger else Ink.Secondary, textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CarPill(vm: AppViewModel, onInvite: () -> Unit) {
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    Row(
        Modifier.clip(Radius.Pill).background(Ink.Fill).then(if (snap.shared) Modifier.pressable(onClick = onInvite) else Modifier).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph(if (snap.shared) R.drawable.ic_group_fill else R.drawable.ic_car_fill, tint = if (snap.shared) Ink.Accent else Ink.Secondary, size = 22.dp)
        Spacer(Modifier.width(10.dp))
        Text(if (snap.shared) trn(R.plurals.n_passengers, snap.members.size - 1) else stringResource(R.string.car_mode), style = Type.Title, color = if (snap.shared) Ink.Primary else Ink.Secondary, maxLines = 1)
    }
}

/** Six raccourcis : un appui lance la musique. */
@Composable
private fun CarShortcuts(vm: AppViewModel, wide: Boolean, onPlayed: () -> Unit) {
    var rows by remember { mutableStateOf<List<CarRow>?>(null) }
    LaunchedEffect(Unit) { rows = vm.carShortcuts() }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Header({ Text(stringResource(R.string.car_start), style = Type.Heading.copy(fontSize = 28.sp, lineHeight = 34.sp), color = Ink.Primary) }) { vm.setCarMode(false) }
        val list = rows ?: return@Column
        if (list.isEmpty()) {
            Text(stringResource(R.string.car_nothing_yet), style = Type.Title, color = Ink.Secondary, modifier = Modifier.padding(top = 24.dp))
            return@Column
        }
        val columns = if (wide) 3 else 2
        Column(Modifier.weight(1f).padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(6 / columns) { line ->
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(columns) { i ->
                        val row = list.getOrNull(line * columns + i)
                        if (row == null) Spacer(Modifier.weight(1f)) else Shortcut(row, wide, Modifier.weight(1f).fillMaxHeight()) { vm.playShortcut(row.id); onPlayed() }
                    }
                }
            }
        }
    }
}

@Composable
private fun Shortcut(row: CarRow, wide: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val fill = if (expressive) MaterialTheme.colorScheme.surfaceContainerHighest else Ink.Fill
    val shape = if (expressive) imageShape(row.title) else Radius.Item
    BoxWithConstraints(modifier.clip(Tile).background(fill).semantics(mergeDescendants = true) { role = Role.Button }.pressable(scale = 0.97f, onClick = onClick).padding(12.dp), contentAlignment = Alignment.Center) {
        val name = @Composable { align: TextAlign, lines: Int -> Text(row.title, style = Type.Title, color = Ink.Primary, textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis) }
        val height = maxHeight
        if (wide) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Cover(row.cover, minOf(height, 96.dp), shape = shape)
            Spacer(Modifier.width(14.dp))
            name(TextAlign.Start, 2)
        } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.weight(1f, fill = false), contentAlignment = Alignment.Center) { Cover(row.cover, minOf(maxHeight, maxWidth, 132.dp), shape = shape) }
            Spacer(Modifier.height(10.dp))
            name(TextAlign.Center, 1)
        }
    }
}

/** Le QR code en grand, à montrer aux passagers à l'arrêt, et ceux qui sont déjà montés. */
@Composable
private fun CarInvitation(vm: AppViewModel, wide: Boolean, onClose: () -> Unit) {
    val info by vm.joinInfo.collectAsStateWithLifecycle()
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val code = @Composable { modifier: Modifier ->
        val shown = info
        Box(modifier.aspectRatio(1f).clip(Tile).background(if (shown == null) Ink.Fill else Color.White), contentAlignment = Alignment.Center) {
            if (shown == null) Spinner(size = 44.dp)
            else Image(remember(shown) { qrBitmap(shown.toUri(), margin = 3).asImageBitmap() }, stringResource(R.string.session_qr_code), Modifier.fillMaxSize())
        }
    }
    val aboard = @Composable {
        Text(stringResource(R.string.car_invite_title), style = Type.Heading, color = Ink.Primary, modifier = Modifier.padding(vertical = 14.dp))
        snap.members.filterNot { it.isHost }.take(4).forEach { m ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(Tile).background(Ink.Fill).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(m.name, m.color, size = 44.dp)
                Spacer(Modifier.width(16.dp))
                Text(stringResource(R.string.is_aboard, m.name), style = Type.Title, color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    val title = @Composable { Text(stringResource(R.string.car_get_in), style = Type.Heading.copy(fontSize = 28.sp, lineHeight = 34.sp), color = Ink.Primary) }
    if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
        code(Modifier.fillMaxHeight())
        Spacer(Modifier.width(28.dp))
        Column(Modifier.weight(1f)) { Header(title, onClose); aboard() }
    } else Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Header(title, onClose)
        Spacer(Modifier.height(20.dp))
        code(Modifier.fillMaxWidth())
        aboard()
    }
}
