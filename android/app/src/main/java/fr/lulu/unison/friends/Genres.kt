package fr.lulu.unison.friends

import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.library.Recommend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * Le genre des artistes, demandé au catalogue public d'Apple. Seul le nom de l'artiste part, sans compte ni
 * identifiant. Les genres sont gardés en anglais (les deux téléphones comparent les mêmes mots) et traduits à l'affichage.
 */
class Genres(
    private val file: File,
    private val http: OkHttpClient,
    private val url: String = "https://itunes.apple.com/search",
    /** Le catalogue accepte une vingtaine de demandes par minute. */
    private val spacingMs: Long = 3_200,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** [genre] est vide pour un artiste inconnu du catalogue : on ne le redemande pas à chaque fois. */
    @Serializable
    private data class Known(val genre: String, val at: Long)

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    @Volatile private var known: Map<String, Known> = runCatching { json.decodeFromString<Map<String, Known>>(file.readText()) }.getOrDefault(emptyMap())

    /** Par clé d'artiste (voir [Recommend.artistKey]). */
    fun of(key: String): String? = known[key]?.genre?.ifEmpty { null }

    /** Demande les genres qui manquent, un à un ; renvoie vrai si on en a appris. S'arrête à la première panne. */
    suspend fun learn(names: List<String>): Boolean {
        if (!lock.tryLock()) return false
        try {
            val old = now() - KEEP_MS
            val missing = names.take(ARTISTS).filter { n -> known[Recommend.artistKey(n)].let { it == null || it.at < old } }
            var learnt = false
            for ((i, name) in missing.withIndex()) {
                if (i > 0) delay(spacingMs)
                val genre = try { withContext(Dispatchers.IO) { ask(name) } } catch (e: IOException) { break }
                known = known + (Recommend.artistKey(name) to Known(genre, now()))
                learnt = learnt || genre.isNotEmpty()
                withContext(Dispatchers.IO) { runCatching { file.writeText(json.encodeToString(known)) } }
            }
            return learnt
        } finally { lock.unlock() }
    }

    private fun ask(name: String): String {
        val target = url.toHttpUrl().newBuilder().addQueryParameter("term", name).addQueryParameter("entity", "musicArtist")
            .addQueryParameter("limit", "5").addQueryParameter("country", "us").build()
        return http.newCall(Request.Builder().url(target).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("catalogue : ${r.code}")
            val body = r.body?.string().orEmpty()
            val key = Recommend.artistKey(name)
            runCatching {
                json.parseToJsonElement(body).jsonObject["results"]!!.jsonArray.map { it.jsonObject }
                    .map { it["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty() to it }
                    .filter { Recommend.artistKey(it.first) == key }
                    // « Jul » et « Jul$ » ont la même clé : l'écriture exacte d'abord.
                    .maxByOrNull { it.first.equals(name, ignoreCase = true) }
                    ?.second?.get("primaryGenreName")?.jsonPrimitive?.contentOrNull
            }.getOrNull().orEmpty().take(40)
        }
    }

    companion object {
        const val ARTISTS = 20
        private const val KEEP_MS = 90L * 86_400_000

        /** Le nom d'un genre dans la langue de l'app ; ceux qui se disent pareil partout restent tels quels. */
        fun label(genre: String): String = when (genre) {
            "French Pop" -> tr(R.string.genre_french_pop)
            "Hip-Hop/Rap", "Hip-Hop", "Rap" -> tr(R.string.genre_rap)
            "Electronic" -> tr(R.string.genre_electronic)
            "Alternative" -> tr(R.string.genre_alternative)
            "Classical" -> tr(R.string.genre_classical)
            "Soundtrack" -> tr(R.string.genre_soundtrack)
            "Singer/Songwriter" -> tr(R.string.genre_songwriter)
            "Children's Music" -> tr(R.string.genre_children)
            "Worldwide", "World" -> tr(R.string.genre_world)
            "R&B/Soul" -> tr(R.string.genre_rnb)
            "Hard Rock" -> tr(R.string.genre_hard_rock)
            "Dance" -> tr(R.string.genre_dance)
            else -> genre
        }
    }
}
