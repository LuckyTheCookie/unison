package fr.lulu.unison.playback

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import fr.lulu.unison.UnisonApp

/** « Lecture » demandée alors que l'app est fermée (casque, voiture, vignette du système après un redémarrage). */
@OptIn(UnstableApi::class)
class ResumeReceiver : MediaButtonReceiver() {
    /** Démarrer le service sans rien à jouer ferait planter l'app : Android exige alors une lecture. */
    override fun shouldStartForegroundService(context: Context, intent: Intent): Boolean {
        val graph = (context.applicationContext as UnisonApp).graph
        val s = graph.sessions.snapshot.value
        val next = listOfNotNull(s.anchor.item) + s.queue
        return next.any { graph.playableHere(it.track) }
    }
}
