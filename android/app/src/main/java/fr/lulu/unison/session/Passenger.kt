package fr.lulu.unison.session

import fr.lulu.unison.model.QueueItem
import fr.lulu.unison.model.SessionSnapshot

/**
 * Ce qu'un passager peut demander dans la voiture de quelqu'un : ajouter, passer au suivant, retirer ses propres titres.
 * Le reste est au téléphone de la voiture. L'hôte l'applique, donc aussi aux anciennes versions, au PC et à l'iPhone ;
 * l'app du passager s'en sert pour cacher ce qui serait refusé.
 *
 * Rend la demande à appliquer, ou null si elle est refusée.
 */
fun passengerCmd(s: SessionSnapshot, cmd: Cmd, by: String): Cmd? = when (cmd) {
    // « Lire ensuite » passerait devant les autres : l'ordre appartient à la voiture.
    is Cmd.AddTrack -> cmd.copy(playNext = false)
    is Cmd.AddTracks -> cmd.copy(playNext = false, auto = false)
    // Une ancienne version croit lancer une liste entière : seul le titre touché s'ajoute.
    is Cmd.PlayTracks -> cmd.tracks.getOrNull(cmd.index)?.let { Cmd.AddTrack(it) }
    Cmd.Skip -> cmd
    is Cmd.Remove -> cmd.takeIf { s.queue.any { it.uid == cmd.uid && it.addedBy == by } }
    else -> null
}

/** Titres de la file (passés compris) ajoutés par [id]. */
fun SessionSnapshot.addedBy(id: String): Int =
    (history + listOfNotNull(anchor.item) + queue).count { it.addedBy == id && it.addedBy != QueueItem.AUTO }

/**
 * Le son du téléphone d'un passager : coupé en montant en voiture (elle joue déjà la musique), rendu comme avant en
 * quittant la session. Entre les deux, le passager fait ce qu'il veut, et le son ne revient pas tout seul quand la
 * voiture s'arrête.
 */
class PassengerSound(private val on: () -> Boolean, private val set: (Boolean) -> Unit) {
    private var before: Boolean? = null

    fun inCar() {
        if (before == null) before = on()
        set(false)
    }

    fun left() {
        before?.let(set)
        before = null
    }
}
