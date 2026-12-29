package fr.lulu.unison.auto

import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.graphics.drawable.Icon
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import fr.lulu.unison.R
import fr.lulu.unison.UnisonApp
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.widget.WidgetActions
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * En passant du mode voiture à Waze ou Maps, Unison reste dans un coin de l'écran : pochette, précédent, pause, suivant.
 * Hors du mode voiture, quitter l'app ne laisse aucune fenêtre.
 */
class CarWindow(private val activity: ComponentActivity, private val carMode: StateFlow<Boolean>, private val snapshot: StateFlow<SessionSnapshot>) {
    /** L'app est réduite à sa petite fenêtre. */
    var small by mutableStateOf(false)
        private set

    fun attach() {
        resized(activity.isInPictureInPictureMode)
        activity.addOnPictureInPictureModeChangedListener { info ->
            resized(info.isInPictureInPictureMode)
            // Fermée par sa croix, et non agrandie : on a fini avec le mode voiture.
            if (!small && activity.lifecycle.currentState == Lifecycle.State.CREATED) (activity.application as UnisonApp).graph.car.setCarMode(false)
        }
        activity.lifecycleScope.launch {
            combine(carMode, snapshot) { on, s -> (on && s.anchor.item != null) to s.anchor.playing }.distinctUntilChanged().collect { (on, playing) ->
                // Certains téléphones n'ont pas de petite fenêtre : on s'en passe.
                runCatching { activity.setPictureInPictureParams(params(on, playing)) }
            }
        }
    }

    private fun resized(on: Boolean) {
        small = on
        (activity.application as UnisonApp).graph.smallWindow.value = on
    }

    private fun params(on: Boolean, playing: Boolean) = PictureInPictureParams.Builder()
        .setAutoEnterEnabled(on)
        .setAspectRatio(Rational(1, 1))
        .setActions(
            listOf(
                action(R.drawable.ic_prev_fill, R.string.previous, WidgetActions.PREVIOUS),
                if (playing) action(R.drawable.ic_pause_fill, R.string.pause, WidgetActions.PAUSE) else action(R.drawable.ic_play_fill, R.string.play_button_description, WidgetActions.PLAY),
                action(R.drawable.ic_next_fill, R.string.next_track_button, WidgetActions.NEXT),
            ),
        )
        .build()

    private fun action(icon: Int, label: Int, what: String) =
        RemoteAction(Icon.createWithResource(activity, icon), tr(label), tr(label), WidgetActions.intent(activity, what))
}
