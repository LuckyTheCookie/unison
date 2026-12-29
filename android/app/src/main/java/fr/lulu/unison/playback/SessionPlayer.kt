package fr.lulu.unison.playback

import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import fr.lulu.unison.model.QueueItem
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.session.Cmd
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Le lecteur montré au système et à la voiture. Il traduit leurs commandes en demandes à la session, pour que tout le
 * monde reste d'accord, et montre toute la file : [player] n'a que le titre en cours et le suivant, déjà préparé.
 */
class SessionPlayer(
    player: Player,
    private val snapshot: StateFlow<SessionSnapshot>,
    /** L'invitation affichée sur l'écran de la voiture, à la place du titre en cours. */
    private val card: StateFlow<MediaMetadata?>,
    scope: CoroutineScope,
    private val mediaItem: (QueueItem) -> MediaItem,
    private val send: (Cmd) -> Unit,
) : ForwardingSimpleBasePlayer(player) {

    init {
        scope.launch {
            combine(snapshot, card) { s, c -> listOf(s.anchor.item, s.queue, s.blind != null, c) }.distinctUntilChanged().collect { invalidateState() }
        }
    }

    override fun getState(): State {
        val base = super.getState()
        val commands = base.availableCommands.buildUpon()
            .addAll(
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM, Player.COMMAND_SET_MEDIA_ITEM,
            )
            .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
            .build()
        val state = base.buildUpon().setAvailableCommands(commands).setSeekBackIncrementMs(JUMP_MS).setSeekForwardIncrementMs(JUMP_MS)
        val loaded = player.currentMediaItem ?: return state.build()
        val s = snapshot.value
        val current = s.anchor.item?.takeIf { it.uid == loaded.mediaId }
        val first = MediaItemData.Builder(loaded.mediaId)
            .setMediaItem(loaded)
            .setMediaMetadata(card.value ?: loaded.mediaMetadata)
            .setTracks(player.currentTracks)
            .setDurationUs(player.duration.takeIf { it != C.TIME_UNSET }?.times(1000) ?: C.TIME_UNSET)
            .setIsSeekable(player.isCurrentMediaItemSeekable)
            .build()
        // Le lecteur n'a pas encore rejoint la session : la suite se montrera dès qu'il y sera.
        val next = if (current == null) emptyList() else upcoming(s).map { item ->
            MediaItemData.Builder(item.uid)
                .setMediaItem(mediaItem(item))
                .setDurationUs(if (item.track.durationMs > 0) item.track.durationMs * 1000 else C.TIME_UNSET)
                .setIsSeekable(true)
                .build()
        }
        return state.setPlaylist(listOf(first) + next).setCurrentMediaItemIndex(0).build()
    }

    // Ce qui joue se décide dans la session, jamais dans le lecteur : une liste demandée par la voiture passe par
    // [ListLauncher], et la recopier ici mettrait le lecteur et la file en désaccord.
    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> = done()

    /** Sans titre chargé, préparer le lecteur le ferait passer pour arrivé au bout de la file. */
    override fun handlePrepare(): ListenableFuture<*> = if (player.mediaItemCount > 0) super.handlePrepare() else done()

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> = ask(if (playWhenReady) Cmd.Resume else Cmd.Pause)
    override fun handleStop(): ListenableFuture<*> = ask(Cmd.Pause)

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> =
        seek(snapshot.value, mediaItemIndex, positionMs, seekCommand)?.let(::ask) ?: done()

    private fun ask(cmd: Cmd): ListenableFuture<*> { send(cmd); return done() }
    private fun done(): ListenableFuture<*> = Futures.immediateVoidFuture()

    companion object {
        private const val JUMP_MS = 10_000L
        /** Une file de plusieurs centaines de titres ne sert à rien sur l'écran d'une voiture. */
        const val MAX_SHOWN = 100

        /** La suite de la file telle qu'elle se montre ; rien pendant un blind test, elle donnerait les réponses. */
        fun upcoming(s: SessionSnapshot): List<QueueItem> =
            if (s.blind != null) emptyList() else s.queue.filter { it.uid != s.anchor.item?.uid }.distinctBy { it.uid }.take(MAX_SHOWN)

        /** La demande à faire à la session pour un saut vers la place [index] de la file montrée, ou dans le titre. */
        fun seek(s: SessionSnapshot, index: Int, positionMs: Long, command: Int): Cmd? = when (command) {
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> Cmd.Skip
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> Cmd.Previous
            else -> if (index > 0) upcoming(s).getOrNull(index - 1)?.let { Cmd.PlayNow(it.uid) }
            else Cmd.Seek(if (positionMs == C.TIME_UNSET) 0 else positionMs.coerceAtLeast(0))
        }
    }
}
