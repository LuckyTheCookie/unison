package fr.lulu.unison.auto

import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.i18n.trackCountLabel
import fr.lulu.unison.library.HomeMix
import fr.lulu.unison.library.LibraryEntry
import fr.lulu.unison.library.PlayContext
import fr.lulu.unison.library.PlaylistSummary
import fr.lulu.unison.library.SmartPlaylist
import fr.lulu.unison.model.Track
import fr.lulu.unison.playback.Launch

/** Ce que la voiture lit de la bibliothèque (une version en mémoire sert aux tests). */
interface CarSource {
    suspend fun favorites(): List<Track>
    suspend fun playlists(): List<PlaylistSummary>
    suspend fun playlistTracks(pid: Long): List<Track>
    suspend fun recent(): List<Track>
    suspend fun downloads(): List<Track>
    suspend fun smart(): Map<SmartPlaylist, List<Track>>
    /** « Ton mix », composé à la demande : un autre à chaque fois. */
    suspend fun mix(): List<Track> = emptyList()
    /** Les mixes de l'accueil du téléphone. */
    suspend fun homeMixes(): List<HomeMix> = emptyList()
    /** Le titre peut se lire maintenant : réseau présent, titre téléchargé ou fichier du téléphone. */
    fun playable(track: Track): Boolean
    /** Tout ce que contient la bibliothèque, pour y chercher. */
    suspend fun entries(): List<LibraryEntry>
}

/** Une ligne ou une carte de l'écran de la voiture. */
data class CarRow(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val cover: String = "",
    /** Icône de l'app, pour ce qui n'a pas de pochette. */
    val icon: Int = 0,
    /** S'ouvre sur une liste ; sinon, la toucher lance la musique. */
    val opens: Boolean = false,
    /** Titre de la rangée où elle se range. */
    val group: String = "",
)

/**
 * L'arbre qu'Android Auto affiche : quatre onglets, puis leurs listes. L'identifiant d'une ligne suffit à retrouver sa
 * liste : la voiture ne renvoie que lui.
 */
class CarLibrary(private val source: CarSource) {
    /** Résultats de la dernière recherche faite depuis la voiture. */
    @Volatile
    private var found: List<Track> = emptyList()

    fun showResults(tracks: List<Track>) { found = tracks }

    suspend fun results(): List<CarRow> = tracks(SEARCH).orEmpty()

    /** Les onglets : Android Auto n'en montre que quatre. */
    fun tabs(): List<CarRow> = listOf(
        CarRow(HOME, tr(R.string.tab_home), icon = R.drawable.ic_home_fill, opens = true),
        CarRow(FAVORITES, tr(R.string.favorites), icon = R.drawable.ic_heart_fill, opens = true),
        CarRow(PLAYLISTS, tr(R.string.playlists), icon = R.drawable.ic_library_fill, opens = true),
        CarRow(OFFLINE, tr(R.string.car_tab_offline), icon = R.drawable.ic_download_line, opens = true),
    )

    /** Vrai si les lignes de [id] se montrent en grandes cartes plutôt qu'en liste. */
    fun isGrid(id: String) = id == HOME || id == PLAYLISTS

    /** Les lignes de [id] ; null si cet endroit n'existe pas (ou plus). */
    suspend fun children(id: String): List<CarRow>? = when (id) {
        ROOT -> tabs()
        HOME -> home()
        PLAYLISTS -> playlists()
        FAVORITES, OFFLINE -> tracks(id, shuffle = true)
        else -> if (id.startsWith(PLAYLIST)) tracks(id, all = true, shuffle = true) else null
    }

    /** La ligne [id] seule. */
    suspend fun item(id: String): CarRow? {
        if (id == ROOT) return CarRow(ROOT, tr(R.string.app_name), opens = true)
        tabs().firstOrNull { it.id == id }?.let { return it }
        val parent = if (id.startsWith(TRACK)) TrackId.parse(id)?.list else id.removePrefix(SHUFFLE).removePrefix(ALL).takeIf { it != id }
        return listOfNotNull(parent, PLAYLISTS, HOME).firstNotNullOfOrNull { p -> children(p)?.firstOrNull { it.id == id } }
    }

    /**
     * Les six raccourcis du mode voiture. Une playlist y revient d'abord, avec les favoris et ce qui est téléchargé ; les
     * sélections composées toutes seules complètent. [launch] sait lancer chacun.
     */
    suspend fun shortcuts(): List<CarRow> {
        suspend fun whole(list: String, title: String): CarRow? =
            load(list)?.tracks?.firstOrNull()?.let { CarRow(ALL + list, title, cover = it.cover) }
        val lists = playlists().map { it.copy(id = ALL + it.id, opens = false) }
        val fixed = listOfNotNull(whole(FAVORITES, tr(R.string.favorites)), whole(OFFLINE, tr(R.string.car_tab_offline)))
        val mix = mixRow()
        val smart = home().filter { it.id.startsWith(SMART) || it.id.startsWith(HOME_MIX) }.map { it.copy(id = ALL + it.id) }
        val first = lists.take(SHORTCUTS - fixed.size - if (mix == null) 0 else 1)
        return (listOfNotNull(mix) + fixed.take(1) + first + fixed.drop(1) + smart).take(SHORTCUTS)
    }

    /** Ce que lance la ligne [id] : la liste entière, même si seuls les premiers titres étaient affichés. */
    suspend fun launch(id: String): Launch? {
        if (id.startsWith(TRACK)) {
            val t = TrackId.parse(id) ?: return null
            val list = load(t.list) ?: return null
            // La liste a pu changer depuis l'affichage : la place ne sert qu'à départager un titre présent deux fois.
            val i = if (list.tracks.getOrNull(t.index)?.id == t.track) t.index else list.tracks.indexOfFirst { it.id == t.track }
            return when {
                i < 0 -> null
                // Les autres résultats d'une recherche ne sont pas une suite : la radio automatique s'en charge.
                t.list == SEARCH -> Launch(listOf(list.tracks[i]))
                else -> Launch(list.tracks, i, list.from)
            }
        }
        val shuffle = id.startsWith(SHUFFLE)
        val list = load(id.removePrefix(SHUFFLE).removePrefix(ALL)) ?: return null
        return if (list.tracks.isEmpty()) null else Launch(list.tracks, 0, list.from, whole = true, shuffle = shuffle)
    }

    private class Loaded(val tracks: List<Track>, val from: PlayContext?)

    private suspend fun load(list: String): Loaded? = when {
        list == FAVORITES -> Loaded(source.favorites(), PlayContext.Favorites)
        list == OFFLINE -> Loaded(source.downloads(), PlayContext.Downloads)
        list == RECENT -> Loaded(source.recent(), null)
        list == SEARCH -> Loaded(found, null)
        list == MIX -> Loaded(source.mix(), PlayContext.mark("mix", tr(R.string.your_mix)))
        list.startsWith(HOME_MIX) -> source.homeMixes().firstOrNull { it.key == list.removePrefix(HOME_MIX) }?.let { Loaded(it.tracks, PlayContext.mark(it.key, it.title)) }
        list.startsWith(SMART) -> SmartPlaylist.of(list.removePrefix(SMART))?.let { kind ->
            source.smart()[kind]?.let { Loaded(it, PlayContext.smart(kind, it.firstOrNull()?.cover)) }
        }
        list.startsWith(PLAYLIST) -> list.removePrefix(PLAYLIST).toLongOrNull()?.let { pid ->
            source.playlists().firstOrNull { it.pid == pid }?.let { Loaded(source.playlistTracks(pid), PlayContext.playlist(pid, it.name, it.cover)) }
        }
        else -> null
    }?.let { l -> Loaded(l.tracks.filter(source::playable), l.from) }

    /** La ligne « Ton mix » ; absente tant qu'il n'y a rien à mélanger. Sa pochette est celle du dernier favori. */
    private suspend fun mixRow(): CarRow? {
        val cover = source.favorites().firstOrNull(source::playable) ?: source.entries().firstOrNull { source.playable(it.track) }?.track ?: return null
        return CarRow(MIX, tr(R.string.your_mix), tr(R.string.your_tracks_shuffled), cover.cover, group = tr(R.string.car_for_you))
    }

    private suspend fun home(): List<CarRow> {
        val mixes = source.homeMixes().filter { m -> m.tracks.any(source::playable) }.take(MAX_MIXES)
            .map { CarRow(HOME_MIX + it.key, it.title, it.subtitle, it.covers.firstOrNull().orEmpty(), group = tr(R.string.car_for_you)) }
        val forYou = source.smart().mapNotNull { (kind, all) ->
            val tracks = all.filter(source::playable)
            if (tracks.isEmpty()) null
            else CarRow(SMART + kind.id, tr(kind.title), trackCountLabel(tracks.size), tracks.first().cover, group = tr(R.string.car_for_you))
        }
        return listOfNotNull(mixRow()) + mixes + forYou + tracks(RECENT, max = MAX_RECENT, group = tr(R.string.listen_again)).orEmpty()
    }

    private suspend fun playlists(): List<CarRow> = source.playlists().take(MAX_ROWS).mapNotNull { p ->
        val n = source.playlistTracks(p.pid).count(source::playable)
        if (n == 0) null else CarRow(PLAYLIST + p.pid, p.name, trackCountLabel(n), p.cover.orEmpty(), opens = true)
    }

    private suspend fun tracks(list: String, all: Boolean = false, shuffle: Boolean = false, max: Int = MAX_ROWS, group: String = ""): List<CarRow>? {
        val tracks = load(list)?.tracks ?: return null
        val top = if (tracks.isEmpty()) emptyList() else listOfNotNull(
            if (all) CarRow(ALL + list, tr(R.string.play_all), icon = R.drawable.ic_play_fill) else null,
            if (shuffle) CarRow(SHUFFLE + list, tr(R.string.car_shuffle), icon = R.drawable.ic_shuffle_line) else null,
        )
        return top + tracks.take(max - top.size).mapIndexed { i, t ->
            CarRow(TrackId(list, i, t.id).toString(), t.title, t.artist, t.cover, group = group)
        }
    }

    /** « titre/liste/place/identifiant » : l'identifiant vient en dernier, il peut contenir des « / ». */
    private data class TrackId(val list: String, val index: Int, val track: String) {
        override fun toString() = "$TRACK$list/$index/$track"

        companion object {
            fun parse(id: String): TrackId? {
                val p = id.removePrefix(TRACK).split('/', limit = 3)
                return if (p.size < 3) null else TrackId(p[0], p[1].toIntOrNull() ?: return null, p[2])
            }
        }
    }

    companion object {
        const val ROOT = "root"
        const val HOME = "home"
        const val FAVORITES = "favorites"
        const val PLAYLISTS = "playlists"
        const val OFFLINE = "offline"
        const val RECENT = "recent"
        const val SEARCH = "search"
        const val SMART = "smart:"
        const val MIX = "mix"
        const val HOME_MIX = "mix:"
        const val PLAYLIST = "playlist:"
        const val ALL = "all:"
        const val SHUFFLE = "shuffle:"
        const val TRACK = "track/"
        /** Au-delà, une liste n'est pas lisible en conduisant ; toute la liste est quand même lancée. */
        const val MAX_ROWS = 100
        const val MAX_RECENT = 12
        const val MAX_MIXES = 6
        const val SHORTCUTS = 6
    }
}

/** Une page de la liste ; Android Auto demande tout d'un coup, avec une taille énorme. */
internal fun <T> List<T>.page(page: Int, size: Int): List<T> {
    if (size <= 0 || page < 0) return this
    val from = page.toLong() * size
    return if (from >= this.size) emptyList() else subList(from.toInt(), minOf(from + size, this.size.toLong()).toInt())
}
