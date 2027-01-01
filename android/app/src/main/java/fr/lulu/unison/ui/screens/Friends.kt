package fr.lulu.unison.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.lulu.unison.R
import fr.lulu.unison.data.AvatarColors
import fr.lulu.unison.friends.Friend
import fr.lulu.unison.friends.MixTrack
import fr.lulu.unison.friends.PendingFriend
import fr.lulu.unison.friends.Reactions
import fr.lulu.unison.friends.Taste
import fr.lulu.unison.importer.ImportMatch
import fr.lulu.unison.library.PlayContext
import fr.lulu.unison.model.Track
import fr.lulu.unison.ui.AppViewModel
import fr.lulu.unison.ui.LocalBottomInset
import fr.lulu.unison.ui.LocalNav
import fr.lulu.unison.ui.components.Avatar
import fr.lulu.unison.ui.components.Chip
import fr.lulu.unison.ui.components.GlassButton
import fr.lulu.unison.ui.components.GlassPanel
import fr.lulu.unison.ui.components.Glyph
import fr.lulu.unison.ui.components.IconBtn
import fr.lulu.unison.ui.components.Notice
import fr.lulu.unison.ui.components.PanelCut
import fr.lulu.unison.ui.components.PrimaryButton
import fr.lulu.unison.ui.components.SheetGroup
import fr.lulu.unison.ui.components.Spinner
import fr.lulu.unison.ui.components.Spot
import fr.lulu.unison.ui.components.TopBar
import fr.lulu.unison.ui.components.TrackRow
import fr.lulu.unison.ui.components.inBlock
import fr.lulu.unison.ui.components.pressable
import fr.lulu.unison.ui.theme.Ink
import fr.lulu.unison.ui.theme.Space
import fr.lulu.unison.ui.theme.Type
import fr.lulu.unison.ui.theme.expressive
import kotlinx.coroutines.launch

/** Le haut de la page « Ensemble » : ses amis, ceux qu'on attend, et le bouton pour en ajouter un. */
@Composable
fun FriendsPanel(vm: AppViewModel, onFriend: (Friend) -> Unit, onAdd: () -> Unit) {
    val state by vm.friendsState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshFriends(); vm.prepareTaste() }
    Text(stringResource(R.string.friends_title), style = Type.Heading, color = Ink.Primary, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
    if (state.friends.isEmpty() && state.pending.isEmpty()) {
        Text(stringResource(R.string.friends_none), style = Type.Body, color = Ink.Secondary, modifier = Modifier.padding(horizontal = 4.dp).padding(bottom = 10.dp))
    } else {
        GlassPanel(Modifier.fillMaxWidth()) {
            state.friends.forEachIndexed { i, f ->
                if (expressive && i > 0) PanelCut()
                PersonRow(f.name, f.color, if (f.card != null && f.card.taste == null) stringResource(R.string.friend_not_sharing, f.name) else stringResource(R.string.friend_mix_detail), Modifier.pressable(scale = 0.985f) { onFriend(f) }) {
                    Glyph(R.drawable.ic_right_line, tint = Ink.Tertiary, size = 20.dp)
                }
            }
            state.pending.forEachIndexed { i, p ->
                if (expressive && i + state.friends.size > 0) PanelCut()
                PersonRow(p.name, p.color, pendingDetail(p, vm.friends.signedIn), Modifier, faded = true) {
                    IconBtn(R.drawable.ic_close_line, stringResource(R.string.friends_forget), { vm.friends.forgetPending(p.code) }, tint = Ink.Tertiary)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    ChoiceCard(R.drawable.ic_user_add_line, stringResource(R.string.friends_add), stringResource(R.string.friends_add_detail), onClick = onAdd)
}

@Composable
private fun pendingDetail(p: PendingFriend, signedIn: Boolean) = stringResource(
    when {
        !signedIn -> R.string.friends_waiting_account
        p.sent -> R.string.friends_waiting
        else -> R.string.friends_waiting_network
    },
)

@Composable
private fun PersonRow(name: String, color: Int, detail: String, modifier: Modifier, faded: Boolean = false, trailing: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = if (expressive) 72.dp else 60.dp).padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(name, color, if (expressive) 50.dp else 40.dp, if (faded) Modifier.alpha(0.5f) else Modifier)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = Type.Row, color = if (faded) Ink.Secondary else Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = Type.Caption, color = Ink.Tertiary)
        }
        trailing()
    }
}

/** Les amis sur l'accueil, en rangée. */
@Composable
fun FriendsRow(friends: List<Friend>, onFriend: (Friend) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = Space.Gutter), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(friends, key = { it.id }) { f ->
            Column(Modifier.width(76.dp).pressable(scale = 0.94f) { onFriend(f) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(f.name, f.color, 68.dp)
                Text(f.name, style = Type.Label, color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** Les deux pastilles qui se chevauchent : le mix appartient à deux personnes. */
@Composable
private fun DuoAvatars(vm: AppViewModel, friend: Friend, size: Dp) {
    val me by vm.profile.collectAsStateWithLifecycle()
    Box(Modifier.width(size * 1.62f)) {
        Avatar(me?.name.orEmpty(), me?.color ?: AvatarColors[5], size)
        Avatar(friend.name, friend.color, size, Modifier.offset(x = size * 0.62f))
    }
}

@Composable
private fun FriendGone(back: () -> Unit) = Column(Modifier.fillMaxSize().statusBarsPadding()) {
    TopBar("", back)
    Notice(stringResource(R.string.friend_gone), icon = R.drawable.ic_user_line)
}

/** La page d'un ami : le mix à deux, ce qu'il peut faire découvrir, et ses goûts. */
@Composable
fun FriendScreen(id: String, vm: AppViewModel) {
    val nav = LocalNav.current
    val state by vm.friendsState.collectAsStateWithLifecycle()
    val friend = state.friends.firstOrNull { it.id == id } ?: return FriendGone(nav.back)
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    LaunchedEffect(id) { vm.refreshFriends() }
    var common by remember(id) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(id, friend.card?.updatedAt) { common = vm.friends.commonFavorites(id) ?: common }
    var removing by remember { mutableStateOf(false) }
    val taste = friend.card?.taste
    val now = snap.anchor.item?.track?.id

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopBar("", nav.back)
        LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomInset.current + 24.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Space.Gutter).padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(friend.name, friend.color, if (expressive) 132.dp else 104.dp)
                    Text(friend.name, style = Type.Hero, color = Ink.Primary, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
                }
            }
            val missing = when {
                taste == null -> R.string.friend_not_sharing
                !state.sharing -> R.string.friend_me_not_sharing
                taste.isEmpty -> R.string.friend_no_taste
                else -> null
            }
            if (missing != null) item {
                Text(stringResource(missing, friend.name), style = Type.Body, color = Ink.Secondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp).padding(bottom = 18.dp))
            } else item {
                Column(Modifier.padding(horizontal = Space.Gutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MixCard(vm, friend) { nav.friendMix(friend.id) }
                    ChoiceCard(R.drawable.ic_sparkles_fill, stringResource(R.string.friend_discover), stringResource(R.string.friend_discover_detail, friend.name)) { nav.friendDiscover(friend.id) }
                }
                Spacer(Modifier.height(24.dp))
            }
            if (taste != null) {
                if (taste.artists.isNotEmpty()) item { Artists(taste, vm) }
                val top = taste.tracks.take(TOP).map { it.toTrack() }
                if (top.isNotEmpty()) {
                    item { ListTitle(stringResource(R.string.friend_tracks)) }
                    trackPanel(top, vm, now, snap.anchor.playing, numbered = false, onMore = nav.trackMenu)
                }
                common?.let { shared ->
                    item { ListTitle(stringResource(R.string.friend_common)) }
                    if (shared.isEmpty()) item { Text(stringResource(R.string.friend_common_none), style = Type.Body, color = Ink.Tertiary, modifier = Modifier.padding(horizontal = 20.dp)) }
                    // Un titre peut être à la fois dans ses préférés et dans les favoris communs : les clés restent distinctes.
                    else itemsIndexed(shared, key = { i, t -> "commun-$i:${t.id}" }) { i, t ->
                        Box(Modifier.inBlock(Space.Gutter)) {
                            TrackRow(t, { vm.play(shared, i) }, current = t.id == now, playing = snap.anchor.playing, onMore = { nav.trackMenu(t) }, spot = Spot.of(i, shared.size))
                        }
                    }
                }
            }
            item {
                GlassButton(stringResource(R.string.friend_remove), { removing = true }, Modifier.fillMaxWidth().padding(horizontal = Space.Gutter).padding(top = 28.dp), icon = R.drawable.ic_delete_line, tint = Ink.Danger)
            }
        }
    }
    if (removing) Confirm(
        stringResource(R.string.friend_remove_question, friend.name), stringResource(R.string.friend_remove_detail), stringResource(R.string.remove), onDismiss = { removing = false },
    ) { removing = false; vm.removeFriend(friend, nav.back) }
}

@Composable
private fun ListTitle(text: String) = Text(text, style = Type.Heading, color = Ink.Primary, modifier = Modifier.padding(horizontal = 20.dp).padding(top = 24.dp, bottom = 10.dp))

@Composable
private fun MixCard(vm: AppViewModel, friend: Friend, onClick: () -> Unit) {
    GlassPanel(Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
        Row(Modifier.fillMaxWidth().pressable(scale = 0.985f, onClick = onClick).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            DuoAvatars(vm, friend, 48.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.friend_mix, friend.name), style = Type.Title, color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.friend_mix_detail), style = Type.Body, color = Ink.Secondary)
            }
            Glyph(R.drawable.ic_right_line, tint = Ink.Tertiary, size = 20.dp)
        }
    }
}

@Composable
private fun Artists(taste: Taste, vm: AppViewModel) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    ListTitle(stringResource(R.string.friend_artists))
    LazyRow(contentPadding = PaddingValues(horizontal = Space.Gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(taste.artists.take(TOP + 5), key = { it.key }) { a -> Chip(a.name, selected = false, onClick = { scope.launch { vm.findArtist(Track("", a.name, a.name))?.let(nav.artist) } }) }
    }
}

/** Le mix du jour : les deux téléphones y trouvent la même liste. */
@Composable
fun FriendMixScreen(id: String, vm: AppViewModel) {
    val nav = LocalNav.current
    val state by vm.friendsState.collectAsStateWithLifecycle()
    val reactions by vm.reactions.state.collectAsStateWithLifecycle()
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val friend = state.friends.firstOrNull { it.id == id } ?: return FriendGone(nav.back)
    // La fiche de l'ami a pu changer hier soir : elle est relue avant de composer le mix, sauf si elle l'a déjà été aujourd'hui.
    var fresh by rememberSaveable(id) { mutableStateOf(vm.friends.freshToday) }
    LaunchedEffect(id) { vm.refreshFriends().join(); fresh = true }
    val mix = remember(friend.card, state.mine, fresh) { if (fresh) vm.friends.mix(friend) else emptyList() }
    val tracks = remember(mix) { mix.map { it.track } }
    val title = stringResource(R.string.friend_mix, friend.name)
    val from = remember(title) { PlayContext("~duo", "duo", title, thumbnail = "") }
    val liked = remember(reactions) { reactions.likedKeys }
    val refused = remember(reactions) { reactions.excludedKeys }
    val theirLikes = remember(friend.card) { friend.card?.taste?.likes.orEmpty().toHashSet() }
    var menu by remember { mutableStateOf<Track?>(null) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopBar("", nav.back)
        if (mix.isEmpty()) {
            if (!fresh) Box(Modifier.fillMaxWidth().padding(top = 80.dp), contentAlignment = Alignment.Center) { Spinner(size = 34.dp) }
            else Notice(
                title, detail = stringResource(if (friend.card?.taste == null) R.string.friend_not_sharing else if (!state.sharing) R.string.friend_me_not_sharing else R.string.friend_no_taste, friend.name),
                icon = R.drawable.ic_sparkles_line,
            )
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomInset.current + 24.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = Space.Gutter).padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    DuoAvatars(vm, friend, if (expressive) 104.dp else 84.dp)
                    Text(title, style = Type.Hero, color = Ink.Primary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 16.dp))
                    Text(stringResource(R.string.mix_renewed), style = Type.Body, color = Ink.Secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, start = 8.dp, end = 8.dp))
                    Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton(stringResource(R.string.play_all), { vm.playAll(tracks, from = from) }, icon = R.drawable.ic_play_fill)
                        GlassButton(null, { vm.playAll(tracks, shuffle = true, from = from) }, icon = R.drawable.ic_shuffle_line)
                        GlassButton(null, { vm.addAllToQueue(tracks) }, icon = R.drawable.ic_queue_line)
                    }
                    GlassButton(stringResource(R.string.save_as_playlist), { vm.createPlaylist(title, tracks) }, Modifier.padding(top = 10.dp), icon = R.drawable.ic_add_line)
                }
            }
            itemsIndexed(mix, key = { _, m -> m.track.id }) { i, m ->
                val key = Reactions.trackKey(m.track)
                MixRow(
                    m, Spot.of(i, mix.size), current = m.track.id == snap.anchor.item?.track?.id, playing = snap.anchor.playing,
                    liked = key in liked, gone = Reactions.excludes(refused, m.track), likedBy = friend.name.takeIf { key in theirLikes },
                    onPlay = { vm.play(tracks, i, from) }, onLike = { vm.reactions.like(m.track, key !in liked) }, onMenu = { menu = m.track },
                    onUndo = {
                        vm.reactions.excludeTrack(m.track, false)
                        ImportMatch.artists(m.track.artist).forEach { vm.reactions.excludeArtist(it, false) }
                    },
                )
            }
        }
    }
    menu?.let { t ->
        Sheet({ menu = null }) {
            Text(t.title, style = Type.Title, color = Ink.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp))
            SheetGroup {
                SheetAction(R.drawable.ic_close_line, stringResource(R.string.mix_no)) { vm.reactions.excludeTrack(t, true); menu = null }
                ImportMatch.artists(t.artist).take(3).forEach { a ->
                    SheetAction(R.drawable.ic_user_line, stringResource(R.string.mix_no_artist, a)) { vm.reactions.excludeArtist(a, true); menu = null }
                }
                SheetAction(R.drawable.ic_more_line, stringResource(R.string.more_options)) { menu = null; nav.trackMenu(t) }
            }
        }
    }
}

@Composable
private fun MixRow(
    m: MixTrack, spot: Spot, current: Boolean, playing: Boolean, liked: Boolean, gone: Boolean, likedBy: String?,
    onPlay: () -> Unit, onLike: () -> Unit, onMenu: () -> Unit, onUndo: () -> Unit,
) {
    val shape = RoundedCornerShape(if (spot.top) 20.dp else 0.dp, if (spot.top) 20.dp else 0.dp, if (spot.bottom) 20.dp else 0.dp, if (spot.bottom) 20.dp else 0.dp)
    Box(Modifier.inBlock(Space.Gutter).then(if (expressive) Modifier else Modifier.clip(shape).background(Ink.Fill))) {
        TrackRow(
            m.track, onPlay, if (gone) Modifier.alpha(0.55f) else Modifier, current = current, playing = playing, spot = spot, onMore = onMenu,
            subtitle = when {
                gone -> stringResource(R.string.mix_gone_tomorrow)
                likedBy != null -> m.track.artist + " · " + stringResource(R.string.mix_liked_by, likedBy)
                else -> m.track.artist
            },
            trailing = {
                if (gone) IconBtn(R.drawable.ic_refresh_line, stringResource(R.string.mix_undo), onUndo, size = 40.dp, iconSize = 20.dp, tint = Ink.Primary)
                else {
                    IconBtn(
                        if (liked) R.drawable.ic_heart_fill else R.drawable.ic_heart_line, stringResource(if (liked) R.string.mix_unlike else R.string.mix_like), onLike,
                        size = 40.dp, iconSize = 21.dp, tint = if (liked) Ink.Accent else Ink.Secondary,
                    )
                    IconBtn(R.drawable.ic_close_line, stringResource(R.string.mix_no), onMenu, size = 40.dp, iconSize = 20.dp, tint = Ink.Tertiary)
                }
            },
        )
    }
}

/** « Fais-moi découvrir » : ce que l'ami aime et qu'on n'a jamais écouté. */
@Composable
fun FriendDiscoverScreen(id: String, vm: AppViewModel) {
    val nav = LocalNav.current
    val state by vm.friendsState.collectAsStateWithLifecycle()
    val friend = state.friends.firstOrNull { it.id == id } ?: return FriendGone(nav.back)
    // Figée à l'ouverture : écouter un titre ne doit pas le retirer de la liste sous le doigt.
    var tracks by remember(id) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(id) { tracks = vm.discoveriesFrom(friend) }
    val title = stringResource(R.string.friend_discover)
    LocalList(
        title, { Avatar(friend.name, friend.color, 180.dp) }, tracks.orEmpty(), vm,
        emptyTitle = if (tracks == null) "" else stringResource(R.string.nothing_yet),
        emptyDetail = if (tracks == null) "" else stringResource(R.string.friend_discover_none, friend.name),
        from = PlayContext("~duo", "duo", title),
        onMore = { _, t -> nav.trackMenu(t) },
        extra = {
            Text(stringResource(R.string.friend_discover_detail, friend.name), style = Type.Body, color = Ink.Secondary, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 16.dp))
        },
    )
}

private const val TOP = 10
