package fr.lulu.unison.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import fr.lulu.unison.MainActivity
import fr.lulu.unison.R
import fr.lulu.unison.UnisonApp
import fr.lulu.unison.auto.CarCallback
import fr.lulu.unison.i18n.Texts
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.model.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.launch

/**
 * Expose le lecteur au système : notification, écran verrouillé, casque, Bluetooth, Android Auto.
 * Le lecteur lui-même appartient à l'application ([PlaybackController]) et survit à ce service.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_notification) },
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val graph = (application as UnisonApp).graph
        session = MediaLibrarySession.Builder(this, graph.playback.sessionPlayer, CarCallback(graph, scope))
            .setSessionActivity(open)
            .build()
        // Pilote-t-on un autre appareil ? La notification montre alors ce qu'il joue, écran verrouillé compris.
        scope.launch { graph.playback.systemPlayer.collect { session?.player = it } }
        refreshCarLists()
        showHeart()
    }

    /** À côté des boutons de lecture : le cœur, plein quand le titre en cours est un favori. En voiture, aussi aléatoire, répéter et « Inviter ». */
    private fun showHeart() {
        val graph = (application as UnisonApp).graph
        scope.launch {
            combine(graph.sessions.snapshot, graph.library.favoriteIds, Texts.locale, graph.car.connected, graph.sessions.riding) { s, favorites, locale, car, riding ->
                // Rien pendant un blind test : le cœur dirait si le titre mystère est un favori.
                val track = s.anchor.item?.track?.id?.takeIf { s.blind == null }
                Buttons(track, track in favorites, car = car && !riding, s.shuffle, s.repeat, locale)
            }.distinctUntilChanged().collect { b ->
                session?.setMediaButtonPreferences(if (b.track == null) emptyList() else if (b.car) listOf(heart(b.favorite), shuffle(b.shuffle), repeat(b.repeat), invite()) else listOf(heart(b.favorite)))
            }
        }
    }

    private data class Buttons(val track: String?, val favorite: Boolean, val car: Boolean, val shuffle: Boolean, val repeat: RepeatMode, val locale: Any)

    /** Seulement avec Android Auto : montre le QR code sur l'écran de la voiture. */
    private fun invite() = CommandButton.Builder(CommandButton.ICON_UNDEFINED)
        .setCustomIconResId(R.drawable.ic_user_add_line)
        .setDisplayName(tr(R.string.invite))
        .setSessionCommand(CarCallback.INVITE)
        .setSlots(CommandButton.SLOT_OVERFLOW)
        .build()

    private fun shuffle(on: Boolean) = CommandButton.Builder(if (on) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
        .setDisplayName(tr(if (on) R.string.turn_off_shuffle else R.string.turn_on_shuffle))
        .setSessionCommand(CarCallback.SHUFFLE)
        .setSlots(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW)
        .build()

    /** Le libellé dit l'état : l'icône seule distingue mal « la file » de « rien ». */
    private fun repeat(mode: RepeatMode) = CommandButton.Builder(
        when (mode) {
            RepeatMode.OFF -> CommandButton.ICON_REPEAT_OFF
            RepeatMode.ALL -> CommandButton.ICON_REPEAT_ALL
            RepeatMode.ONE -> CommandButton.ICON_REPEAT_ONE
        },
    )
        .setDisplayName(tr(when (mode) { RepeatMode.OFF -> R.string.repeat_off; RepeatMode.ALL -> R.string.repeat_queue; RepeatMode.ONE -> R.string.repeat_this_track }))
        .setSessionCommand(CarCallback.REPEAT)
        .setSlots(CommandButton.SLOT_OVERFLOW)
        .build()

    private fun heart(on: Boolean) = CommandButton.Builder(if (on) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
        .setDisplayName(tr(if (on) R.string.remove_from_favorites else R.string.add_to_favorites))
        .setSessionCommand(CarCallback.FAVORITE)
        .setSlots(CommandButton.SLOT_FORWARD_SECONDARY, CommandButton.SLOT_OVERFLOW)
        .build()

    /** Un favori, une playlist ou un téléchargement de plus, le réseau perdu ou retrouvé : la voiture relit ses listes. */
    @kotlin.OptIn(FlowPreview::class)
    private fun refreshCarLists() {
        val graph = (application as UnisonApp).graph
        scope.launch {
            combine(graph.library.favoriteIds, graph.library.playlists, graph.library.downloadedIds, graph.connectivity.online, graph.mixes.recommendations) { _, _, _, _, _ -> }
                .drop(1).debounce(LISTS_SETTLE_MS)
                .collect {
                    val s = session ?: return@collect
                    // Aucune voiture branchée : personne n'est abonné, rien n'est relu.
                    graph.carLibrary.tabs().map { it.id }.filter { s.getSubscribedControllers(it).isNotEmpty() }.forEach { s.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
                }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        session?.release()
        session = null
        super.onDestroy()
    }

    private companion object {
        const val LISTS_SETTLE_MS = 1_000L
    }
}
