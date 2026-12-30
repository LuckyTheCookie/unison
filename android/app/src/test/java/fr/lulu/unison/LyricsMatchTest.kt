package fr.lulu.unison

import fr.lulu.unison.lyrics.LyricsMatch
import fr.lulu.unison.lyrics.LyricsRepository
import fr.lulu.unison.lyrics.NeteaseProvider
import fr.lulu.unison.lyrics.normTitle
import fr.lulu.unison.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class LyricsMatchTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun client(answer: (HttpUrl) -> Pair<Int, String>) = OkHttpClient.Builder().addInterceptor { chain ->
        val (code, body) = answer(chain.request().url)
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("test").body(body.toResponseBody()).build()
    }.build()

    private val lrc = "[00:01.00]un\\n[00:05.00]deux\\n[00:09.00]trois"

    @Test
    fun `les titres d'un autre alphabet se distinguent`() {
        for (title in listOf("夜に駆ける", "봄날", "Группа крови", "حبيبي", "ガラス")) assertTrue(title, normTitle(title).isNotEmpty())
        assertNotEquals(normTitle("夜に駆ける"), normTitle("群青"))
        assertNotEquals(normTitle("ガラス"), normTitle("カラス"))
        assertFalse(LyricsMatch.title("夜に駆ける", "群青"))
        assertFalse(LyricsMatch.title("???", "!!!"))
        assertTrue(LyricsMatch.title("???", "???"))
        assertFalse(LyricsMatch.title("Hello", ""))
    }

    @Test
    fun `un ajout ne change pas le titre, un autre mot si`() {
        assertTrue(LyricsMatch.title("Dynamite", "Dynamite (다이너마이트)"))
        assertTrue(LyricsMatch.title("Get Lucky", "Get Lucky feat. Pharrell Williams"))
        assertFalse(LyricsMatch.title("Hello", "Hello Goodbye"))
        assertFalse(LyricsMatch.title("Closer", "Closer (Remix)"))
        assertEquals(true, LyricsMatch.artist("米津玄師", "米津玄師"))
        assertEquals(false, LyricsMatch.artist("米津玄師", "宇多田ヒカル"))
        assertNull(LyricsMatch.artist("米津玄師", "Kenshi Yonezu"))
    }

    @Test
    fun `NetEase ne prend pas une autre chanson japonaise`() = runBlocking {
        val http = client { url ->
            if (url.encodedPath == "/api/search/get") 200 to """{"result":{"songs":[
                {"id":1,"name":"群青","artists":[{"name":"YOASOBI"}],"duration":261000},
                {"id":2,"name":"夜に駆ける","artists":[{"name":"YOASOBI"}],"duration":258000}]}}"""
            else 200 to """{"lrc":{"lyric":"${if (url.queryParameter("id") == "2") lrc else lrc.replace("un", "faux")}"}}"""
        }
        val spare = NeteaseProvider(http).search(Track("x", "夜に駆ける", "YOASOBI", durationMs = 261_000)).spare
        assertEquals("un", spare!!.lines.first().text)
    }

    /** LRCLIB répond à [track], les autres se taisent sans jamais répondre. */
    private fun slowElsewhere(blocked: (HttpUrl) -> Boolean = { it.host != "lrclib.net" }) = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        if (blocked(url)) {
            while (!chain.call().isCanceled()) Thread.sleep(5)
            throw IOException("annulé")
        }
        val body = """{"trackName":"${url.queryParameter("track_name")}","syncedLyrics":"$lrc"}"""
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()
    }.build()

    @Test
    fun `des paroles à la ligne n'attendent pas les sources lentes jusqu'au bout`() = runBlocking {
        val lyrics = withTimeout(6_500) { LyricsRepository(slowElsewhere()).lyricsFor(Track("a", "Titre", "Artiste")) }
        assertEquals("LRCLIB", lyrics?.source)
    }

    @Test
    fun `un titre lent ne retient pas les autres`() = runBlocking {
        val repo = LyricsRepository(slowElsewhere { it.queryParameter("track_name").let { t -> t == null || t == "Lent" } })
        val slow = async(Dispatchers.Default) { repo.lyricsFor(Track("s", "Lent", "Artiste")) }
        val fast = withTimeout(6_500) { repo.lyricsFor(Track("f", "Vite", "Artiste")) }
        assertEquals("LRCLIB", fast?.source)
        assertTrue(slow.isActive)
        slow.cancel()
    }

    @Test
    fun `hors ligne, une panne se redemande et une absence non`() = runBlocking {
        val track = Track("x", "Titre", "Artiste")
        var code = 503
        val dir = tmp.newFolder()
        val repo = LyricsRepository(client { code to "" }, dir)
        repo.keepOffline(track)
        assertTrue(repo.offlineDue("x"))
        assertTrue(repo.search(track).failed)
        code = 404
        repo.keepOffline(track)
        assertFalse(repo.offlineDue("x"))
        repo.forgetOffline("x")
        assertTrue(repo.offlineDue("x"))
    }
}
