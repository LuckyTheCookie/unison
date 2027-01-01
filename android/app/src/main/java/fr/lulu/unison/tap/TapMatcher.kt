package fr.lulu.unison.tap

import kotlin.math.abs

/**
 * Décide quel téléphone vient d'être touché : celui qui a senti un choc au même moment que nous. S'il y en a plusieurs
 * (une table secouée, une fête), le plus simultané l'emporte, puis le plus proche.
 */
class TapMatcher(private val windowMs: () -> Int = { TapTuning.WINDOW_MS }) {
    /** Un choc de l'autre, ramené à notre horloge. [doubt] : l'imprécision de cette conversion, en millisecondes. */
    data class Remote(val peer: String, val at: Long, val doubt: Long, val rssi: Float)
    data class Match(val peer: String, val mine: Long, val theirs: Long) { val gap get() = abs(mine - theirs) }

    private val mine = ArrayDeque<Shock>()
    private val theirs = ArrayDeque<Remote>()

    fun mine(shock: Shock): Match? {
        mine.addLast(shock)
        while (mine.size > KEEP) mine.removeFirst()
        return best()
    }

    fun theirs(shock: Remote): Match? {
        theirs.addLast(shock)
        while (theirs.size > KEEP) theirs.removeFirst()
        return best()
    }

    fun forget(peer: String) { theirs.removeAll { it.peer == peer } }

    private fun best(): Match? = theirs.flatMap { t ->
        mine.filter { m -> abs(m.at - t.at) <= windowMs() + t.doubt.coerceIn(0, MAX_DOUBT_MS) }.map { t to Match(t.peer, it.at, t.at) }
    }.minWithOrNull(compareBy<Pair<Remote, Match>> { it.second.gap / SAME_MS }.thenByDescending { it.first.rssi })?.second

    private companion object {
        const val KEEP = 8
        const val MAX_DOUBT_MS = 60L
        /** Deux écarts plus proches que ça ne disent rien : c'est le signal qui départage. */
        const val SAME_MS = 25L
    }
}
