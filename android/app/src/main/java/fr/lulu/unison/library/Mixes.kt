package fr.lulu.unison.library

import android.util.Log
import fr.lulu.unison.model.Track
import fr.lulu.unison.artists.Subscriptions
import fr.lulu.unison.wrapped.WrappedLog
import fr.lulu.unison.youtube.CollectionPage
import fr.lulu.unison.youtube.Explored
import fr.lulu.unison.youtube.MusicCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * « Ton mix » et les recommandations de l'accueil. Ici plutôt que dans l'écran : la voiture les lance aussi, app fermée
 * sur le téléphone.
 */
class Mixes(
    private val lib: Library,
    private val catalog: MusicCatalog,
    private val subscriptions: Subscriptions,
    private val wrapped: WrappedLog,
    private val cache: RecommendCache,
    private val exploreCache: ExploreCache,
    private val shownLog: ShownLog,
    private val hiddenTracks: StateFlow<Set<String>>,
    private val hiddenArtistNames: StateFlow<Set<String>>,
    private val online: StateFlow<Boolean>,
    private val localTracks: () -> List<Track>,
    /** Lisible sans réseau. */
    private val offlineReady: (Track) -> Boolean,
    /** Sur le fil principal, comme l'écran. */
    private val scope: CoroutineScope,
) {
    private val _recommendations = MutableStateFlow(Recommendations())
    /** Mixes, titres et artistes à découvrir ; vide sans écoutes ni artistes suivis. */
    val recommendations: StateFlow<Recommendations> = _recommendations.asStateFlow()

    private var job: Job? = null
    private var exploreJob: Job? = null
    /** Le calcul en cours, s'il y en a un. */
    val running: Job? get() = job?.takeIf { it.isActive }

    /** Albums et playlists déjà ouverts pendant cette session. */
    val collections = ConcurrentHashMap<String, CollectionPage>()

    /** Les mixes de l'accueil, ou les derniers connus si l'app vient de s'ouvrir en voiture. */
    suspend fun homeMixes(): List<HomeMix> {
        val now = _recommendations.value.takeIf { !it.isEmpty } ?: cache.read() ?: return emptyList()
        return now.mixes.map { m -> m.copy(tracks = m.tracks.filterNot(::isHidden)) }.filter { it.tracks.isNotEmpty() }
    }

    private fun isHidden(t: Track) = t.id in hiddenTracks.value || Recommend.isHiddenArtist(t, hiddenArtistNames.value)

    /**
     * « Ton mix » : toute la bibliothèque, mélangée, avec des [discoveries] si demandé. Hors ligne, seulement ce qui est
     * sur le téléphone. [orListened] : si rien n'est gardé, les titres déjà écoutés en font un.
     */
    suspend fun library(discoveries: Boolean, orListened: Boolean = false): List<Track> {
        val offline = !online.value
        val entries = runCatching { lib.entries() }.getOrDefault(emptyList()) + extraEntries(fetch = !offline)
        val ready = if (offline) entries.map { it.track }.filter(offlineReady).mapTo(HashSet()) { it.id } else null
        val mix = withContext(Dispatchers.Default) {
            LibraryMix.build(entries, onlyIds = ready).ifEmpty { if (orListened) LibraryMix.build(entries, onlyIds = ready, listened = true) else emptyList() }
        }
        if (mix.isEmpty()) return mix
        val new = if (discoveries && !offline) _recommendations.value.discover.map { it.track }.filterNot(::isHidden) else emptyList()
        return Recommend.withDiscoveries(mix, new)
    }

    /** Ce qui s'ajoute aux titres de la bibliothèque : fichiers du téléphone, albums et playlists enregistrés. */
    suspend fun extraEntries(fetch: Boolean): List<LibraryEntry> = localEntries() + savedEntries(fetch)


    /**
     * Refait les recommandations quand elles ont plus de [RECOMMEND_TTL_MS] ou que les goûts ont changé ; [renew] en
     * compose d'autres dans tous les cas. Sans réseau, les dernières restent affichées.
     */
    fun refresh(renew: Boolean = false, popular: () -> List<Track>? = { null }, onFailed: () -> Unit = {}): Job {
        running?.let { return it }
        return scope.launch {
            try { recommend(renew, popular, onFailed) } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("Unison", "recommandations", e) }
        }.also { job = it }
    }

    /**
     * Compose tout de suite une sélection avec ce que YouTube Music a déjà répondu ces derniers jours, puis lui
     * redemande en arrière-plan ce qui date, pour la prochaine fois : l'accueil ne change pas pendant qu'on le regarde.
     * Le réseau n'est attendu que s'il manque trop de réponses.
     */
    private suspend fun recommend(renew: Boolean, popular: () -> List<Track>?, onFailed: () -> Unit) {
        val now = System.currentTimeMillis()
        val cached = _recommendations.value.takeIf { !it.isEmpty } ?: cache.read()
        // Au lancement, un téléphone lent met du temps à composer : la dernière sélection comble l'attente.
        if (cached != null && _recommendations.value.isEmpty) scope.launch {
            delay(FIRST_PAINT_MS)
            if (_recommendations.value.isEmpty) _recommendations.value = cached
        }
        val hidden = hiddenTracks.value
        val hiddenArtists = hiddenArtistNames.value
        val favorites = lib.favorites.first()
        val tastes = withContext(Dispatchers.Default) {
            Recommend.tastes(lib.historyRows.first(), favorites.mapTo(HashSet()) { it.id }, hidden, hiddenArtists, now)
        }
        val followed = lib.allSubscriptions()
        fun allowed(t: Track) = t.id !in hidden && !Recommend.isHiddenArtist(t, hiddenArtists)
        // Peu d'écoutes : les favoris, puis un titre de chaque artiste suivi, disent déjà quelque chose.
        val sure = trustedArtists(followed, favorites, now).let { trusted -> withContext(Dispatchers.Default) { Recommend.sure(tastes, trusted) } }
        var starts = Recommend.seeds(sure, favorites.take(60).filter(::allowed))
        if (starts.size < Recommend.MIN_SEEDS && followed.isNotEmpty()) {
            val feed = popular()?.ifEmpty { null } ?: runCatching { subscriptions.feed().popular }.getOrDefault(emptyList())
            val names = followed.mapTo(HashSet()) { Recommend.artistKey(it.name) }
            // Un duo peut commencer par quelqu'un d'autre : le mix porte de préférence le nom d'un artiste suivi.
            val mine = feed.filter(::allowed).sortedByDescending { Recommend.mainArtist(it) in names }
            starts = Recommend.seeds(sure, favorites.take(60).filter(::allowed) + mine)
        }
        starts = Recommend.completeSeeds(starts, tastes)
        if (starts.isEmpty()) { Log.i("Unison", "recommandations : pas encore de goûts connus"); return }

        val answers = exploreCache.read().filterValues { now - it.at < ExploreCache.KEEP_MS }
        val ready = starts.filter { it.id in answers }
        val change = renew || Recommend.isStale(cached, starts.map { it.id }, now, RECOMMEND_TTL_MS)
        val instant = change && ready.isNotEmpty() && ready.size * 2 >= starts.size &&
            publish(ready, answers.mapValues { it.value.found }, tastes, followed, now)
        if (!instant && cached != null && _recommendations.value.isEmpty) _recommendations.value = cached

        val old = starts.map { it.id }.filter { id -> answers[id].let { it == null || now - it.at > RECOMMEND_TTL_MS } }
        if (old.isEmpty() || !online.value) return
        if (instant || !change) {
            if (exploreJob?.isActive != true) exploreJob = scope.launch { exploreCache.add(explore(old), now) }
            return
        }
        val found = explore(old)
        exploreCache.add(found, now)
        if (!publish(starts, answers.mapValues { it.value.found } + found, tastes, followed, now)) onFailed()
    }

    /** Les artistes qu'on aime à coup sûr : ceux vers qui l'on revient, ceux qu'on suit et ceux de nos favoris. */
    suspend fun trustedArtists(followed: List<SubscriptionRow>, favorites: List<Track>, now: Long): Set<String> {
        val days = wrapped.artistDays(now - REGULAR_WINDOW_MS)
        return withContext(Dispatchers.Default) {
            Recommend.regulars(days) + followed.map { Recommend.artistKey(it.name) } + favorites.flatMap(Recommend::artistKeys)
        }
    }

    private suspend fun explore(ids: List<String>): Map<String, Explored> = Recommend.exploreAll(ids) { id ->
        withTimeoutOrNull(12_000) {
            try { catalog.explore(id) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                Log.w("Unison", "titres proches indisponibles (${e::class.simpleName}: ${e.message})"); null
            }
        }
    }

    /** Compose et affiche une sélection à partir des réponses [found] ; faux s'il n'y a pas de quoi. */
    private suspend fun publish(starts: List<Track>, found: Map<String, Explored>, tastes: List<Recommend.Taste>, followed: List<SubscriptionRow>, now: Long): Boolean {
        val hidden = hiddenTracks.value
        val hiddenArtists = hiddenArtistNames.value
        val seeds = starts.mapNotNull { t ->
            val e = found[t.id] ?: return@mapNotNull null
            Recommend.Seed(t, Recommend.displayArtist(t, tastes.map { x -> x.track.artist } + e.radio.map { x -> x.artist } + followed.map { x -> x.name }), e)
        }
        Log.i("Unison", "recommandations : ${seeds.size} titres de départ sur ${starts.size}")
        if (seeds.isEmpty()) return false
        val entries = lib.entries()
        val shown = shownLog.read()
        val next = withContext(Dispatchers.Default) {
            Recommend.build(
                seeds, tastes,
                known = entries.mapTo(HashSet()) { it.track.id } + wrapped.trackIds(),
                knownSongs = entries.mapTo(HashSet()) { Recommend.songKey(it.track) },
                hidden = hidden, hiddenArtists = hiddenArtists, followed = followed.mapTo(HashSet()) { it.browseId }, shown = shown, now = now,
            )
        }
        if (next.isEmpty) return false
        _recommendations.value = next
        cache.write(next)
        shownLog.add(next.discover.map { it.track.id }, now)
        return true
    }

    private fun localEntries() = localTracks().map { LibraryEntry(it, LibrarySource.LocalFile) }

    /**
     * Titres des albums et playlists YouTube Music enregistrés : demandés au catalogue (quatre à la fois),
     * gardés pour la session. Hors ligne, seuls ceux déjà connus.
     */
    private suspend fun savedEntries(fetch: Boolean): List<LibraryEntry> {
        val saved = runCatching { lib.saved.first() }.getOrDefault(emptyList())
        if (saved.isEmpty()) return emptyList()
        val gate = Semaphore(4)
        return coroutineScope {
            saved.map { row ->
                async {
                    val page = collections[row.browseId] ?: if (!fetch) null else gate.withPermit {
                        withTimeoutOrNull(8_000) { runCatching { catalog.collection(row.browseId) }.getOrNull() }
                    }?.also { collections[row.browseId] = it }
                    page?.tracks.orEmpty().map { LibraryEntry(it, LibrarySource.Saved(row.title)) }
                }
            }.awaitAll().flatten()
        }
    }

    private companion object {
        /** Les recommandations sont refaites au plus deux fois par jour : les radios bougent peu d'une heure à l'autre. */
        const val RECOMMEND_TTL_MS = 12 * 3_600_000L
        /** Sur combien de temps on regarde si l'on est revenu vers un artiste. */
        const val REGULAR_WINDOW_MS = 90 * 24 * 3_600_000L
        /** Le temps laissé à la nouvelle sélection pour s'afficher directement, sans passer par l'ancienne. */
        const val FIRST_PAINT_MS = 400L
    }
}
