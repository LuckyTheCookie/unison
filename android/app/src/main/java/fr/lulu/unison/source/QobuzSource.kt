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
 * Qobuz comme source lossless, dans le même esprit que [SaavnSource] : la recherche et le flux passent par un
 * proxy Qobuz public (celui que [API_BASE] désigne), qui détient côté serveur ce qu'il faut pour parler à Qobuz,
 * si bien qu'aucun compte n'est demandé ici. Chaque titre trouvé renvoie un objet Qobuz natif (le proxy ne fait
 * que le relayer) ; on en tire l'identifiant numérique, puis on redemande au proxy l'adresse directe du fichier
 * FLAC (signée et temporaire, servie par streaming.qobuz.com). Le débit par défaut vise le FLAC Hi-Res
 * (24 bits jusqu'à 192 kHz), et l'« économie de données » bascule sur du MP3.
 *
 * Le proxy n'est que des données HTTP non fiables, traitées par la même sécurité que les sources importées
 * ([SourcePolicy]) : HTTPS obligatoire, adresses de flux vérifiées, aucun cookie, tailles bornées.
 *
 * Deux détails seuls dépendent de l'instance choisie, isolés pour pouvoir changer de proxy en un seul endroit :
 * [searchUrl] (chemin et paramètre de la recherche) et [streamUrl] (chemin pour obtenir l'adresse du fichier).
 * Le reste lit des objets Qobuz natifs, communs à tous ces proxies.
 */
class QobuzSource(
    http: OkHttpClient,
    policy: SourcePolicy,
    userAgent: String,
    /** Adresse de base du proxy Qobuz, sans « / » final. Remplaçable par n'importe quelle instance compatible. */
    private val apiBase: String = API_BASE,
    private val now: () -> Long = System::currentTimeMillis,
) : MusicSource {
    override val id = SourceIds.QOBUZ
    override val displayName = "Qobuz"

    private val base: HttpUrl = apiBase.toHttpUrl()
    private val rule = policy.ruleFor(base.toString()) ?: error("Adresse du proxy Qobuz refusée")
    private val client = AddonClient(http, rule, userAgent)

    private class Entry<T>(val value: T, val until: Long)

    private val searches = ConcurrentHashMap<String, Entry<List<Track>>>()
    private val streams = ConcurrentHashMap<String, Entry<StreamInfo?>>()

    override suspend fun health(): SourceHealth = try {
        search(PROBE_QUERY, 1)
        SourceHealth.Ok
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
            parseTracks(client.get(searchUrl(q), AddonClient.MAX_SEARCH_BYTES))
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
            describeStream(client.get(streamUrl(trackId, quality), AddonClient.MAX_STREAM_BYTES), trackId, quality, now())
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
        return rule.allows(url)
    }

    // --- Spécifique à l'instance : à ajuster si le proxy choisi diffère ---

    /** Recherche de titres. Contrat type qobuz-rest-api / Qobuz natif : `GET {base}/search?q=…&type=tracks`. */
    private fun searchUrl(query: String): HttpUrl = base.newBuilder()
        .addPathSegment("search")
        .addQueryParameter("q", query)
        .addQueryParameter("type", "tracks")
        .addQueryParameter("limit", MAX_TRACKS.toString())
        .build()

    /** Adresse du fichier d'un titre : `GET {base}/download-url/{id}?quality=…`, réponse portant le champ `url`. */
    private fun streamUrl(trackId: String, quality: String): HttpUrl = base.newBuilder()
        .addPathSegment("download-url")
        .addPathSegment(trackId)
        .addQueryParameter("quality", quality)
        .build()

    private fun <V> trim(map: ConcurrentHashMap<String, V>, max: Int) {
        if (map.size > max) map.keys.take(map.size - max).forEach { map.remove(it) }
    }

    companion object {
        /**
         * Instance publique du proxy Qobuz. À remplacer par celle que l'on veut ; si son format de réponse diffère,
         * seules [searchUrl]/[streamUrl] et le parsing ci-dessous sont à ajuster.
         */
        const val API_BASE = "https://dab.yeet.su/api"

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

        /** Plafond de l'« économie de données », en kbps : au-delà on sert du FLAC, en dessous du MP3. */
        private const val LOW_CAP_KBPS = 192
        private const val MP3_KBPS = 320

        private val Store = Json { ignoreUnknownKeys = true; isLenient = true }

        /** Qualité demandée au proxy pour [request] : son meilleur FLAC Hi-Res, ou du MP3 en économie de données. */
        fun quality(request: StreamRequest): String = when (request) {
            StreamRequest.Best -> "hi96"
            is StreamRequest.Capped -> if (request.maxKbps <= LOW_CAP_KBPS) "mp3" else "flac"
        }

        /** Titres lus de la réponse de recherche (`{ "tracks": { "items": [ objets Qobuz ] } }`). */
        fun parseTracks(text: String): List<Track> {
            val root = runCatching { Store.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return emptyList()
            val items = (root["tracks"] as? JsonObject)?.get("items") as? JsonArray
                ?: root["items"] as? JsonArray
                ?: root["data"] as? JsonArray
                ?: return emptyList()
            return items.asSequence().mapNotNull { it as? JsonObject }
                .mapNotNull { trackOf(it) }.distinctBy { it.id }.take(MAX_TRACKS).toList()
        }

        private fun trackOf(o: JsonObject): Track? {
            val tokenId = (o["id"] as? JsonPrimitive)?.content?.takeIf { TOKEN.matches(it) } ?: return null
            val title = o.str("title")?.cleanText()?.takeIf { it.isNotBlank() } ?: return null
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

        /** [StreamInfo] tiré de la réponse d'adresse de fichier (champ `url` + format annoncé), ou null si illisible. */
        fun describeStream(text: String, trackId: String, quality: String, now: Long): StreamInfo? {
            val o = runCatching { Store.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            val url = (o.str("url") ?: (o["data"] as? JsonObject)?.str("url"))
                ?.takeIf { it.startsWith("https://") } ?: return null
            val mime = o.str("mime_type")
            val codec = when {
                mime?.endsWith("/flac") == true -> "flac"
                mime?.contains("mpeg") == true || mime?.endsWith("/mp3") == true -> "mp3"
                quality == "mp3" -> "mp3"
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

        /** Les adresses signées de Qobuz portent « expire=<secondes> » : on en fait la date d'expiration du flux. */
        private fun expiryFromUrl(url: String): Long? =
            url.toHttpUrlSafe()?.queryParameter("expire")?.toLongOrNull()?.takeIf { it > 0 }?.times(1000)

        private fun String.toHttpUrlSafe(): HttpUrl? = runCatching { toHttpUrl() }.getOrNull()

        private fun String.cleanText() = this.filterNot(Char::isISOControl).trim().take(300)

        private fun JsonObject.str(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    }
}
