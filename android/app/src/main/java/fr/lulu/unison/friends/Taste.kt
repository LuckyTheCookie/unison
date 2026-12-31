package fr.lulu.unison.friends

import fr.lulu.unison.account.SyncGate
import fr.lulu.unison.importer.ImportMatch
import fr.lulu.unison.library.LocalTrackId
import fr.lulu.unison.library.Play
import fr.lulu.unison.library.Recommend
import fr.lulu.unison.model.Track
import fr.lulu.unison.source.SourceTrackId
import fr.lulu.unison.tap.Covers
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlin.math.pow
import kotlin.math.roundToInt

@Serializable
data class TasteArtist(@SerialName("n") val name: String, @SerialName("w") val weight: Int) {
    val key: String get() = Recommend.artistKey(name)
}

@Serializable
data class TasteTrack(
    val id: String,
    @SerialName("t") val title: String,
    @SerialName("a") val artist: String,
    @SerialName("b") val album: String = "",
    @SerialName("c") val cover: String = "",
    @SerialName("d") val durationMs: Long = 0,
    @SerialName("e") val explicit: Boolean = false,
    @SerialName("w") val weight: Int,
) {
    fun toTrack() = Track(id, title, artist, album, cover, durationMs, explicit)
}

@Serializable
data class TasteGenre(@SerialName("n") val name: String, @SerialName("w") val weight: Int)

/**
 * Le résumé des goûts d'une personne : ce que ses amis peuvent voir, et rien d'autre. Ni dates, ni nombre d'écoutes ;
 * les poids vont de 1 à 1000, du moins au plus aimé.
 */
@Serializable
data class Taste(
    @SerialName("artists") val artists: List<TasteArtist> = emptyList(),
    @SerialName("tracks") val tracks: List<TasteTrack> = emptyList(),
    @SerialName("genres") val genres: List<TasteGenre> = emptyList(),
    /** Titres du mix à deux marqués « J'aime » (voir [Reactions.trackKey]). */
    @SerialName("likes") val likes: List<String> = emptyList(),
    /** Titres et artistes marqués « Pas pour moi » : les deux téléphones doivent les écarter du même mix. */
    @SerialName("no") val excluded: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = artists.isEmpty() && tracks.isEmpty()

    fun toJson(): JsonObject = json.encodeToJsonElement(this).jsonObject

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Null pour une fiche illisible. Les tailles sont bornées : la fiche vient du téléphone d'un autre. */
        fun parse(o: JsonObject?): Taste? = o?.let { runCatching { json.decodeFromJsonElement<Taste>(it) }.getOrNull() }?.run {
            Taste(
                artists.filter { it.name.isNotBlank() && it.weight in 1..1000 }.take(TasteCard.ARTISTS),
                tracks.filter { it.id.length in 1..128 && it.title.isNotBlank() && it.weight in 1..1000 && !LocalTrackId.isLocal(it.id) && !SourceTrackId.isSource(it.id) }
                    .take(TasteCard.TRACKS).map { if (Covers.trusted(it.cover)) it else it.copy(cover = "") },
                genres.filter { it.name.isNotBlank() && it.weight in 1..1000 }.take(TasteCard.GENRES),
                likes.take(Reactions.MAX_LIKES), excluded.take(Reactions.MAX_EXCLUDED),
            )
        }
    }
}

/** Compose la fiche de goûts à partir de ce que le téléphone sait déjà. */
object TasteCard {
    const val ARTISTS = 30
    const val TRACKS = 80
    const val GENRES = 8
    /** Le serveur refuse plus de 40 000 octets, espaces ajoutés par sa mise en forme compris. */
    private const val MAX_BYTES = 38_000
    private const val PER_ARTIST = 8
    private const val DAY_MS = 86_400_000.0

    class Source(
        val plays: List<Play> = emptyList(),
        val favorites: List<Track> = emptyList(),
        val playlists: List<List<Track>> = emptyList(),
        val hidden: Set<String> = emptySet(),
        val hiddenArtists: Set<String> = emptySet(),
        val reactions: Reactions.State = Reactions.State(),
    )

    private class Score(var track: Track) { var weight = 0.0 }

    /** [genreOf] : le genre d'un artiste (par sa clé), ou null tant qu'on ne le connaît pas. */
    fun build(from: Source, now: Long, genreOf: (String) -> String? = { null }): Taste {
        val excluded = from.reactions.excludedKeys
        val songs = LinkedHashMap<String, Score>()
        fun add(t: Track, weight: Double) {
            if (LocalTrackId.isLocal(t.id) || t.id in from.hidden || Recommend.isHiddenArtist(t, from.hiddenArtists)) return
            if (t.title.isBlank() || Recommend.mainArtist(t).isEmpty() || Reactions.excludes(excluded, t)) return
            val s = songs.getOrPut(Reactions.trackKey(t)) { Score(t) }
            // Un titre d'une source personnelle ne se lit pas chez un ami : l'autre version le remplace.
            if (SourceTrackId.isSource(s.track.id) && !SourceTrackId.isSource(t.id)) s.track = t
            s.weight += weight
        }
        for (p in from.plays) add(p.track, OLD + (1 - OLD) * 0.5.pow(((now - p.at).coerceAtLeast(0) / DAY_MS) / HALF_LIFE_DAYS))
        from.favorites.forEach { add(it, FAVORITE) }
        from.playlists.forEach { list -> list.distinctBy { it.id }.forEach { add(it, PLAYLIST) } }
        from.reactions.likes.forEach { add(it.track, LIKE) }

        val artists = HashMap<String, Double>()
        val names = HashMap<String, HashMap<String, Int>>()
        for (s in songs.values) {
            // Un titre en boucle ne fait pas à lui seul un artiste préféré.
            val w = s.weight.pow(0.7)
            ImportMatch.artists(s.track.artist).distinctBy(Recommend::artistKey).forEachIndexed { i, name ->
                val key = Recommend.artistKey(name)
                if (key.isEmpty() || key in from.hiddenArtists || Reactions.artistKey(key) in excluded) return@forEachIndexed
                artists.merge(key, if (i == 0) w else w * GUEST, Double::plus)
                names.getOrPut(key) { HashMap() }.merge(name, 1, Int::plus)
            }
        }
        val topArtists = ranked(artists).take(ARTISTS).map { (key, w) ->
            TasteArtist(names.getValue(key).entries.minWith(compareBy({ -it.value }, { it.key })).key.take(80), w)
        }

        val perArtist = HashMap<String, Int>()
        val topTracks = ranked(songs.mapValues { it.value.weight }).asSequence()
            .map { (key, w) -> songs.getValue(key).track to w }
            .filter { (t, _) -> !SourceTrackId.isSource(t.id) && t.id.length <= 128 && perArtist.merge(Recommend.mainArtist(t), 1, Int::plus)!! <= PER_ARTIST }
            .take(TRACKS)
            .map { (t, w) ->
                TasteTrack(t.id, t.title.take(120), t.artist.take(100), t.album.take(80), SyncGate.sharedCover(t.cover).takeIf { it.length <= 300 }.orEmpty(), t.durationMs, t.explicit, w)
            }.toList()

        val genres = HashMap<String, Double>()
        for (a in topArtists) genreOf(a.key)?.takeIf { it.isNotEmpty() }?.let { genres.merge(it, a.weight.toDouble(), Double::plus) }

        val card = Taste(
            topArtists, topTracks, ranked(genres).take(GENRES).map { (name, w) -> TasteGenre(name, w) },
            from.reactions.likes.map { Reactions.trackKey(it.track) }, excluded.sorted(),
        )
        return fit(card)
    }

    /** Du plus lourd au plus léger, ramenés entre 1 et 1000 ; à égalité, l'ordre des clés, pour que la fiche ne bouge pas toute seule. */
    private fun ranked(weights: Map<String, Double>): List<Pair<String, Int>> {
        val max = weights.values.maxOrNull() ?: return emptyList()
        return weights.entries.sortedWith(compareBy({ -it.value }, { it.key })).map { it.key to (it.value / max * 1000).roundToInt().coerceIn(1, 1000) }
    }

    private fun fit(card: Taste): Taste {
        var c = card
        while (size(c) > MAX_BYTES && c.tracks.isNotEmpty()) c = c.copy(tracks = c.tracks.dropLast(5))
        return c
    }

    /** La taille vue par le serveur, au plus : il ajoute une espace après chaque virgule et chaque deux-points. */
    internal fun size(card: Taste): Int = card.toJson().toString().let { s -> s.toByteArray().size + s.count { it == ',' || it == ':' } }

    /** Ce que pèse encore une très vieille écoute. */
    private const val OLD = 0.15
    private const val HALF_LIFE_DAYS = 45.0
    private const val FAVORITE = 3.0
    private const val PLAYLIST = 1.0
    private const val LIKE = 6.0
    /** Un artiste invité sur un titre. */
    private const val GUEST = 0.35
}
