package fr.lulu.unison.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import fr.lulu.unison.MainActivity
import fr.lulu.unison.R
import fr.lulu.unison.UnisonApp
import fr.lulu.unison.auto.CarCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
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
    }

    /** Un favori, une playlist ou un téléchargement de plus, le réseau perdu ou retrouvé : la voiture relit ses listes. */
    @kotlin.OptIn(FlowPreview::class)
    private fun refreshCarLists() {
        val graph = (application as UnisonApp).graph
        scope.launch {
            combine(graph.library.favoriteIds, graph.library.playlists, graph.library.downloadedIds, graph.connectivity.online) { _, _, _, _ -> }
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
