package fr.lulu.unison.lyrics

import android.util.Log
import fr.lulu.unison.model.Track
import fr.lulu.unison.source.AudioTwin
import fr.lulu.unison.source.SourceTrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

/** Un fournisseur de paroles gratuit, sans compte. */
interface LyricsProvider {
    val name: String
    suspend fun find(track: Track): Lyrics?

    /** Comme [find], avec ce que le fournisseur a de moins précis quand il n'a pas mieux. */
    suspend fun search(track: Track): Answer = Answer(find(track))

    /** [spare] : paroles moins précises, à défaut de mieux ailleurs. */
    class Answer(val lyrics: Lyrics?, val spare: Lyrics? = null)
}

private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
private const val UA = "Unison/1.0 (https://github.com/ ; lecteur de paroles)"

/** Les réponses qui veulent dire « rien pour cette demande » ; les autres refus (429, 5xx…) sont des pannes. */
private val NOT_FOUND = setOf(400, 404, 410, 422)

/**
 * Le texte à [url], ou null si le serveur n'a rien ; une panne du serveur lève une [IOException], comme une
 * coupure réseau. Annuler la coroutine coupe la requête tout de suite.
 */
internal suspend fun OkHttpClient.getText(url: String, ua: String = UA): String? = text(Request.Builder().url(url).header("User-Agent", ua).build())

/** Comme [getText], pour n'importe quelle demande. */
internal suspend fun OkHttpClient.text(request: Request): String? = suspendCancellableCoroutine { cont ->
    val call = newCall(request)
    cont.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) =
            cont.resumeWith(runCatching {
                response.use { r ->
                    when {
                        r.isSuccessful -> r.body.string()
                        r.code in NOT_FOUND -> null
                        else -> throw IOException("HTTP ${r.code}")
                    }
                }
            })
        override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
    })
}

/** LRCLIB : base ouverte et communautaire de paroles synchronisées. */
class LrclibProvider(private val http: OkHttpClient) : LyricsProvider {
    override val name = "LRCLIB"

    @Serializable private data class Item(
        val trackName: String? = null,
        val artistName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null,
    )

    override suspend fun find(track: Track): Lyrics? = search(track).lyrics

    /** [LyricsProvider.Answer.spare] : les paroles simples, sans minutage. */
    override suspend fun search(track: Track): LyricsProvider.Answer = withContext(Dispatchers.IO) {
        val seconds = track.durationMs / 1000
        // Une des deux requêtes peut échouer sans faire perdre ce que l'autre trouve.
        var failure: IOException? = null
        suspend fun ask(url: String): String? = try { http.getText(url) } catch (e: IOException) { failure = e; null }
        val exact = ask(
            "https://lrclib.net/api/get".toHttpUrl().newBuilder()
                .addQueryParameter("artist_name", track.artist)
                .addQueryParameter("track_name", track.title)
                .apply { if (track.album.isNotBlank()) addQueryParameter("album_name", track.album) }
                .apply { if (seconds > 0) addQueryParameter("duration", seconds.toString()) }
                .build().toString()
        )?.let { runCatching { json.decodeFromString(Item.serializer(), it) }.getOrNull() }

        val candidates = buildList {
            exact?.let { add(it) }
            if (exact?.syncedLyrics.isNullOrBlank()) {
                val body = ask(
                    "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                        .addQueryParameter("track_name", track.title)
                        .addQueryParameter("artist_name", track.artist)
                        .build().toString()
                )
                body?.let { b -> runCatching { json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Item.serializer()), b) }.getOrNull() }
                    ?.let { addAll(it) }
            }
        }
        val ranked = candidates
            .filter { LyricsMatch.title(track.title, it.trackName.orEmpty()) }
            .sortedBy { c -> if (seconds > 0 && c.duration != null) abs(c.duration - seconds) else 0.0 }
            .filter { c -> seconds <= 0 || c.duration == null || abs(c.duration - seconds) <= 8 }

        ranked.firstOrNull { !it.syncedLyrics.isNullOrBlank() }?.let { item ->
            val lines = Lrc.parse(item.syncedLyrics!!)
            if (lines.isNotEmpty()) return@withContext LyricsProvider.Answer(Lyrics(lines, synced = true, source = name, wordSynced = lines.any { it.words != null }))
        }
        val plain = if (ranked.any { it.instrumental }) Lyrics(emptyList(), synced = false, source = name)
        else ranked.firstOrNull { !it.plainLyrics.isNullOrBlank() }?.let { Lyrics(Lrc.plain(it.plainLyrics!!), synced = false, source = name) }
        if (plain == null) failure?.let { throw it }
        LyricsProvider.Answer(null, plain)
    }
}

/** NetEase Cloud Music : très grand catalogue de paroles synchronisées, API publique. */
class NeteaseProvider(private val http: OkHttpClient) : LyricsProvider {
    override val name = "NetEase"

    @Serializable private data class Artist(val name: String = "")
    @Serializable private data class Song(val id: Long = 0, val name: String = "", val artists: List<Artist> = emptyList(), val duration: Long = 0)
    @Serializable private data class Result(val songs: List<Song> = emptyList())
    @Serializable private data class Search(val result: Result? = null)
    @Serializable private data class Lrc(val lyric: String? = null)
    @Serializable private data class LyricResp(val lrc: Lrc? = null, val yrc: Lrc? = null)

    override suspend fun find(track: Track): Lyrics? = search(track).lyrics

    /** Cherche d'abord les paroles mot à mot (YRC) ; à défaut, [LyricsProvider.Answer.spare] a celles à la ligne. */
    override suspend fun search(track: Track): LyricsProvider.Answer = withContext(Dispatchers.IO) {
        var lineSynced: Lyrics? = null
        val browser = "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/140 Mobile Safari/537.36"
        val body = http.getText(
            "https://music.163.com/api/search/get".toHttpUrl().newBuilder()
                .addQueryParameter("s", "${track.title} ${track.artist}")
                .addQueryParameter("type", "1")
                .addQueryParameter("limit", "15")
                .build().toString(),
            browser,
        ) ?: return@withContext LyricsProvider.Answer(null)
        val songs = runCatching { json.decodeFromString(Search.serializer(), body).result?.songs }.getOrNull().orEmpty()
        val best = songs
            .filter { s -> LyricsMatch.title(track.title, s.name) }
            .filter { s -> artistFits(track, s) }
            .sortedBy { s -> if (track.durationMs > 0) abs(s.duration - track.durationMs) else 0L }
            .take(3)
        var failure: IOException? = null
        for (song in best) {
            if (track.durationMs > 0 && abs(song.duration - track.durationMs) > 10_000) continue
            val text = try {
                http.getText("https://music.163.com/api/song/lyric/v1?id=${song.id}&lv=1&yv=1", browser)
            } catch (e: IOException) {
                failure = e
                null
            }
            val resp = text
                ?.let { runCatching { json.decodeFromString(LyricResp.serializer(), it) }.getOrNull() } ?: continue
            resp.yrc?.lyric?.takeIf { it.isNotBlank() }?.let { yrc ->
                val lines = fr.lulu.unison.lyrics.Lrc.parseYrc(yrc).filterNot { fr.lulu.unison.lyrics.Lrc.isCredit(it.text) }
                if (lines.count { it.text.isNotBlank() } >= 3) return@withContext LyricsProvider.Answer(Lyrics(lines, synced = true, source = name, wordSynced = true))
            }
            val lrc = resp.lrc?.lyric
            if (lrc.isNullOrBlank() || lineSynced != null) continue
            val lines = fr.lulu.unison.lyrics.Lrc.parse(lrc).filterNot { fr.lulu.unison.lyrics.Lrc.isCredit(it.text) }
            if (lines.count { it.text.isNotBlank() } >= 3) lineSynced = Lyrics(lines, synced = true, source = name)
        }
        if (lineSynced == null) failure?.let { throw it }
        LyricsProvider.Answer(null, lineSynced)
    }

    /** L'artiste écrit dans un autre alphabet ne se compare pas : la durée doit alors être presque la même. */
    private fun artistFits(track: Track, song: Song): Boolean {
        val same = song.artists.map { LyricsMatch.artist(track.artist, it.name) }
        if (true in same) return true
        if (same.isNotEmpty() && null !in same) return false
        return track.durationMs <= 0 || abs(song.duration - track.durationMs) <= UNSURE_GAP_MS
    }

    private companion object {
        const val UNSURE_GAP_MS = 3_000L
    }
}

/**
 * Cherche les paroles chez tous les fournisseurs à la fois et garde les plus précises : minutées au mot
 * (BetterLyrics, LyricsPlus, NetEase YRC, LRC enrichi de LRCLIB) avant celles minutées à la ligne, puis les
 * paroles simples. Les paroles synchronisées reçoivent toujours un minutage par mot, estimé quand la source
 * n'en donne pas.
 */
class LyricsRepository(
    http: OkHttpClient,
    /** Dossier des paroles gardées avec les titres téléchargés (null : rien n'est gardé). */
    private val offlineDir: File? = null,
    /** Version audio d'un clip (voir [AudioTwin]) : c'est elle qu'on entend, ses paroles qu'il faut. */
    private val audioOf: suspend (Track) -> Track? = { null },
) {
    private val better = BetterLyricsProvider(http)
    private val plus = LyricsPlusProvider(http)
    private val lrclib = LrclibProvider(http)
    private val netease = NeteaseProvider(http)
    /** Par ordre de préférence, à précision égale. */
    private val providers: List<LyricsProvider> = listOf(better, plus, netease, lrclib)
    private val cache = ConcurrentHashMap<String, Lyrics>()
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val translator = LyricsTranslator(http)

    /** Un verrou par titre : le même n'est cherché qu'une fois, et un album qui se télécharge ne fait pas attendre celui qui joue. */
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** [failed] : rien trouvé, mais un service n'a pas répondu ; à redemander plus tard. */
    class Result(val lyrics: Lyrics?, val failed: Boolean = false)

    suspend fun lyricsFor(track: Track): Lyrics? = search(track).lyrics

    suspend fun search(track: Track): Result = locks.getOrPut(track.id) { Mutex() }.withLock { lookup(track) }

    private suspend fun lookup(track: Track): Result {
        val offline = "offline:${track.id}"
        cache[offline]?.let { return Result(it) }
        readOffline(track.id)?.let { cache[offline] = it; return Result(it) }
        val clip = AudioTwin.isClip(track)
        val twin = if (clip) audioOf(track) else null
        // Rangées sous l'enregistrement qu'on entend : celles du clip ne servent pas à sa version audio, ni l'inverse.
        val key = twin?.id ?: track.id
        cache[key]?.let { return Result(it) }
        if (key in missing) return Result(null)
        val failed = AtomicBoolean(false)
        val query = LyricsQuery.clean(twin?.copy(id = track.id) ?: track)
        // LyricsPlus ne vérifie pas la durée : sur un clip sans version audio, ses paroles seraient décalées.
        val usable = if (clip && twin == null) providers - plus else providers
        val found = ask(query, usable, failed)
        val best = found?.let { if (it.synced) Karaoke.withInterludes(Karaoke.complete(it)) else it }
        if (best != null) { cache[key] = best; return Result(best) }
        // Sans réseau ou serveur en panne, « introuvable » n'est pas définitif : on réessaiera plus tard.
        if (!failed.get()) missing += key
        return Result(null, failed.get())
    }

    /**
     * Interroge [usable] en même temps. Dès qu'une réponse suffit, les autres n'ont plus que peu de temps pour faire
     * mieux : une source lente ne retarde pas des paroles déjà là.
     */
    private suspend fun ask(query: Track, usable: List<LyricsProvider>, failed: AtomicBoolean): Lyrics? = coroutineScope {
        val pending = usable.withIndex().associate { (i, p) ->
            i to async {
                try {
                    withTimeout(PROVIDER_TIMEOUT_MS) { p.search(query) }
                } catch (e: TimeoutCancellationException) {
                    failed.set(true)
                    null
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w("UnisonLyrics", p.name, t)
                    failed.set(true)
                    null
                }
            }
        }.toMutableMap()
        val answers = sortedMapOf<Int, LyricsProvider.Answer>()
        fun precise() = answers.entries.firstOrNull { (_, a) -> a.lyrics?.let { it.wordSynced && !Karaoke.doubtful(it) } == true }
        var until = Long.MAX_VALUE
        while (pending.isNotEmpty()) {
            val left = if (until == Long.MAX_VALUE) PROVIDER_TIMEOUT_MS * 2 else until - System.nanoTime() / 1_000_000
            if (left <= 0) break
            val (i, answer) = withTimeoutOrNull(left) {
                select<Pair<Int, LyricsProvider.Answer?>> { pending.forEach { (i, job) -> job.onAwait { i to it } } }
            } ?: break
            pending.remove(i)
            answers[i] = answer ?: continue
            val best = precise()
            // La plus précise est là, et aucune source préférée n'est encore attendue.
            if (best != null && pending.keys.none { it < best.key }) break
            val patience = when {
                best != null -> PREFERRED_GRACE_MS
                answer.lyrics?.let { it.synced && !Karaoke.doubtful(it) } == true -> PRECISE_GRACE_MS
                else -> continue
            }
            until = minOf(until, System.nanoTime() / 1_000_000 + patience)
        }
        pending.values.forEach { it.cancel() }
        val lyrics = answers.values.mapNotNull { it.lyrics }
        val spares = answers.values.mapNotNull { it.spare }
        // Des paroles douteuses (réparées ensuite) ne servent que faute d'autres paroles synchronisées.
        precise()?.value?.lyrics ?: lyrics.firstOrNull { it.synced && !Karaoke.doubtful(it) } ?: spares.firstOrNull { it.synced }
            ?: lyrics.firstOrNull { it.synced } ?: spares.firstOrNull()
    }

    private companion object {
        val TEXTS = MapSerializer(String.serializer(), String.serializer())
        const val PROVIDER_TIMEOUT_MS = 9_000L
        /** Paroles mot à mot trouvées : ce qu'on laisse encore à une source préférée. */
        const val PREFERRED_GRACE_MS = 1_000L
        /** Paroles à la ligne trouvées : ce qu'on laisse encore aux sources mot à mot. */
        const val PRECISE_GRACE_MS = 4_000L
    }

    /**
     * La traduction en [to] de chaque ligne de [lyrics], celles du titre [id] ; null pour les lignes qui n'en ont pas
     * besoin. Gardée avec un titre téléchargé, pour la revoir hors ligne.
     */
    suspend fun translate(id: String, lyrics: Lyrics, to: String): List<String?> = withContext(Dispatchers.IO) {
        val file = offlineTranslation(id, to)
        val saved = file?.takeIf { it.exists() }?.let { runCatching { json.decodeFromString(TEXTS, it.readText()) }.getOrNull() }.orEmpty()
        translator.learn(to, saved)
        val translated = translator.translate(lyrics.lines, to)
        val all = translator.learnt(lyrics.lines, to)
        if (file != null && offlineFile(id)?.exists() == true && all.isNotEmpty() && all != saved) {
            runCatching {
                val tmp = File(file.path + ".tmp")
                tmp.writeText(json.encodeToString(TEXTS, all))
                tmp.renameTo(file)
            }
        }
        translated
    }

    private fun offlineTranslation(id: String, to: String) = offlineDir?.let { File(it, "${SourceTrackId.fileName(id)}.$to.translation") }

    private fun offlineFile(id: String) = offlineDir?.let { File(it, "${SourceTrackId.fileName(id)}.json") }

    private suspend fun readOffline(id: String): Lyrics? = withContext(Dispatchers.IO) {
        val f = offlineFile(id)?.takeIf { it.exists() } ?: return@withContext null
        runCatching { Karaoke.withInterludes(Karaoke.cleaned(json.decodeFromString(Lyrics.serializer(), f.readText()))) }.getOrNull()
    }

    /** Garde les paroles de [track] sur le téléphone, pour les afficher hors ligne. */
    suspend fun keepOffline(track: Track) {
        val dir = offlineDir ?: return
        val result = search(track)
        if (result.failed) return
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            val l = result.lyrics
            if (l == null) { noneFile(track.id)?.createNewFile(); return@withContext }
            val f = File(dir, "${SourceTrackId.fileName(track.id)}.json")
            val tmp = File(dir, "${SourceTrackId.fileName(track.id)}.json.tmp")
            tmp.writeText(json.encodeToString(Lyrics.serializer(), l))
            tmp.renameTo(f)
        }
    }

    /** Marque un titre téléchargé qui n'a de paroles nulle part : on ne les redemande pas à chaque lancement. */
    private fun noneFile(id: String) = offlineDir?.let { File(it, "${SourceTrackId.fileName(id)}.none") }

    /** Les paroles de [id] n'ont pas pu être gardées (service en panne), et sont à redemander. */
    fun offlineDue(id: String): Boolean = offlineDir != null && offlineFile(id)?.exists() == false && noneFile(id)?.exists() == false

    fun forgetOffline(id: String) {
        offlineFile(id)?.delete()
        noneFile(id)?.delete()
        for (language in Locale.getISOLanguages()) offlineTranslation(id, language)?.delete()
        cache.remove("offline:$id")
    }
}
