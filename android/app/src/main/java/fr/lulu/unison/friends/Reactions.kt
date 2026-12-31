package fr.lulu.unison.friends

import fr.lulu.unison.library.Recommend
import fr.lulu.unison.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * « J'aime » et « Pas pour moi » dans les mixes entre amis. Ils affinent la fiche de goûts, donc les mixes du
 * lendemain ; ni les favoris ni le reste d'Unison ne changent.
 */
class Reactions(private val file: File) {
    @Serializable
    data class Liked(val track: Track)

    /** [key] : un titre ([trackKey]) ou un artiste ([artistKey]) ; [label] est son nom, pour pouvoir l'annuler. */
    @Serializable
    data class Excluded(val key: String, val label: String)

    @Serializable
    data class State(val likes: List<Liked> = emptyList(), val excluded: List<Excluded> = emptyList()) {
        val likedKeys: Set<String> get() = likes.mapTo(HashSet()) { trackKey(it.track) }
        val excludedKeys: Set<String> get() = excluded.mapTo(HashSet()) { it.key }

        fun like(track: Track, on: Boolean): State {
            val key = trackKey(track)
            val rest = likes.filterNot { trackKey(it.track) == key }
            return if (on) State((rest + Liked(track)).takeLast(MAX_LIKES), excluded.filterNot { it.key == key }) else copy(likes = rest)
        }

        fun exclude(key: String, label: String, on: Boolean): State {
            val rest = excluded.filterNot { it.key == key }
            return if (on) State(likes.filterNot { trackKey(it.track) == key }, (rest + Excluded(key, label.take(80))).takeLast(MAX_EXCLUDED)) else copy(excluded = rest)
        }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(runCatching { json.decodeFromString<State>(file.readText()) }.getOrDefault(State()))
    val state: StateFlow<State> = _state.asStateFlow()

    fun like(track: Track, on: Boolean) = write(_state.value.like(track, on))
    fun excludeTrack(track: Track, on: Boolean) = write(_state.value.exclude(trackKey(track), track.title, on))
    fun excludeArtist(name: String, on: Boolean) = write(_state.value.exclude(artistKey(Recommend.artistKey(name)), name, on))

    /** Reprend celles d'une fiche déjà sur le compte : nouveau téléphone, ou app réinstallée. */
    fun adopt(taste: Taste) {
        if (file.exists()) return
        val liked = taste.likes.toHashSet()
        write(State(
            taste.tracks.map { it.toTrack() }.filter { trackKey(it) in liked }.map(::Liked),
            taste.excluded.map { Excluded(it, it.removePrefix(ARTIST).substringBefore('|')) },
        ))
    }

    private fun write(next: State) {
        _state.value = next
        runCatching {
            val tmp = File(file.absoluteFile.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(State.serializer(), next))
            tmp.renameTo(file)
        }
    }

    companion object {
        const val MAX_LIKES = 60
        const val MAX_EXCLUDED = 100
        private const val ARTIST = "@"

        /** Le même morceau sous un autre identifiant reçoit la même réaction. */
        fun trackKey(t: Track): String = Recommend.songKey(t).take(120)
        fun artistKey(key: String): String = ARTIST + key.take(100)

        fun excludes(keys: Set<String>, t: Track): Boolean =
            keys.isNotEmpty() && (trackKey(t) in keys || Recommend.artistKeys(t).any { artistKey(it) in keys })
    }
}
