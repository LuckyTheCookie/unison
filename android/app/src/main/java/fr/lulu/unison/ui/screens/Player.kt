package fr.lulu.unison.ui.screens

import fr.lulu.unison.ui.theme.expressive
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.library.LocalTrackId
import fr.lulu.unison.i18n.Texts
import fr.lulu.unison.lyrics.LyricLanguage
import fr.lulu.unison.lyrics.Lyrics
import fr.lulu.unison.model.Track
import fr.lulu.unison.session.Cmd
import fr.lulu.unison.ui.ArtSlides
import fr.lulu.unison.ui.AppViewModel
import fr.lulu.unison.ui.ArtLayout
import fr.lulu.unison.ui.LocalDownloads
import fr.lulu.unison.ui.LocalNav
import fr.lulu.unison.ui.LocalReduceMotion
import fr.lulu.unison.ui.LyricsUi
import fr.lulu.unison.ui.TranslationUi
import fr.lulu.unison.ui.components.Chip
import fr.lulu.unison.ui.components.DownloadBadge
import fr.lulu.unison.ui.components.ExplicitBadge
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.HeartButton
import fr.lulu.unison.ui.components.IconBtn
import fr.lulu.unison.ui.components.Notice
import fr.lulu.unison.ui.components.Spinner
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.kawarp.KawarpBackground
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Motion
import fr.lulu.unison.ui.theme.Radius
import fr.lulu.unison.ui.theme.Type
import kotlinx.coroutines.launch

enum class PlayerPage { Art, Lyrics, Queue }

private val HANDLE = 32.dp
private val HEADER = 68.dp
private val THUMB = 52.dp
private val SIDE = 24.dp

/** Place gardée pour la ligne chantée, même absente : la pochette ne change pas de taille quand elle arrive. */
private val STRIP = 34.dp

/** Lecteur plein écran : pochette, paroles ou file, avec les commandes toujours sous le pouce. */
@Composable
fun PlayerScreen(vm: AppViewModel, page: PlayerPage, onPage: (PlayerPage) -> Unit, onClose: () -> Unit, gesturing: Boolean = false) {
    val nav = LocalNav.current
    val reduce = LocalReduceMotion.current
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val track = snap.anchor.item?.track
    val sleepLabel = rememberSleepLabel(vm)
    val riding by vm.riding.collectAsStateWithLifecycle()
    var sleepOpen by remember { mutableStateOf(false) }
    if (sleepOpen) SleepTimerSheet(vm, onDismiss = { sleepOpen = false })
    val remoteTarget by vm.remoteTarget.collectAsStateWithLifecycle()
    var devicesOpen by remember { mutableStateOf(false) }
    if (devicesOpen) DeviceSheet(vm, onDismiss = { devicesOpen = false })
    var menu by remember { mutableStateOf<Track?>(null) }
    menu?.let {
        TrackMenu(
            it, vm, onDismiss = { menu = null }, inPlayer = true, sleepLabel = sleepLabel?.let { stringResource(R.string.stops, it) },
            // Le minuteur ne sert qu'en écoute seul : à plusieurs, une pause concernerait tout le monde.
            onSleepTimer = if (snap.shared) null else ({ sleepOpen = true }),
        )
    }

    val art = page == PlayerPage.Art
    // De 0 (pochette) à 1 (vignette de l'en-tête) ; lu au placement et au dessin seulement.
    val shrink = animateFloatAsState(if (art) 0f else 1f, if (reduce) snap() else spring(dampingRatio = 0.9f, stiffness = 380f), label = "vignette")
    val covers by vm.playerCovers.collectAsStateWithLifecycle()
    val cover = covers.of(track)
    val waiting = covers.waiting(track)
    var sharp by remember(cover, waiting) { mutableStateOf(waiting || knownSharp(cover)) }
    var titleHeight by remember { mutableIntStateOf(0) }
    var controlsHeight by remember { mutableIntStateOf(0) }

    // Le glisser vers le bas (qui abaisse le lecteur en suivant le doigt) est géré par PlayerSheet.
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink.Canvas)) {
        // Tant que le lecteur bouge (glisser, retour), le fond se fige : chaque image du geste reste fluide.
        KawarpBackground(
            rememberBackdropCover(covers, track), Modifier.fillMaxSize(), dim = if (art) 0.22f else 0.42f,
            maxBrightness = if (art) 0.34f else 0.26f, animated = settings.animatedBackground && !gesturing,
        )
        val density = LocalDensity.current
        val statusBar = WindowInsets.statusBars.getTop(density)
        val navBar = WindowInsets.navigationBars.getBottom(density)
        val (full, card) = remember(density, constraints, statusBar, navBar, titleHeight, controlsHeight, settings.fullCover, expressive) {
            fun place(sharp: Boolean) = with(density) { artPlace(constraints.maxWidth, constraints.maxHeight - navBar - controlsHeight - titleHeight, statusBar, sharp, settings.fullCover) }
            place(true) to place(false)
        }
        // De 0 (carte) à 1 (bord à bord).
        val veil by animateFloatAsState(if (full.full && sharp) 1f else 0f, if (reduce) snap() else tween(Motion.Page), label = "voile")
        val decor by remember { derivedStateOf { veil < 1f } }
        val slides = remember(snap, covers) { ArtSlides.of(snap, covers) }
        if (controlsHeight > 0 && titleHeight > 0 && slides != null) {
            if (expressive && decor) PlayerDecor(track, snap.anchor.playing, settings.animatedBackground && !gesturing, card) { (1f - shrink.value.coerceIn(0f, 1f)) * (1f - veil) }
            PlayerArt(
                slides = slides,
                latest = { ArtSlides.of(vm.snapshot.value, vm.playerCovers.value) },
                playing = snap.anchor.playing,
                previousRestarts = vm::previousRestarts,
                canGoBack = !riding,
                full = full,
                card = card,
                shrink = shrink,
                compact = !art,
                onNext = { vm.send(Cmd.Skip) },
                onPrevious = { vm.send(Cmd.Previous) },
                onSeekBy = vm::seekBy,
                onMenu = { menu = track },
                onQueue = { onPage(PlayerPage.Queue) },
                onExpand = { onPage(PlayerPage.Art) },
                onSharp = { sharp = it },
            )
        }
        // Voile sous l'heure et l'origine : le même pour toutes les pochettes, en dégradé doux jusqu'en bas.
        Box(
            Modifier.fillMaxWidth().height(with(density) { statusBar.toDp() } + 170.dp)
                .graphicsLayer { alpha = veil * (1f - shrink.value.coerceIn(0f, 1f)) }
                .background(Veil),
        )

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Handle(onClose)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(
                    page, transitionSpec = { fadeIn(tween(Motion.Page, easing = Motion.Ease)) togetherWith fadeOut(tween(Motion.Fast)) }, label = "page",
                ) { p ->
                    if (p == PlayerPage.Art) {
                        Origin(vm, sleepLabel, onTimer = { sleepOpen = true }, onOpenPlace = onClose)
                    } else {
                        Column(Modifier.fillMaxSize()) {
                            // La pochette se range à gauche de cette ligne (voir artPlace).
                            Box(Modifier.fillMaxWidth().height(HEADER).padding(start = SIDE + THUMB + 14.dp, end = 12.dp), contentAlignment = Alignment.CenterStart) {
                                track?.let { TitleRow(it, vm, Type.Title, Type.Body, onMenu = { menu = track }, onLeave = onClose) }
                            }
                            if (p == PlayerPage.Lyrics) LyricsPage(vm) else QueuePage(vm, snap)
                        }
                    }
                }
            }

            AnimatedVisibility(
                art && track != null,
                enter = fadeIn(tween(Motion.Page)) + expandVertically(tween(Motion.Page, easing = Motion.Ease)),
                exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Page, easing = Motion.Ease)),
            ) {
                Box(Modifier.onSizeChanged { titleHeight = it.height }.padding(start = SIDE, end = SIDE - 6.dp)) {
                    track?.let { TitleRow(it, vm, Type.PlayerTitle, Type.PlayerArtist, onMenu = { menu = track }, onLeave = onClose) }
                }
            }
            // Paroles « en petit » : la ligne chantée, au-dessus de la barre, quand la pochette est affichée.
            val lyricsUi by vm.lyrics.collectAsStateWithLifecycle()
            val strip = (lyricsUi as? LyricsUi.Ready)?.takeIf { it.trackId == track?.id && it.lyrics.synced && it.lyrics.lines.isNotEmpty() }?.lyrics
            AnimatedVisibility(
                art && strip != null,
                enter = fadeIn(tween(Motion.Slow)) + expandVertically(tween(Motion.Slow, easing = Motion.Ease)),
                exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Slow, easing = Motion.Ease)),
            ) {
                strip?.let { LyricStrip(it, vm, onOpen = { onPage(PlayerPage.Lyrics) }, modifier = Modifier.padding(horizontal = SIDE).padding(top = 10.dp)) }
            }
            Column(Modifier.onSizeChanged { controlsHeight = it.height }) {
                // Sur un grand écran, les commandes prennent un peu d'air plutôt que de laisser un vide sous la pochette.
                val air = ((this@BoxWithConstraints.maxHeight - 780.dp) / 8).coerceIn(0.dp, 14.dp)
                SeekBar(vm, Modifier.padding(horizontal = SIDE).padding(top = 10.dp + air / 2))
                Transport(vm, snap, Modifier.padding(top = 6.dp + air, bottom = 10.dp + air))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(if (expressive) ButtonGroupDefaults.ConnectedSpaceBetween else 4.dp)) {
                    val tab = Modifier.weight(1f)
                    fun toggle(p: PlayerPage) = onPage(if (page == p) PlayerPage.Art else p)
                    PlayerTab(if (page == PlayerPage.Lyrics) R.drawable.ic_lyrics_fill else R.drawable.ic_lyrics_line, stringResource(R.string.lyrics), page == PlayerPage.Lyrics, tab, index = 0) { toggle(PlayerPage.Lyrics) }
                    PlayerTab(
                        if (snap.shared) R.drawable.ic_group_fill else R.drawable.ic_group_line, if (snap.shared) stringResource(R.string.group_of, snap.members.size) else stringResource(R.string.tab_together),
                        snap.shared && expressive, tab, tint = Ink.Accent.takeIf { snap.shared }, index = 1, onClick = nav.together,
                    )
                    PlayerTab(
                        if (remoteTarget != null) R.drawable.ic_headphone_fill else R.drawable.ic_headphone_line, stringResource(R.string.device),
                        remoteTarget != null && expressive, tab, tint = Ink.Accent.takeIf { remoteTarget != null }, index = 2,
                    ) { devicesOpen = true }
                    PlayerTab(R.drawable.ic_queue_line, stringResource(R.string.queue), page == PlayerPage.Queue, tab, index = 3) { toggle(PlayerPage.Queue) }
                }
            }
        }
    }
}

/** Garde l'origine lisible sur une pochette blanche. */
private val OriginShadow = Shadow(Color.Black.copy(alpha = 0.5f), blurRadius = 10f)

private val Veil = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.55f), 0.3f to Color.Black.copy(alpha = 0.53f), 0.52f to Color.Black.copy(alpha = 0.46f),
    0.7f to Color.Black.copy(alpha = 0.26f), 0.86f to Color.Black.copy(alpha = 0.08f), 1f to Color.Transparent,
)

/** Place de la pochette dans une fenêtre large de [width] px ; [controlsTop] : le haut du titre. */
private fun Density.artPlace(width: Int, controlsTop: Int, statusBar: Int, sharp: Boolean, wanted: Boolean): ArtPlace {
    val top = controlsTop - STRIP.toPx()
    val thumbTop = statusBar + (HANDLE + (HEADER - THUMB) / 2).toPx()
    val thumb = Rect(Offset(SIDE.toPx(), thumbTop), Size(THUMB.toPx(), THUMB.toPx()))
    val full = ArtLayout.fullHeight(width.toDp().value, top.toDp().value, sharp, wanted)
    if (full != null) return ArtPlace(true, Rect(0f, 0f, width.toFloat(), full.dp.toPx()), thumb)
    // En carte : un carré centré entre l'origine et le titre.
    val from = statusBar + (HANDLE + 40.dp).toPx()
    // Les formes de l'habillage Material 3 ont des creux : la pochette peut aller plus près des bords.
    val side = minOf(width - (if (expressive) SIDE else SIDE * 2).toPx(), top - from - 16.dp.toPx()).coerceAtLeast(0f)
    return ArtPlace(false, Rect(Offset((width - side) / 2, from + (top - from - side) / 2), Size(side, side)), thumb)
}

/** Poignée du haut : le lecteur se tire vers le bas, ou se réduit en la touchant. */
@Composable
private fun Handle(onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(HANDLE), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(width = 96.dp, height = HANDLE).semantics { contentDescription = tr(R.string.collapse); role = Role.Button }.pressable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(width = 40.dp, height = 5.dp).clip(Radius.Pill).background(Color.White.copy(alpha = 0.6f))) }
    }
}

/** D'où vient la musique, puis ce qui est en cours : minuteur, lecture sur un autre appareil. */
@Composable
private fun Origin(vm: AppViewModel, sleepLabel: String?, onTimer: () -> Unit, onOpenPlace: () -> Unit) {
    val nav = LocalNav.current
    val origin by vm.playOrigin.collectAsStateWithLifecycle()
    val devices by vm.remoteDevices.collectAsStateWithLifecycle()
    val target by vm.remoteTarget.collectAsStateWithLifecycle()
    val open: (() -> Unit)? = when {
        origin.session -> nav.together
        origin.place != null -> ({ if (nav.openPlace(origin.place!!)) onOpenPlace() })
        else -> null
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = SIDE), horizontalAlignment = Alignment.CenterHorizontally) {
        if (origin.label.isNotEmpty()) Row(
            (if (expressive) Modifier.originPill(Ink.FillStrong) else Modifier).then(if (open != null) Modifier.clip(Radius.Pill).semantics { role = Role.Button }.pressable(onClick = open) else Modifier).padding(horizontal = if (expressive) 16.dp else 12.dp, vertical = if (expressive) 8.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(origin.label, style = if (expressive) Type.Label else Type.Label.copy(shadow = OriginShadow), color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (open != null) Glyph(R.drawable.ic_right_line, tint = Ink.Primary, size = 16.dp)
        }
        if (sleepLabel != null) Text(
            stringResource(R.string.stops, sleepLabel), style = Type.Caption, color = Ink.Accent, maxLines = 1,
            modifier = Modifier.clip(Radius.Pill).semantics { role = Role.Button }.pressable(onClick = onTimer).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 12.dp, vertical = 4.dp),
        )
        devices.firstOrNull { it.id == target }?.let { Text(stringResource(R.string.on_device, it.name), style = Type.Caption, color = Ink.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp).clip(Radius.Pill).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 12.dp, vertical = 4.dp)) }
    }
}

/** Titre et artiste, cœur et menu. Toucher l'artiste ouvre sa page. */
@Composable
private fun TitleRow(track: Track, vm: AppViewModel, title: TextStyle, artist: TextStyle, onMenu: () -> Unit, onLeave: () -> Unit) {
    val nav = LocalNav.current
    val favorites by vm.favoriteIds.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    val hasPage = track.artist.isNotBlank() && !LocalTrackId.isLocal(track.id)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            // Un titre trop long défile ; avec « Réduire les animations », il est coupé.
            Text(
                track.title, style = title, color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = if (LocalReduceMotion.current) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE, repeatDelayMillis = 3_000, initialDelayMillis = 2_000),
            )
            Row(
                if (!hasPage) Modifier else Modifier.semantics(mergeDescendants = true) { role = Role.Button }
                    .pressable(onLongClick = null) {
                        if (searching) return@pressable
                        searching = true
                        // Si le lecteur se ferme avant la réponse, la recherche s'arrête et rien ne s'ouvre.
                        scope.launch {
                            try { vm.findArtist(track)?.let { nav.artist(it); onLeave() } } finally { searching = false }
                        }
                    }.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DownloadBadge(LocalDownloads.current[track.id], size = 16.dp)
                if (track.explicit) ExplicitBadge()
                Text(track.artist, style = artist, color = Ink.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (hasPage) Glyph(R.drawable.ic_right_line, tint = Ink.Secondary, size = 16.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        // Une instance par titre : passer à un titre déjà en favori ne rejoue pas l'animation.
        key(track.id) { HeartButton(track.id in favorites, onToggle = { vm.toggleFavorite(track) }) }
        IconBtn(R.drawable.ic_more_line, stringResource(R.string.more_options), onMenu)
    }
}

// --- Paroles ---

@Composable
private fun LyricsPage(vm: AppViewModel) {
    val ui by vm.lyrics.collectAsStateWithLifecycle()
    when (val l = ui) {
        LyricsUi.Idle -> Notice(stringResource(R.string.nothing_is_playing), icon = R.drawable.ic_lyrics_line)
        is LyricsUi.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
        is LyricsUi.Missing -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Notice(stringResource(R.string.no_lyrics_for_this_track), detail = stringResource(R.string.searched_on_apple_music_betterlyrics), icon = R.drawable.ic_lyrics_line)
        }
        is LyricsUi.Ready -> Box(Modifier.fillMaxSize()) {
            val asked by vm.translation.collectAsStateWithLifecycle()
            val translation = asked.takeIf { it.lyrics === l.lyrics } ?: TranslationUi.Off
            val lines = (translation as? TranslationUi.Ready)?.lines?.takeIf { all -> all.any { it != null } }
            if (l.lyrics.synced) SyncedLyrics(l.lyrics, lines, vm) else PlainLyrics(l.lyrics, lines)
            val language = remember(l.lyrics) { LyricLanguage.of(l.lyrics.lines) }
            val same = language == Texts.locale.value.language || translation is TranslationUi.Ready && lines == null
            if (!same && l.lyrics.lines.any { it.text.isNotBlank() }) {
                val label = when (translation) {
                    TranslationUi.Off -> R.string.translate_lyrics
                    is TranslationUi.Loading -> R.string.translating_lyrics
                    is TranslationUi.Ready -> R.string.hide_translation
                    is TranslationUi.Failed -> R.string.translation_unavailable
                }
                Chip(stringResource(label), selected = lines != null, onClick = vm::toggleTranslation, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 20.dp, bottom = 8.dp))
            }
        }
    }
}

/** La traduction d'une ligne, en plus petit dessous. */
@Composable
internal fun TranslatedLine(text: String, modifier: Modifier = Modifier) =
    Text(text, style = Type.Lyric.copy(fontSize = Type.Lyric.fontSize * 0.56f, lineHeight = Type.Lyric.lineHeight * 0.62f), color = Ink.Primary.copy(alpha = 0.75f), modifier = modifier.padding(top = 4.dp))

/** Fondu en haut (sur [top] de la hauteur) et en bas de la liste, pour que les lignes entrent et sortent en douceur. */
internal fun Modifier.fadeEdges(top: Float = 0.12f): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, top to Color.Black, 0.86f to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }

@Composable
private fun PlainLyrics(lyrics: Lyrics, translation: List<String?>?) {
    Column(Modifier.fillMaxSize().fadeEdges().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 24.dp)) {
        Text(stringResource(R.string.lyrics_not_synced), style = Type.Caption, color = Ink.Tertiary, modifier = Modifier.padding(bottom = 14.dp))
        lyrics.lines.forEachIndexed { i, line ->
            Text(line.text, style = Type.Lyric.copy(fontSize = Type.Lyric.fontSize * 0.78f, lineHeight = Type.Lyric.lineHeight * 0.8f), color = Ink.Primary.copy(alpha = 0.86f), modifier = Modifier.padding(vertical = 5.dp))
            translation?.getOrNull(i)?.let { TranslatedLine(it, Modifier.padding(bottom = 6.dp)) }
        }
        Spacer(Modifier.height(40.dp))
    }
}
