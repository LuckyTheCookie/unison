package fr.lulu.unison.friends

import fr.lulu.unison.library.Recommend
import fr.lulu.unison.model.Track
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Un titre du mix : à qui il ressemble, et qui l'a marqué « J'aime ». */
data class MixTrack(val track: Track, val from: Set<String>, val likedBy: Set<String>)

/**
 * Le mix du jour entre amis. Il n'est stocké nulle part : chaque téléphone le compose à partir des mêmes fiches, de la
 * date (UTC) et des mêmes identifiants, et obtient donc la même liste. Prend autant de personnes qu'on veut.
 */
object DuoMix {
    const val SIZE = 40
    private const val PER_ARTIST = 3

    data class Member(val id: String, val taste: Taste)

    fun today(now: Long): LocalDate = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()

    fun of(members: List<Member>, day: LocalDate, size: Int = SIZE): List<MixTrack> {
        val people = members.sortedBy { it.id }
        if (people.size < 2 || people.any { it.taste.isEmpty }) return emptyList()
        val seed = (listOf(day.toString()) + people.map { it.id }).joinToString("|")
        val excluded = people.flatMapTo(HashSet()) { it.taste.excluded }
        val songs = people.associate { p -> p.id to p.taste.tracks.associateBy { Reactions.trackKey(it.toTrack()) } }
        val artists = people.associate { p -> p.id to p.taste.artists.associate { it.key to it.weight } }
        val likes = people.associate { p -> p.id to p.taste.likes.toHashSet() }

        // Une file par personne, tirée au sort : plus un titre plaît aussi aux autres, plus il a de chances.
        val queues = people.map { p ->
            songs.getValue(p.id).entries.filterNot { Reactions.excludes(excluded, it.value.toTrack()) }.map { (key, t) ->
                val others = people.filter { it.id != p.id }
                var w = 0.25 + t.weight / 1000.0
                for (o in others) {
                    if (key in songs.getValue(o.id)) w += 1.5
                    if (key in likes.getValue(o.id)) w += 1.5
                    w += (Recommend.artistKeys(t.toTrack()).maxOfOrNull { artists.getValue(o.id)[it] ?: 0 } ?: 0) / 500.0
                }
                if (key in likes.getValue(p.id)) w += 0.5
                Triple(key, t, StrictMath.log(draw(seed, key)) / w)
            }.sortedWith(compareBy({ -it.third }, { it.first })).toMutableList()
        }

        val picked = LinkedHashMap<String, TasteTrack>()
        val perArtist = HashMap<String, Int>()
        fun fill(limit: Int) {
            // Chacun son tour, et la première personne change d'un jour à l'autre.
            var turn = if (draw(seed, "") < 0.5) 0 else 1
            var stuck = 0
            while (picked.size < size && stuck < queues.size) {
                val queue = queues[turn++ % queues.size]
                val last = picked.values.lastOrNull()?.let { Recommend.mainArtist(it.toTrack()) }
                fun fits(t: TasteTrack) = (perArtist[Recommend.mainArtist(t.toTrack())] ?: 0) < limit
                queue.removeAll { it.first in picked }
                // Pas deux titres du même artiste de suite, si l'on a le choix.
                val next = queue.firstOrNull { fits(it.second) && Recommend.mainArtist(it.second.toTrack()) != last } ?: queue.firstOrNull { fits(it.second) }
                if (next == null) { stuck++; continue }
                stuck = 0
                queue.remove(next)
                picked[next.first] = next.second
                perArtist.merge(Recommend.mainArtist(next.second.toTrack()), 1, Int::plus)
            }
        }
        fill(PER_ARTIST)
        fill(Int.MAX_VALUE)
        return picked.map { (key, t) ->
            MixTrack(t.toTrack(), people.filter { key in songs.getValue(it.id) }.mapTo(HashSet()) { it.id }, people.filter { key in likes.getValue(it.id) }.mapTo(HashSet()) { it.id })
        }
    }

    /** Un nombre entre 0 et 1, toujours le même pour les mêmes textes. */
    private fun draw(seed: String, key: String): Double {
        val h = MessageDigest.getInstance("SHA-256").digest("$seed\n$key".toByteArray())
        return ((ByteBuffer.wrap(h).getLong() ushr 11) + 1).toDouble() / ((1L shl 53) + 1).toDouble()
    }

    /** « Fais-moi découvrir » : les titres de [friend] que [me] n'a jamais eus, les artistes les plus proches d'abord. */
    fun discoveries(friend: Taste, me: Taste, known: Set<String>, limit: Int = 30): List<Track> {
        val mine = me.artists.associate { it.key to it.weight }
        val excluded = me.excluded.toHashSet()
        return friend.tracks.asSequence().map { it to it.toTrack() }
            .filter { (_, t) -> Recommend.songKey(t) !in known && !Reactions.excludes(excluded, t) }
            .sortedByDescending { (w, t) -> w.weight + (Recommend.artistKeys(t).maxOfOrNull { mine[it] ?: 0 } ?: 0) / 2 }
            .map { it.second }.take(limit).toList()
    }
}
