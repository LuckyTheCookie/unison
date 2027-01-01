package fr.lulu.unison.friends

import fr.lulu.unison.library.Recommend
import java.nio.ByteBuffer
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.roundToInt

/** Ce que deux personnes ont en commun. Le calcul donne exactement la même chose sur les deux téléphones. */
data class Affinity(
    /** De 0 à 100 ; null si l'une des deux n'a pas encore assez écouté pour comparer. */
    val percent: Int?,
    /** Artistes et genres partagés, du plus fort au moins fort. */
    val artists: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    /** Nombre de titres que les deux ont dans leurs écoutes, favoris ou playlists. */
    val songs: Int = 0,
    val headline: Headline = Headline.Unknown,
) {
    /** La phrase sous le pourcentage. */
    sealed interface Headline {
        /** « Vous êtes tous les deux fans de… » */
        data class Fans(val artist: String) : Headline
        /** « Le hard rock, c'est votre truc à tous les deux. » */
        data class Genre(val genre: String) : Headline
        /** Un artiste partagé, sans être le préféré des deux. */
        data class Meet(val artist: String) : Headline
        /** Presque rien en commun : on propose des titres de l'autre. */
        data object Discover : Headline
        data object Unknown : Headline
    }

    companion object {
        // Réglages de départ, à revoir avec de vraies paires d'amis.
        private const val ARTISTS = 65.0
        private const val GENRES = 20.0
        private const val SONGS = 15.0
        /** Un artiste compte comme préféré à partir de ce poids. */
        private const val FAN = 350
        private const val FEW = 15

        fun of(a: Taste, b: Taste, printsA: SongPrints = SongPrints.None, printsB: SongPrints = SongPrints.None): Affinity {
            if (a.artists.isEmpty() || b.artists.isEmpty()) return Affinity(null)
            val aa = a.artists.associate { it.key to it.weight }
            val ba = b.artists.associate { it.key to it.weight }
            val ag = a.genres.associate { it.name to it.weight }
            val bg = b.genres.associate { it.name to it.weight }

            // Partager quelques artistes sur trente, c'est déjà beaucoup : la racine relève les petites parts.
            var sum = ARTISTS * StrictMath.sqrt(shared(aa, ba))
            var of = ARTISTS
            if (ag.isNotEmpty() && bg.isNotEmpty()) { sum += GENRES * shared(ag, bg); of += GENRES }
            val songs = printsA.common(printsB)
            if (printsA.size > 0 && printsB.size > 0) { sum += SONGS * StrictMath.sqrt(2.0 * songs / (printsA.size + printsB.size)); of += SONGS }
            val percent = (100 * sum / of).roundToInt().coerceIn(0, 100)

            // Le nom vient de la fiche la plus petite dans l'ordre du texte, pour que les deux écrans l'écrivent pareil.
            val names = (a.artists + b.artists).groupBy { it.key }.mapValues { e -> e.value.minOf { it.name } }
            val artists = common(aa, ba)
            val genres = common(ag, bg)
            val top = artists.firstOrNull()
            val headline = when {
                top != null && top.second >= FAN -> Headline.Fans(names.getValue(top.first))
                genres.isNotEmpty() && genres.first().second >= FAN && percent >= FEW -> Headline.Genre(genres.first().first)
                top != null -> Headline.Meet(names.getValue(top.first))
                percent < FEW || genres.isEmpty() -> Headline.Discover
                else -> Headline.Genre(genres.first().first)
            }
            return Affinity(percent, artists.map { names.getValue(it.first) }, genres.map { it.first }, songs, headline)
        }

        /** La part commune de deux répartitions, de 0 (rien) à 1 (identiques). */
        private fun shared(a: Map<String, Int>, b: Map<String, Int>): Double {
            // Parcours dans l'ordre des clés : une somme de décimaux dépend de l'ordre.
            val ta = a.values.sumOf { it.toLong() }.toDouble()
            val tb = b.values.sumOf { it.toLong() }.toDouble()
            return a.keys.filter { it in b }.sorted().sumOf { minOf(a.getValue(it) / ta, b.getValue(it) / tb) }.coerceIn(0.0, 1.0)
        }

        /** Les clés communes, avec le plus petit des deux poids. */
        private fun common(a: Map<String, Int>, b: Map<String, Int>): List<Pair<String, Int>> =
            a.keys.filter { it in b }.map { it to minOf(a.getValue(it), b.getValue(it)) }.sortedWith(compareBy({ -it.second }, { it.first }))
    }
}

/**
 * Les titres d'une personne, réduits à de courtes empreintes salées par le code du toc : on peut compter ceux que l'on
 * a en commun, pas lire les autres, ni les comparer à ceux d'un autre toc.
 */
class SongPrints private constructor(private val prints: Set<Int>) {
    val size: Int get() = prints.size

    fun common(other: SongPrints): Int = prints.count { it in other.prints }

    fun encode(): String {
        val bytes = ByteBuffer.allocate(prints.size * 4)
        prints.sorted().forEach { bytes.putInt(it) }
        return Base64.getEncoder().encodeToString(bytes.array())
    }

    companion object {
        /** Au-delà, les plus aimés suffisent. */
        const val MAX = 3_000
        val None = SongPrints(emptySet())

        fun of(songKeys: Collection<String>, code: String): SongPrints {
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(code.toByteArray(), "HmacSHA256")) }
            return SongPrints(songKeys.take(MAX).mapTo(HashSet()) { ByteBuffer.wrap(mac.doFinal(it.toByteArray())).getInt() })
        }

        fun decode(text: String): SongPrints = runCatching {
            if (text.length > MAX * 6) return None
            val bytes = ByteBuffer.wrap(Base64.getDecoder().decode(text))
            SongPrints(buildSet { while (bytes.remaining() >= 4) add(bytes.getInt()) })
        }.getOrDefault(None)

        /** Tous les titres qu'une personne aime : écoutés, en favori ou dans une playlist. */
        fun keys(source: TasteCard.Source): List<String> =
            (source.favorites + source.playlists.flatten() + source.plays.asReversed().map { it.track })
                .filter { Recommend.mainArtist(it).isNotEmpty() }.map(Recommend::songKey).distinct()
    }
}
