package fr.lulu.unison.source

import fr.lulu.unison.model.Track
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap

/**
 * Qobuz comme source lossless, dans le même esprit que [SaavnSource] (façon Flacora) : la recherche et le flux
 * passent par des proxys Qobuz publics qui détiennent côté serveur ce qu'il faut pour parler à Qobuz, si bien
 * qu'aucun compte n'est demandé ici.
 *
 * - Recherche : Jumo-DL ([SEARCH_BASE]) renvoie des objets Qobuz natifs (`tracks.items`), sans clé — mais vérifie
 *   le Referer et un User-Agent de navigateur, qu'on envoie donc.
 * - Flux : dabmusic ([STREAM_BASE]) donne l'adresse directe du fichier FLAC (signée, servie par streaming.qobuz.com)
 *   à partir de l'identifiant Qobuz, sans clé non plus. Le débit par défaut vise le FLAC Hi-Res (format_id 27,
 *   24 bits jusqu'à 192 kHz), l'« économie de données » le MP3 320 (format_id 5).
 *
 * Les proxys ne sont que des données HTTP non fiables, traitées par la même sécurité que les sources importées
 * ([SourcePolicy]) : HTTPS obligatoire, adresses de flux vérifiées, aucun cookie, tailles bornées.
 *
 * Aucune API Qobuz « sans compte » n'étant stable dans le temps, les deux adresses de base sont des constantes,
 * qu'un proxy compatible peut remplacer sans toucher au reste.
 */
class QobuzSource(
    http: OkHttpClient,
    policy: SourcePolicy,
    userAgent: String,
    /** Adresse de base de la recherche (Jumo-DL), sans « / » final. */
    private val searchBase: String = SEARCH_BASE,
    /** Adresse de base du flux (dabmusic), sans « / » final. */
    private val streamBase: String = STREAM_BASE,
    private val now: () -> Long = System::currentTimeMillis,
) : MusicSource {
    override val id = SourceIds.QOBUZ
    override val displayName = "Qobuz"

    private val searchUrlBase: HttpUrl = searchBase.toHttpUrl()
    private val streamUrlBase: HttpUrl = streamBase.toHttpUrl()
    private val searchRule = policy.ruleFor(searchUrlBase.toString()) ?: error("Adresse de recherche Qobuz refusée")
    private val streamRule = policy.ruleFor(streamUrlBase.toString()) ?: error("Adresse de flux Qobuz refusée")
    /** Jumo-DL vérifie le navigateur : client avec un User-Agent de navigateur. */
    private val searchClient = AddonClient(http, searchRule, BROWSER_UA)
    private val streamClient = AddonClient(http, streamRule, userAgent)

    private class Entry<T>(val value: T, val until: Long)

    private val searches = ConcurrentHashMap<String, Entry<List<Track>>>()
    private val streams = ConcurrentHashMap<String, Entry<StreamInfo?>>()

    override suspend fun health(): SourceHealth = try {
        // On teste la recherche ET le flux : un proxy de recherche qui répond mais un flux en panne n'est pas « OK ».
        val first = search(PROBE_QUERY, 1).firstOrNull()
            ?: return SourceHealth.Unreachable("Aucun résultat")
        val tid = SourceTrackId.parse(first.id)?.second
            ?: return SourceHealth.Unreachable("Résultat invalide")
        if (stream(tid, StreamRequest.Best) != null) SourceHealth.Ok
        else SourceHealth.Unreachable("Flux indisponible")
    } catch (e: AddonException.Rejected) {
        SourceHealth.Rejected(e.message ?: "Refusée")
    } catch (e: AddonException) {
        SourceHealth.Unreachable(e.message ?: "Injoignable")
    }

    override suspend fun search(query: String, limit: Int): List<Track> {
        val q = query.trim().take(MAX_QUERY)
        if (q.isEmpty()) return emptyList()
        searches[q]?.takeIf { it.until > now() }?.let { return it.value.take(limit) }
        val tracks = try {
            parseTracks(searchClient.get(searchUrl(q), AddonClient.MAX_SEARCH_BYTES, headers = SEARCH_HEADERS))
        } catch (e: AddonException.NotFound) {
            emptyList()
        }
        searches[q] = Entry(tracks, now() + SEARCH_TTL_MS)
        trim(searches, MAX_SEARCHES)
        return tracks.take(limit)
    }

    override suspend fun stream(trackId: String, request: StreamRequest): StreamInfo? {
        if (!TOKEN.matches(trackId)) return null
        val quality = quality(request)
        val key = "$trackId|$quality"
        streams[key]?.takeIf { it.until > now() }?.let { return it.value }
        val info = try {
            describeStream(streamClient.get(streamUrl(trackId, quality), AddonClient.MAX_STREAM_BYTES), trackId, quality, now())
        } catch (e: AddonException.NotFound) {
            null
        }?.takeIf { allowedStream(it.url) }
        streams[key] = Entry(info, now() + if (info != null) STREAM_TTL_MS else MISS_TTL_MS)
        trim(streams, MAX_STREAMS)
        return info
    }

    override fun invalidate(trackId: String) {
        streams.keys.removeIf { it.startsWith("$trackId|") }
    }

    /** L'adresse de flux renvoyée par le proxy passe la sécurité des sources (HTTPS, jamais vers le réseau local). */
    private fun allowedStream(raw: String): Boolean {
        val url = runCatching { raw.toHttpUrl() }.getOrNull() ?: return false
        return streamRule.allows(url)
    }

    // --- Spécifique à l'instance : à ajuster si le proxy choisi diffère ---

    /** Recherche de titres. Jumo-DL : `GET {searchBase}/search?query=…&offset=0&limit=…&region=NZ`. */
    private fun searchUrl(query: String): HttpUrl = searchUrlBase.newBuilder()
        .addPathSegment("search")
        .addQueryParameter("query", query)
        .addQueryParameter("offset", "0")
        .addQueryParameter("limit", MAX_TRACKS.toString())
        .addQueryParameter("region", "NZ")
        .build()

    /** Adresse du fichier d'un titre. dabmusic : `GET {streamBase}/stream?trackId=…&quality=…`, réponse portant `url`. */
    private fun streamUrl(trackId: String, quality: String): HttpUrl = streamUrlBase.newBuilder()
        .addPathSegment("stream")
        .addQueryParameter("trackId", trackId)
        .addQueryParameter("quality", quality)
        .build()

    private fun <V> trim(map: ConcurrentHashMap<String, V>, max: Int) {
        if (map.size > max) map.keys.take(map.size - max).forEach { map.remove(it) }
    }

    companion object {
        /** Recherche : Jumo-DL (objets Qobuz natifs, keyless). Remplaçable par un proxy compatible. */
        const val SEARCH_BASE = "https://jumo-dl.pages.dev"
        /** Flux : dabmusic (adresse directe du fichier FLAC à partir de l'identifiant Qobuz, keyless). */
        const val STREAM_BASE = "https://dabmusic.xyz/api"

        private const val BROWSER_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/144.0.0.0 Safari/537.36"
        private val SEARCH_HEADERS = mapOf("Referer" to "https://jumo-dl.pages.dev/")

        private const val MAX_QUERY = 200
        private const val MAX_TRACKS = 50
        private const val MAX_SEARCHES = 64
        private const val MAX_STREAMS = 128
        private const val SEARCH_TTL_MS = 10 * 60_000L
        private const val STREAM_TTL_MS = 5 * 60_000L
        private const val MISS_TTL_MS = 2 * 60_000L
        private const val DEFAULT_STREAM_LIFETIME_MS = 30 * 60_000L

        /** Identifiants de titres Qobuz : numériques. */
        private val TOKEN = Regex("^[0-9]{1,15}$")
        private const val PROBE_QUERY = "music"

        /** Qualité Qobuz (format_id) : 27 = 24 bits jusqu'à 192 kHz, 5 = MP3 320 (économie de données). */
        private const val BEST_QUALITY = "27"
        private const val LOW_QUALITY = "5"
        /** Plafond de l'« économie de données », en kbps. */
        private const val LOW_CAP_KBPS = 192
        private const val MP3_KBPS = 320

        private val Store = Json { ignoreUnknownKeys = true; isLenient = true }

        /** Qualité demandée au proxy pour [request] : son meilleur FLAC Hi-Res, ou du MP3 en économie de données. */
        fun quality(request: StreamRequest): String = when (request) {
            StreamRequest.Best -> BEST_QUALITY
            is StreamRequest.Capped -> if (request.maxKbps <= LOW_CAP_KBPS) LOW_QUALITY else BEST_QUALITY
        }

        /**
         * Titres lus de la réponse de recherche (`{ "tracks": { "items": [ objets Qobuz ] } }`). Échoue si ce n'est
         * pas du JSON de recherche : un proxy en panne renvoie souvent sa page d'accueil HTML avec un code 200, qu'il
         * ne faut pas lire comme une recherche vide (sinon la source paraît « en ligne » et le vide est mis en cache).
         */
        fun parseTracks(text: String): List<Track> {
            val root = runCatching { Store.parseToJsonElement(text) }.getOrNull() as? JsonObject
                ?: throw AddonException.Rejected("Réponse de recherche Qobuz inattendue (pas du JSON)")
            val items = (root["tracks"] as? JsonObject)?.get("items") as? JsonArray
                ?: root["items"] as? JsonArray
                ?: root["data"] as? JsonArray
                ?: throw AddonException.Rejected("Réponse de recherche Qobuz sans liste de titres")
            return items.asSequence().mapNotNull { it as? JsonObject }
                .mapNotNull { trackOf(it) }.distinctBy { it.id }.take(MAX_TRACKS).toList()
        }

        private fun trackOf(o: JsonObject): Track? {
            val tokenId = (o["id"] as? JsonPrimitive)?.content?.takeIf { TOKEN.matches(it) } ?: return null
            val titleBase = o.str("title")?.cleanText()?.takeIf { it.isNotBlank() } ?: return null
            val version = o.str("version")?.cleanText()?.takeIf { it.isNotBlank() }
            val title = if (version != null) "$titleBase ($version)" else titleBase
            val album = o["album"] as? JsonObject
            val artist = (o["performer"] as? JsonObject)?.str("name")?.cleanText()
                ?: (o["artist"] as? JsonObject)?.str("name")?.cleanText()
                ?: album?.let { (it["artist"] as? JsonObject)?.str("name")?.cleanText() }
                ?: ""
            val durationS = (o["duration"] as? JsonPrimitive)?.longOrNull?.coerceAtLeast(0) ?: 0
            val cover = (album?.get("image") as? JsonObject)?.let { it.str("large") ?: it.str("small") ?: it.str("thumbnail") }
                ?.take(2_048).orEmpty()
            val explicit = (o["parental_warning"] as? JsonPrimitive)?.booleanOrNull == true
            return Track(
                id = SourceTrackId.make(SourceIds.QOBUZ, tokenId),
                title = title,
                artist = artist,
                album = album?.str("title")?.cleanText().orEmpty(),
                cover = cover,
                durationMs = durationS * 1000,
                explicit = explicit,
            )
        }

        /** [StreamInfo] tiré de la réponse d'adresse de fichier (champ `url` + format éventuellement annoncé), ou null. */
        fun describeStream(text: String, trackId: String, quality: String, now: Long): StreamInfo? {
            val o = runCatching { Store.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            val url = (o.str("url") ?: (o["data"] as? JsonObject)?.str("url"))
                ?.takeIf { it.startsWith("https://") } ?: return null
            val mime = o.str("mime_type")
            val mp3 = quality == LOW_QUALITY
            val codec = when {
                mime?.endsWith("/flac") == true -> "flac"
                mime?.contains("mpeg") == true || mime?.endsWith("/mp3") == true -> "mp3"
                mp3 -> "mp3"
                else -> "flac"
            }
            val bitDepth = (o["bit_depth"] as? JsonPrimitive)?.longOrNull?.toInt()?.takeIf { it > 0 }
            val sampleRate = (o["sampling_rate"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 }?.let { (it * 1000).toInt() }
            return StreamInfo(
                url = url,
                expiresAtMs = expiryFromUrl(url) ?: (now + DEFAULT_STREAM_LIFETIME_MS),
                mimeType = mime ?: if (codec == "flac") "audio/flac" else "audio/mpeg",
                codec = codec,
                container = if (codec == "flac") "flac" else "mp3",
                sampleRateHz = sampleRate,
                bitDepth = bitDepth,
                bitrateKbps = if (codec == "mp3") MP3_KBPS else null,
                contentLength = (o["file_size"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0 },
                sourceId = SourceIds.QOBUZ,
                cacheKey = "qobuz:$trackId:$quality",
            )
        }

        /**
         * Les adresses signées de Qobuz portent leur expiration en secondes Unix, sous un nom qui varie selon la
         * source (`expire`, `etsp`, `exp`) : on la lit pour ne pas servir un lien déjà mort. À défaut, [describeStream]
         * retombe sur une durée de vie par défaut.
         */
        private fun expiryFromUrl(url: String): Long? {
            val u = url.toHttpUrlSafe() ?: return null
            return EXPIRY_PARAMS.firstNotNullOfOrNull { u.queryParameter(it)?.toLongOrNull() }
                ?.takeIf { it > 0 }?.times(1000)
        }

        private val EXPIRY_PARAMS = listOf("expire", "etsp", "exp")

        private fun String.toHttpUrlSafe(): HttpUrl? = runCatching { toHttpUrl() }.getOrNull()

        private fun String.cleanText() = this.filterNot(Char::isISOControl).trim().take(300)

        private fun JsonObject.str(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    }
}
