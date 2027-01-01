package fr.lulu.unison.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Traduction des paroles, seulement quand on la demande : celle donnée avec les paroles, sinon Google Traduction. */
class LyricsTranslator(http: OkHttpClient) {
    private val http = http.newBuilder().callTimeout(10, TimeUnit.SECONDS).build()

    /** Par langue et texte : un refrain, ou un titre réécouté, n'est pas redemandé. */
    private val known = ConcurrentHashMap<Pair<String, String>, String>()

    /** Traductions déjà obtenues, par exemple gardées avec un titre téléchargé. */
    fun learn(to: String, texts: Map<String, String>) = texts.forEach { (text, translated) -> known[to to text] = translated }

    /** Ce qu'on sait déjà traduire de [lines], à garder pour [learn]. */
    fun learnt(lines: List<LyricLine>, to: String): Map<String, String> =
        lines.map { it.text.trim() }.distinct().mapNotNull { text -> known[to to text]?.let { text to it } }.toMap()

    /**
     * Une traduction par ligne ; null si la ligne est vide, ou déjà dans la langue [to]. Une panne lève une
     * [IOException].
     */
    suspend fun translate(lines: List<LyricLine>, to: String): List<String?> = withContext(Dispatchers.IO) {
        val missing = lines.filter { to !in it.translations }.map { it.text.trim() }.distinct()
            .filter { text -> text.any { it.isLetter() } && !known.containsKey(to to text) }
        for (batch in missing.chunked(BATCH)) {
            val translated = ask(batch, to)
            if (known.size > KEPT) known.clear()
            learn(to, batch.zip(translated).toMap())
        }
        lines.map { line ->
            val text = line.text.trim()
            (line.translations[to] ?: known[to to text])?.takeIf { !it.equals(text, ignoreCase = true) }
        }
    }

    private suspend fun ask(lines: List<String>, to: String): List<String> {
        val url = SERVER.toHttpUrl().newBuilder().addQueryParameter("client", "gtx").addQueryParameter("sl", "auto").addQueryParameter("tl", to).build()
        val form = FormBody.Builder().apply { lines.forEach { add("q", it) } }.build()
        val body = http.text(Request.Builder().url(url).post(form).build()) ?: throw IOException("Traduction refusée")
        val answer = runCatching { Json.parseToJsonElement(body).jsonArray.map { it.jsonArray.let { a -> a[0].jsonPrimitive.content to a[1].jsonPrimitive.content } } }.getOrNull()
        if (answer?.size != lines.size) throw IOException("Réponse inattendue du traducteur")
        // Une ligne déjà dans la bonne langue reste telle quelle, plutôt que reformulée.
        return answer.zip(lines) { (text, from), line -> if (from == to) line else text }
    }

    private companion object {
        /** L'adresse des extensions de Google : sans clé, une traduction par `q`, avec la langue reconnue. */
        const val SERVER = "https://translate.googleapis.com/translate_a/t"
        /** Lignes envoyées à la fois. */
        const val BATCH = 100
        /** Lignes gardées en mémoire, toutes langues confondues. */
        const val KEPT = 10_000
    }
}
