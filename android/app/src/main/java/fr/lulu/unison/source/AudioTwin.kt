package fr.lulu.unison.source

import fr.lulu.unison.library.LocalTrackId
import fr.lulu.unison.lyrics.LyricsQuery
import fr.lulu.unison.model.Track
import fr.lulu.unison.youtube.YtParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** Ce qu'on entend quand on lit un clip vidéo : sa version audio, ou le clip lui-même. */
interface ClipAudio {
    /** La version audio de [clip], ou null s'il n'y en a pas de sûre ou qu'elle n'est pas trouvée en [patienceMs]. */
    suspend fun of(clip: Track, patienceMs: Long = 6_000): Track?

    /**
     * Le clip [id] se lit tel quel, et le restera jusqu'à la fermeture de l'app : un saut ou une reprise rouvre le
     * fichier, qui ne doit pas devenir un autre enregistrement en plein titre.
     */
    fun keepClip(id: String)
}

/**
 * La version audio d'un clip vidéo. Un clip ajoute des scènes sans musique (intro, dialogues) : les paroles,
 * minutées sur le morceau, tombent alors trop tôt.
 */
class AudioTwin(private val songs: suspend (query: String) -> List<Track>) : ClipAudio {
    private class Answer(val track: Track?)

    private val known = ConcurrentHashMap<String, Answer>()
    private val searching = ConcurrentHashMap<String, Mutex>()

    override suspend fun of(clip: Track, patienceMs: Long): Track? {
        known[clip.id]?.let { return it.track }
        // Le son et les paroles demandent le même clip en même temps : une seule recherche, et la même réponse.
        val lock = searching.getOrPut(clip.id) { Mutex() }
        try {
            withTimeoutOrNull(patienceMs) {
                lock.withLock {
                    if (known[clip.id] == null) {
                        val wanted = LyricsQuery.clean(clip)
                        val found = songs("${wanted.artist} ${wanted.title}".trim())
                        known.putIfAbsent(clip.id, Answer(pick(wanted, found)))
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Pas de réseau : redemandé plus tard, sauf si le clip se lit entre-temps ([keepClip]).
        }
        return known[clip.id]?.track
    }

    override fun keepClip(id: String) {
        known[id] = Answer(null)
    }

    companion object {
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
