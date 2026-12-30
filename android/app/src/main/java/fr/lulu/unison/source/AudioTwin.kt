package fr.lulu.unison.source

import fr.lulu.unison.library.LocalTrackId
import fr.lulu.unison.lyrics.LyricsQuery
import fr.lulu.unison.model.Track
import fr.lulu.unison.youtube.YtParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * La version audio d'un clip vidéo. Un clip ajoute des scènes sans musique (intro, dialogues) : les paroles,
 * minutées sur le morceau, tombent alors trop tôt.
 */
class AudioTwin(private val songs: suspend (query: String) -> List<Track>) {
    private class Answer(val track: Track?)

    private val known = ConcurrentHashMap<String, Answer>()

    /** La version audio de [clip], ou null s'il n'y en a pas de sûre (ou pas de réseau : redemandé plus tard). */
    suspend fun of(clip: Track): Track? {
        known[clip.id]?.let { return it.track }
        val wanted = LyricsQuery.clean(clip)
        val found = try {
            withTimeoutOrNull(SEARCH_TIMEOUT_MS) { songs("${wanted.artist} ${wanted.title}".trim()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        val twin = pick(wanted, found)
        known[clip.id] = Answer(twin)
        return twin
    }

    companion object {
        private const val SEARCH_TIMEOUT_MS = 6_000L
        /** Au-delà, ce n'est plus le même morceau avec quelques scènes en plus. */
        private const val MAX_GAP_MS = 90_000L

        /** Les clips ont pour pochette une image de la vidéo, les morceaux une pochette d'album. */
        fun isClip(t: Track) = SourceTrackId.parse(t.id) == null && !LocalTrackId.isLocal(t.id) && YtParser.isVideoThumbnail(t.cover)

        /** Le premier morceau de [songs] qui a le titre, l'artiste et la version de [clip] (nettoyé). */
        fun pick(clip: Track, songs: List<Track>): Track? = songs.firstOrNull { s ->
            s.id != clip.id && !isClip(s) &&
                // Sans la durée : c'est justement elle qui diffère.
                TrackMatcher.score(
                    TrackMatcher.Candidate(clip.title, clip.artist, 0),
                    TrackMatcher.Candidate(s.title, s.artist, 0),
                ) != null &&
                (clip.durationMs <= 0 || s.durationMs <= 0 || abs(clip.durationMs - s.durationMs) <= MAX_GAP_MS)
        }
    }
}
