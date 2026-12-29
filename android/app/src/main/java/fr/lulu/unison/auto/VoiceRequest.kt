package fr.lulu.unison.auto

import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.library.LibraryEntry
import fr.lulu.unison.library.LibrarySearch
import fr.lulu.unison.library.LibrarySource
import fr.lulu.unison.library.PlayContext
import fr.lulu.unison.library.PlaylistSummary
import fr.lulu.unison.library.Recommend
import fr.lulu.unison.library.SmartPlaylist
import fr.lulu.unison.model.Track
import fr.lulu.unison.playback.Launch

/** Ce qu'une demande vocale peut lancer. */
sealed interface VoiceAnswer {
    data class Play(val what: Launch) : VoiceAnswer
    /** Rien de précis demandé : la file reprend où elle en était. */
    data object Resume : VoiceAnswer
    /** À dire au conducteur : introuvable, pas de réseau, rien à lire. */
    data class Sorry(val message: String) : VoiceAnswer
}

/**
 * Comprend « mets … sur Unison », venu de l'Assistant de la voiture ou du micro du mode voiture. Ce que l'on possède
 * passe d'abord : une playlist ou un titre à soi l'emporte sur un homonyme de YouTube Music.
 */
class VoiceRequest(
    private val source: CarSource,
    /** Les titres trouvés dans le catalogue ; lève une exception si le réseau manque. */
    private val catalog: suspend (String) -> List<Track>,
    private val online: () -> Boolean,
    private val canResume: () -> Boolean,
) {
    suspend fun answer(said: String): VoiceAnswer {
        val q = LibrarySearch.normalize(said)
        if (q.isEmpty()) return anything()
        named(q)?.let { return VoiceAnswer.Play(it) }

        val mine = source.entries().filter { source.playable(it.track) }
        ofArtist(q, mine.map { it.track })?.let { return VoiceAnswer.Play(it) }
        inLibrary(q, mine)?.let { return VoiceAnswer.Play(Launch(listOf(it))) }

        if (!online()) return VoiceAnswer.Sorry(tr(R.string.car_offline_not_downloaded))
        val found = try {
            catalog(said.trim())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return VoiceAnswer.Sorry(tr(R.string.car_no_network))
        }
        val first = found.firstOrNull() ?: return VoiceAnswer.Sorry(tr(R.string.car_nothing_found, said.trim()))
        // Les autres résultats d'un titre sont surtout ses reprises : la radio automatique fera mieux la suite.
        return VoiceAnswer.Play(ofArtist(q, found) ?: Launch(listOf(first)))
    }

    /** Les titres qui répondent à une recherche écrite ou dite, les siens d'abord. */
    suspend fun search(query: String): List<Track> {
        val mine = LibrarySearch.search(query, source.entries(), MAX_FOUND).map { it.track }.filter(source::playable)
        val others = if (!online()) emptyList() else try {
            catalog(query.trim())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        return (mine.take(MAX_MINE) + others + mine).distinctBy { it.id }.take(MAX_FOUND)
    }

    /** « Mets de la musique » : la file en cours, sinon les favoris, sinon ce qu'on a écouté. */
    private suspend fun anything(): VoiceAnswer {
        if (canResume()) return VoiceAnswer.Resume
        val favorites = source.favorites().filter(source::playable)
        if (favorites.isNotEmpty()) return VoiceAnswer.Play(Launch(favorites, from = PlayContext.Favorites, whole = true, shuffle = true))
        val mix = source.mix().filter(source::playable)
        if (mix.isNotEmpty()) return VoiceAnswer.Play(Launch(mix, from = PlayContext.mark("mix", tr(R.string.your_mix)), whole = true))
        val other = source.downloads().ifEmpty { source.recent() }.filter(source::playable)
        if (other.isNotEmpty()) return VoiceAnswer.Play(Launch(other, whole = true))
        return VoiceAnswer.Sorry(tr(if (online()) R.string.car_nothing_yet else R.string.car_nothing_downloaded))
    }

    /** Une liste appelée par son nom : favoris, téléchargements, playlist composée toute seule, playlist à soi. */
    private suspend fun named(q: String): Launch? {
        val name = q.split(' ').dropWhile { it in LIST_WORDS }.joinToString(" ").ifEmpty { q }
        fun called(title: String) = LibrarySearch.normalize(title).let { it == q || it == name }
        if (called(tr(R.string.favorites)) || name in FAVORITE_WORDS) return whole(source.favorites(), PlayContext.Favorites)
        if (called(tr(R.string.car_tab_offline)) || name in OFFLINE_WORDS) return whole(source.downloads(), PlayContext.Downloads)
        if (called(tr(R.string.your_mix)) || name in MIX_WORDS) whole(source.mix(), PlayContext.mark("mix", tr(R.string.your_mix)))?.let { return it }
        source.homeMixes().firstOrNull { called(it.title) }?.let { m -> whole(m.tracks, PlayContext.mark(m.key, m.title))?.let { return it } }
        val lists = source.playlists()
        val asked = q.split(' ').takeWhile { it in LIST_WORDS }.any { it == "playlist" || it == "liste" }
        val playlist = lists.firstOrNull { called(it.name) }
            // « Ma playlist vacances » trouve « Route des vacances » ; sans le mot « playlist », ce serait trop deviner.
            ?: if (asked) lists.firstOrNull { p -> LibrarySearch.normalize(p.name).split(' ').containsAll(name.split(' ')) } else null
        if (playlist != null) return whole(source.playlistTracks(playlist.pid), playlist.context())
        val smart = SmartPlaylist.entries.firstOrNull { called(tr(it.title)) } ?: return null
        return whole(source.smart()[smart].orEmpty(), PlayContext.smart(smart))
    }

    private fun PlaylistSummary.context() = PlayContext.playlist(pid, name, cover)

    private fun whole(tracks: List<Track>, from: PlayContext): Launch? =
        tracks.filter(source::playable).takeIf { it.isNotEmpty() }?.let { Launch(it, from = from, whole = true) }

    /** La demande est exactement le nom d'un artiste : ses titres. */
    private fun ofArtist(q: String, tracks: List<Track>): Launch? {
        val his = tracks.distinctBy { it.id }.filter { t ->
            LibrarySearch.normalize(t.artist) == q || Recommend.artistKeys(t).any { it == q }
        }
        return if (his.isEmpty()) null else Launch(his, whole = true)
    }

    /** « Titre », « titre de artiste » : il faut que tous les mots de la demande soient dans le titre et l'artiste. */
    private fun inLibrary(q: String, entries: List<LibraryEntry>): Track? {
        val hits = LibrarySearch.search(q.split(' ').filterNot { it in LINK_WORDS }.joinToString(" ").ifEmpty { q }, entries)
            .ifEmpty { LibrarySearch.search(q, entries) }
        // Le nom d'une playlist fait aussi remonter ses titres : ici, seul le titre lui-même compte.
        return hits.firstOrNull { hit ->
            val words = LibrarySearch.normalize(hit.track.title).split(' ')
            val said = q.split(' ')
            words.any { it !in LINK_WORDS && it in said } &&
                said.all { it in LINK_WORDS || it in words || it in LibrarySearch.normalize(hit.track.artist).split(' ') }
        }?.track
    }

    companion object {
        /**
         * Ce qui est demandé dans une phrase dite au micro : « Mets Nora Velt sur Unison » donne « Nora Velt ». L'Assistant
         * fait déjà ce tri ; la reconnaissance vocale du téléphone rend la phrase entière.
         */
        fun asked(said: String): String {
            val words = said.trim().trimEnd('.', '!', '?').split(Regex("\\s+")).filter { it.isNotEmpty() }
            fun plain(w: String) = LibrarySearch.normalize(w)
            var from = 0
            if (words.isNotEmpty() && plain(words[0]) in VERBS) {
                from = 1
                // « Mets-moi » s'écrit parfois en deux mots ; seul, « Moi… » commence un vrai titre.
                if (words.size > 1 && plain(words[1]) == "moi") from = 2
            } else if (words.size > 1 && plain(words[0]) == "listen" && plain(words[1]) == "to") from = 2
            val end = if (words.size - from >= 2 && plain(words.last()) == "unison" && plain(words[words.size - 2]) in setOf("sur", "on", "in", "dans")) words.size - 2 else words.size
            val rest = words.subList(from, end).joinToString(" ")
            return if (plain(rest) in ANYTHING) "" else rest
        }

        private val VERBS = setOf("mets", "met", "mets moi", "mettre", "joue", "joue moi", "jouer", "lance", "lance moi", "lancer", "ecoute", "ecouter", "play")
        private val ANYTHING = setOf("", "de la musique", "la musique", "musique", "some music", "music")
        private const val MAX_FOUND = 40
        /** Place laissée aux titres de la bibliothèque avant ceux du catalogue. */
        private const val MAX_MINE = 10
        private val LIST_WORDS = setOf("ma", "mes", "la", "les", "le", "playlist", "liste", "my", "the", "de", "of")
        private val LINK_WORDS = setOf("de", "du", "des", "d", "par", "by", "the", "la", "le", "les", "l", "from", "of")
        private val FAVORITE_WORDS = setOf("favoris", "favorites", "favourites", "titres likes", "titres aimes", "coups de coeur", "liked songs", "favorite songs")
        private val MIX_WORDS = setOf("mix", "mon mix", "ton mix", "my mix", "your mix")
        private val OFFLINE_WORDS = setOf("telechargements", "titres telecharges", "musique telechargee", "downloads", "downloaded songs", "hors ligne", "offline")
    }
}
