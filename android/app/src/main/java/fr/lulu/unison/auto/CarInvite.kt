package fr.lulu.unison.auto

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaMetadata
import fr.lulu.unison.BuildConfig
import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.model.TransportKind
import fr.lulu.unison.net.nearbyPermissions
import fr.lulu.unison.session.SessionManager
import fr.lulu.unison.ui.screens.qrBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * « Inviter » sur l'écran de la voiture. Une app de musique n'y dessine rien elle-même : la pochette est la seule grande
 * image, le QR code prend donc sa place quelques secondes. La musique continue.
 */
class CarInvite(private val context: Context, private val sessions: SessionManager, private val scope: CoroutineScope) {
    private val _card = MutableStateFlow<MediaMetadata?>(null)
    /** Ce qui s'affiche à la place du titre en cours ; null le reste du temps. */
    val card: StateFlow<MediaMetadata?> = _card.asStateFlow()
    private var hiding: Job? = null

    /** Montre le QR code, ou le cache s'il est déjà là. Rend la raison si c'est impossible. */
    suspend fun toggle(): String? {
        if (_card.value != null) { hide(); return null }
        if (!sessions.isHost) return tr(R.string.car_invite_not_yours)
        val info = sessions.joinInfo.value ?: run {
            // L'autorisation se demande sur le téléphone : rien ne doit surgir pendant qu'on conduit.
            if (!BuildConfig.FOSS && nearbyPermissions.any { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }) {
                return tr(R.string.car_invite_needs_phone)
            }
            try {
                sessions.share(if (BuildConfig.FOSS) TransportKind.LAN else TransportKind.NEARBY)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                return e.message ?: tr(R.string.couldnt_open_the_session)
            }
        }
        val png = withContext(Dispatchers.Default) {
            ByteArrayOutputStream().also { qrBitmap(info.toUri(), QR_PX, margin = 4).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }
        val uri = withContext(Dispatchers.IO) { CoverProvider.uriForInvite(context, png) }
        _card.value = MediaMetadata.Builder()
            .setTitle(tr(R.string.car_invite_title))
            .setArtist(tr(R.string.car_invite_detail, info.hostName))
            .setArtworkData(png, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .setArtworkUri(uri)
            .build()
        hiding?.cancel()
        hiding = scope.launch { delay(SHOWN_MS); clear() }
        return null
    }

    fun hide() {
        hiding?.cancel()
        clear()
    }

    private fun clear() {
        _card.value = null
        CoverProvider.forgetInvite(context)
    }

    private companion object {
        const val SHOWN_MS = 30_000L
        const val QR_PX = 512
    }
}
