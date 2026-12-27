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
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import fr.lulu.unison.AppGraph
import fr.lulu.unison.BuildConfig
import fr.lulu.unison.playback.ListLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.guava.future

/** Répond à Android Auto : ses listes, et ce qu'on y touche. Le reste (lecture, pause…) passe par le lecteur. */
class CarCallback(private val graph: AppGraph, private val scope: CoroutineScope) : MediaLibrarySession.Callback {
    private val library = graph.carLibrary

    override fun onConnect(session: MediaSession, controller: ControllerInfo): ConnectionResult {
        val base = ConnectionResult.AcceptedResultBuilder(session)
        if (canBrowse(controller)) return base.build()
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
        val what = mediaItems.firstOrNull()?.let { library.launch(it.mediaId) } ?: throw UnsupportedOperationException()
        if (graph.launcher.launch(what, here = true) == ListLauncher.Outcome.REFUSED) throw UnsupportedOperationException()
        // La session a déjà pris la demande : le lecteur ignore cette liste (voir SessionPlayer).
        MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs)
    }

    override fun onAddMediaItems(mediaSession: MediaSession, controller: ControllerInfo, mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> =
        scope.future { throw UnsupportedOperationException() }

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

    private fun iconUri(icon: Int): Uri = "android.resource://${BuildConfig.APPLICATION_ID}/$icon".toUri()

    companion object {
        /** Android Auto, et l'Assistant qui lui passe les demandes vocales. */
        private val CAR_APPS = setOf(
            "com.google.android.projection.gearhead",
            "com.google.android.googlequicksearchbox",
            "com.google.android.carassistant",
        )

        internal fun <T> List<T>.page(page: Int, size: Int): List<T> {
            if (size <= 0 || page < 0) return this
            val from = page.toLong() * size
            return if (from >= this.size) emptyList() else subList(from.toInt(), minOf(from + size, this.size.toLong()).toInt())
        }
    }
}
