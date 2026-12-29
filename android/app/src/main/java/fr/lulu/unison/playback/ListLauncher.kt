package fr.lulu.unison.playback

import fr.lulu.unison.library.NowPlayingContext
import fr.lulu.unison.library.PlayContext
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.model.Track
import fr.lulu.unison.session.Cmd
import fr.lulu.unison.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Ce qu'on lance : [index] est le titre touché ; [whole] vaut pour « tout lire », un mix ou une playlist entière. */
data class Launch(
    val tracks: List<Track>,
    val index: Int = 0,
    val from: PlayContext? = null,
    val whole: Boolean = false,
    val shuffle: Boolean = false,
)

/** Lance une liste depuis n'importe où (app, widgets, voiture), avec la même règle partout. */
class ListLauncher(
    private val sessions: SessionManager,
    private val nowPlaying: NowPlayingContext,
    private val scope: CoroutineScope,
    /** Cesse de piloter un autre appareil, pour que la musique se joue ici. */
    private val takeBack: () -> Unit,
) {
    enum class Outcome { STARTED, QUEUED, REFUSED }

    /** À appeler depuis le fil principal. [here] : la musique doit sortir de ce téléphone (voiture). */
    fun launch(what: Launch, here: Boolean = false): Outcome {
        if (here) here()
        val s = sessions.snapshot.value
        if (s.blind != null) return Outcome.REFUSED
        val cmd = command(s, what, sessions.riding.value) ?: return Outcome.REFUSED
        if (cmd is Cmd.PlayTracks) {
            val chosen = what.tracks.getOrNull(what.index)?.id?.takeIf { !what.whole }
            scope.launch { nowPlaying.set(what.from, what.tracks.map { it.id }, chosen) }
        }
        sessions.send(cmd)
        return if (cmd is Cmd.PlayTracks) Outcome.STARTED else Outcome.QUEUED
    }

    /** Ce qui suit joue sur ce téléphone : on cesse de piloter un autre appareil, et le son revient ici. */
    fun here() {
        takeBack()
        if (sessions.isHost && !sessions.snapshot.value.shared) sessions.setListenHere(true)
    }

    companion object {
        /**
         * Seul, un titre touché part tout de suite, avec la suite de sa liste. À plusieurs, il s'ajoute à la file commune
         * plutôt que de couper ce que tout le monde écoute ; une liste entière la remplace, c'est une action explicite.
         */
        fun command(s: SessionSnapshot, what: Launch, passenger: Boolean = false): Cmd? {
            if (what.tracks.isEmpty()) return null
            // Dans la voiture de quelqu'un, rien ne remplace la file : même une liste entière s'y ajoute.
            if (passenger) return if (what.whole) Cmd.AddTracks(if (what.shuffle) what.tracks.shuffled() else what.tracks) else what.tracks.getOrNull(what.index)?.let { Cmd.AddTrack(it) }
            if (what.whole) return Cmd.PlayTracks(what.tracks, 0, shuffle = what.shuffle)
            val track = what.tracks.getOrNull(what.index) ?: return null
            return if (s.shared && s.anchor.item != null) Cmd.AddTrack(track) else Cmd.PlayTracks(what.tracks, what.index)
        }
    }
}
