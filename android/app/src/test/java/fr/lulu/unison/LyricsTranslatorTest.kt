package fr.lulu.unison

import fr.lulu.unison.lyrics.LyricLanguage
import fr.lulu.unison.lyrics.LyricLine
import fr.lulu.unison.lyrics.Lyrics
import fr.lulu.unison.lyrics.LyricsRepository
import fr.lulu.unison.lyrics.LyricsTranslator
import fr.lulu.unison.lyrics.Ttml
import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class LyricsTranslatorTest {
    private val asked = mutableListOf<List<String>>()

    /** Un client sans réseau, qui note les lignes envoyées. */
    private fun client(code: Int, body: String) = OkHttpClient.Builder().addInterceptor { chain ->
        val form = chain.request().body as FormBody
        asked += (0 until form.size).map(form::value)
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("test").body(body.toResponseBody()).build()
    }.build()

    private fun lines(vararg texts: String) = texts.map { LyricLine(0, it) }

    @Test
    fun `chaque ligne reçoit sa traduction, demandée une seule fois`() = runBlocking {
        val translator = LyricsTranslator(client(200, """[["Bonjour","en"],["Salut toi","fr"]]"""))
        val song = lines("Hello", "", "Salut à toi", "Hello", "♪")
        repeat(2) { assertEquals(listOf("Bonjour", null, null, "Bonjour", null), translator.translate(song, "fr")) }
        assertEquals(listOf(listOf("Hello", "Salut à toi")), asked)
    }

    @Test
    fun `une traduction donnée avec les paroles n'envoie rien`() = runBlocking {
        val song = listOf(LyricLine(0, "안녕", translations = mapOf("en" to "Hi")))
        assertEquals(listOf("Hi"), LyricsTranslator(client(500, "")).translate(song, "en"))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `une panne ou une réponse décalée est une erreur`() = runBlocking {
        for ((code, body) in listOf(429 to "", 404 to "", 200 to """[["Bonjour","en"]]""", 200 to "<html>")) {
            val result = runCatching { LyricsTranslator(client(code, body)).translate(lines("Hello", "World"), "fr") }
            assertTrue("$code $body", result.exceptionOrNull() is IOException)
        }
    }

    /** Un titre téléchargé garde sa traduction hors ligne, et la perd avec lui. */
    @Test
    fun `la traduction d'un titre téléchargé marche hors ligne`() = runBlocking {
        val dir = Files.createTempDirectory("unison-translation").toFile()
        val song = Lyrics(lines("Hello", "World"), synced = false, source = "test")
        val answer = client(200, """[["Bonjour","en"],["Monde","en"]]""")
        val offline = client(503, "")
        LyricsRepository(answer, dir).translate("x", song, "fr")
        assertTrue("gardée sans téléchargement", dir.list()!!.isEmpty())
        File(dir, "x.json").writeText("{}")
        LyricsRepository(answer, dir).translate("x", song, "fr")
        assertEquals(listOf("Bonjour", "Monde"), LyricsRepository(offline, dir).translate("x", song, "fr"))
        LyricsRepository(offline, dir).forgetOffline("x")
        assertEquals(emptyList<String>(), dir.list()!!.toList())
        dir.delete()
        Unit
    }

    @Test
    fun `les paroles d'Apple gardent leurs traductions`() {
        val ttml = """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><head><metadata><iTunesMetadata><translations>
            <translation type="subtitle" xml:lang="en-US"><text for="L2">Second <span ttm:role="x-bg">(oh)</span></text><text for="L1">First</text></translation></translations></iTunesMetadata></metadata></head>
            <body><div><p begin="1.0" end="2.0" itunes:key="L1"><span begin="1.0" end="2.0">하나</span></p><p begin="3.0" end="4.0" itunes:key="L2">둘</p><p begin="5.0" end="6.0" itunes:key="L3">셋</p></div></body></tt>"""
        assertEquals(listOf("First", "Second", null), Ttml.parse(ttml).map { it.translations["en"] })
    }

    /** Les mêmes exemples que sur PC (`lyric_language.rs`). */
    @Test
    fun `les langues de l'app sont reconnues`() {
        fun guess(text: String) = LyricLanguage.of(lines(*text.split('/').toTypedArray()))
        assertEquals("en", guess("I walk along the river with you/And the night is falling on my town/What are we waiting for"))
        assertEquals("fr", guess("Je marche avec toi dans la nuit/Et les rues sont à nous/J'ai rêvé d'une autre vie"))
        assertEquals("de", guess("Ich gehe mit dir durch die Nacht/Und der Regen ist nicht kalt/Wir sind frei"))
        assertEquals("it", guess("Non so che cosa sei per me/Sono qui e ti aspetto/Questo è il mondo che ho"))
        for (text in listOf("Camino contigo por la noche/Y la ciudad duerme/Quiero bailar hasta mañana", "사랑해 너를/오늘 밤에/the night", "la la la/oh oh oh", "")) assertNull(text, guess(text))
    }
}
