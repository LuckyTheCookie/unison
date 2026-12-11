package fr.lulu.unison.account

/**
 * Quand une synchro relit le compte. Les écoutes faites ici partent toujours ; le reste n'est relu que si la table a
 * changé sur le compte (d'après `sync_marks`) ou ici. Même logique que `parts_due` dans l'app PC.
 */
object SyncGate {
    /** Même sans changement signalé, tout est relu à ce rythme, au cas où une marque aurait été manquée. */
    const val FULL_EVERY_MS = 30 * 60_000L

    /** Date du dernier changement enregistré sur le compte, table par table. */
    data class Marks(val favorites: String?, val playlists: String?, val playEvents: String?)

    data class Parts(val plays: Boolean, val favorites: Boolean, val playlists: Boolean)

    private val ALL = Parts(plays = true, favorites = true, playlists = true)

    /**
     * Les parties à refaire. [before] (marques et heure de la dernière relecture complète) est null au lancement, et
     * [marks] null si le serveur ne sait pas encore les donner : tout est alors relu, comme avant.
     */
    fun due(before: Pair<Marks, Long>?, marks: Marks?, now: Long): Parts {
        if (before == null || marks == null) return ALL
        val (seen, fullAt) = before
        val stale = now - fullAt >= FULL_EVERY_MS
        return Parts(
            plays = stale || seen.playEvents != marks.playEvents,
            favorites = stale || seen.favorites != marks.favorites,
            playlists = stale || seen.playlists != marks.playlists,
        )
    }

    /** Une pochette qui a un sens sur un autre appareil : une adresse web, pas un fichier de ce téléphone. */
    fun sharedCover(cover: String): String =
        if (cover.startsWith("https://") || cover.startsWith("http://")) cover else ""
}
