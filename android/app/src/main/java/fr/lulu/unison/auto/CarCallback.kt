package fr.lulu.unison.auto

import android.net.Uri
import android.os.Bundle
import android.os.Process
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSession.ControllerInfo
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import fr.lulu.unison.AppGraph
import fr.lulu.unison.BuildConfig
import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.session.Cmd
import fr.lulu.unison.playback.ListLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch

/** Répond à Android Auto : ses listes, et ce qu'on y touche. Le reste (lecture, pause…) passe par le lecteur. */
class CarCallback(private val graph: AppGraph, private val scope: CoroutineScope) : MediaLibrarySession.Callback {
    private val library = graph.carLibrary

    override fun onConnect(session: MediaSession, controller: ControllerInfo): ConnectionResult {
        val base = ConnectionResult.AcceptedResultBuilder(session)
        if (canBrowse(controller)) return base
            .setAvailableSessionCommands(ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(FAVORITE).add(SHUFFLE).add(REPEAT).add(INVITE).build())
            .build()
        // Une autre app garde lecture et pause, mais ne voit pas la bibliothèque et ne lance rien.
        return base
            .setAvailableSessionCommands(ConnectionResult.DEFAULT_SESSION_COMMANDS)
            .setAvailablePlayerCommands(
                Player.Commands.Builder().addAllCommands()
                    .removeAll(Player.COMMAND_SET_MEDIA_ITEM, Player.COMMAND_CHANGE_MEDIA_ITEMS).build(),
            )
            .build()
    }

    private fun canBrowse(c: ControllerInfo): Boolean =
        c.uid == Process.myUid() || c.isTrusted || (c.packageName in CAR_APPS && c.isPackageNameVerified)

    override fun onGetLibraryRoot(session: MediaLibrarySession, browser: ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
        scope.future {
            if (!canBrowse(browser)) LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
            else LibraryResult.ofItem(library.item(CarLibrary.ROOT)!!.toMediaItem(), params)
        }

    override fun onGetItem(session: MediaLibrarySession, browser: ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> =
        scope.future {
            library.item(mediaId)?.let { LibraryResult.ofItem(it.toMediaItem(), null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

    override fun onGetChildren(
        session: MediaLibrarySession, browser: ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
        val rows = library.children(parentId) ?: return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        LibraryResult.ofItemList(ImmutableList.copyOf(rows.page(page, pageSize).map { it.toMediaItem() }), params)
    }

    override fun onSetMediaItems(
        mediaSession: MediaSession, controller: ControllerInfo, mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> = scope.future {
        val asked = mediaItems.firstOrNull() ?: throw UnsupportedOperationException()
        val said = asked.requestMetadata.searchQuery
        if (asked.mediaId.isEmpty() || said != null) {
            graph.playSaid(said.orEmpty())?.let { sorry ->
                mediaSession.sendError(SessionError(SessionError.ERROR_NOT_SUPPORTED, sorry))
                throw UnsupportedOperationException(sorry)
            }
        } else {
            val what = library.launch(asked.mediaId)
            if (what == null) {
                // La ligne touchée n'est plus jouable : réseau perdu, ou liste changée entre-temps.
                mediaSession.sendError(SessionError(SessionError.ERROR_IO, tr(R.string.car_cant_play)))
                throw UnsupportedOperationException()
            }
            if (graph.launcher.launch(what, here = true) == ListLauncher.Outcome.REFUSED) throw UnsupportedOperationException()
        }
        // La session a déjà pris la demande : le lecteur ignore cette liste (voir SessionPlayer).
        MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
    }

    override fun onAddMediaItems(mediaSession: MediaSession, controller: ControllerInfo, mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> =
        scope.future { throw UnsupportedOperationException() }

    override fun onSearch(session: MediaLibrarySession, browser: ControllerInfo, query: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> {
        scope.launch {
            library.showResults(graph.voice.search(query))
            session.notifySearchResultChanged(browser, query, library.results().size, params)
        }
        return Futures.immediateFuture(LibraryResult.ofVoid())
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession, browser: ControllerInfo, query: String, page: Int, pageSize: Int, params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
        LibraryResult.ofItemList(ImmutableList.copyOf(library.results().page(page, pageSize).map { it.toMediaItem() }), params)
    }

    override fun onCustomCommand(session: MediaSession, controller: ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> =
        scope.future {
            when (customCommand) {
                FAVORITE -> graph.toggleFavorite()
                SHUFFLE -> graph.sessions.send(Cmd.SetShuffle(!graph.sessions.snapshot.value.shuffle))
                REPEAT -> graph.sessions.send(Cmd.SetRepeat(graph.sessions.snapshot.value.repeat.next()))
                INVITE -> graph.carInvite.toggle()?.let { session.sendError(SessionError(SessionError.ERROR_INVALID_STATE, it)) }
                else -> return@future SessionResult(SessionError.ERROR_NOT_SUPPORTED)
            }
            SessionResult(SessionResult.RESULT_SUCCESS)
        }

    /** « Lecture » sans rien de chargé : la file d'avant reprend ; s'il n'y en a pas, les favoris démarrent. */
    override fun onPlaybackResumption(mediaSession: MediaSession, controller: ControllerInfo, isForPlayback: Boolean): ListenableFuture<MediaItemsWithStartPosition> =
        scope.future {
            if (isForPlayback) graph.playSaid("")?.let { throw UnsupportedOperationException(it) }
            val s = graph.sessions.snapshot.value
            val track = (s.anchor.item ?: s.queue.firstOrNull())?.track ?: throw UnsupportedOperationException()
            val row = CarRow(CarLibrary.RECENT, track.title, track.artist, track.cover)
            MediaItemsWithStartPosition(listOf(row.toMediaItem()), 0, s.anchor.positionAt(System.currentTimeMillis()).coerceAtLeast(0))
        }

    private fun CarRow.toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle.ifBlank { null })
                .setArtist(subtitle.ifBlank { null })
                .setIsBrowsable(opens)
                .setIsPlayable(!opens)
                .setArtworkUri(if (icon != 0) iconUri(icon) else CoverProvider.uriFor(cover))
                .setExtras(extras())
                .build(),
        )
        .build()

    private fun CarRow.extras() = Bundle().apply {
        if (group.isNotEmpty()) putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, group)
        if (opens) {
            val style = if (library.isGrid(id)) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, style)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, style)
        }
    }

    /** Par son nom, pas par son numéro : le lecteur des voitures ne sait lire que cette forme. */
    private fun iconUri(icon: Int): Uri = "android.resource://${BuildConfig.APPLICATION_ID}/drawable/${graph.resources.getResourceEntryName(icon)}".toUri()

    companion object {
        /** Le cœur : favori, ou plus. */
        val FAVORITE = SessionCommand("fr.lulu.unison.FAVORITE", Bundle.EMPTY)

        /** Aléatoire, ou plus. */
        val SHUFFLE = SessionCommand("fr.lulu.unison.SHUFFLE", Bundle.EMPTY)

        /** Répéter : rien, la file, puis le titre. */
        val REPEAT = SessionCommand("fr.lulu.unison.REPEAT", Bundle.EMPTY)

        /** « Inviter » : le QR code sur l'écran de la voiture. */
        val INVITE = SessionCommand("fr.lulu.unison.INVITE", Bundle.EMPTY)

        /** Android Auto, et l'Assistant qui lui passe les demandes vocales. */
        private val CAR_APPS = setOf(
            "com.google.android.projection.gearhead",
            "com.google.android.googlequicksearchbox",
            "com.google.android.carassistant",
        )
    }
}
