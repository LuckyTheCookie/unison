package fr.lulu.unison.friends

import fr.lulu.unison.library.Library
import fr.lulu.unison.model.Track
import fr.lulu.unison.tap.Covers
import fr.lulu.unison.tap.TapMe
import fr.lulu.unison.tap.TapPerson
import fr.lulu.unison.wrapped.WrappedLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lit la bibliothèque et les écoutes pour en tirer la fiche de goûts. */
class TasteSource(
    private val library: Library,
    private val wrapped: WrappedLog,
    private val hidden: () -> Set<String>,
    private val hiddenArtists: () -> Set<String>,
    private val reactions: Reactions,
    private val genres: Genres,
    private val profile: suspend () -> Pair<String, Int>,
    private val now: () -> Long = System::currentTimeMillis,
) : FriendsMe {
    override suspend fun name() = profile().first
    override suspend fun color() = profile().second

    private suspend fun source() = TasteCard.Source(
        wrapped.playsSince(now() - YEAR_MS), library.favorites.first(), library.playlistsWithTracks().map { it.tracks },
        hidden(), hiddenArtists(), reactions.state.value,
    )

    override suspend fun taste(): Taste = withContext(Dispatchers.Default) { TasteCard.build(source(), now(), genres::of) }

    /** Apprend d'avance les genres qui manquent, pour que la fiche soit prête au moment du toc. */
    suspend fun learnGenres() { genres.learn(taste().artists.map { it.name }) }

    /** Tous les titres déjà connus ici, écoutés ou rangés quelque part. */
    suspend fun known(): Set<String> = withContext(Dispatchers.Default) {
        knownSongs(library.entries().map { it.track } + wrapped.playsSince(0).map { it.track })
    }

    /** Ce que ce téléphone donne pendant un toc. Prépare tout avant : la fiche doit partir dans l'instant. */
    inner class ForTap(scope: CoroutineScope) : TapMe {
        private val ready = kotlinx.coroutines.CompletableDeferred<Pair<Taste, List<String>>>()
        init {
            scope.launch {
                val s = source()
                ready.complete(withContext(Dispatchers.Default) { TasteCard.build(s, now(), genres::of) to SongPrints.keys(s) })
            }
        }

        /** Mes goûts tels que l'autre téléphone les a reçus : le score se calcule sur la même fiche des deux côtés. */
        suspend fun taste(): Taste = ready.await().first
        suspend fun prints(code: String): SongPrints = withContext(Dispatchers.Default) { SongPrints.of(ready.await().second, code) }

        override suspend fun covers(): List<String> =
            ready.await().first.tracks.asSequence().map(TasteTrack::toTrack).distinctBy { it.artist }.map(Track::cover).filter(Covers::trusted).distinct().take(Covers.MAX).toList()

        override suspend fun person(code: String): TapPerson {
            val taste = taste()
            return TapPerson(name(), color(), taste.takeIf { !it.isEmpty }?.toJson(), prints(code).encode())
        }
    }

    private companion object { const val YEAR_MS = 365L * 86_400_000 }
}
