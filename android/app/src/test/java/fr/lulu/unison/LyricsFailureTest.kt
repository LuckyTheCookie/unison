package fr.lulu.unison

import fr.lulu.unison.lyrics.LrclibProvider
import fr.lulu.unison.lyrics.LyricsPlusProvider
import fr.lulu.unison.lyrics.LyricsRepository
import fr.lulu.unison.model.Track
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** Une panne de serveur n'est pas une absence de paroles. */
class LyricsFailureTest {
    private val track = Track("x", "One More Time", "Daft Punk", durationMs = 320_000)
    private val calls = AtomicInteger()
    private val synced = """{"trackName":"One More Time","artistName":"Daft Punk","duration":320,"syncedLyrics":"[00:01.00]a\n[00:05.00]b\n[00:09.00]c"}"""

    /** Un client sans réseau : [answer] donne le statut et le corps de chaque adresse. */
    private fun client(answer: (HttpUrl) -> Pair<Int, String>) = OkHttpClient.Builder().addInterceptor { chain ->
        calls.incrementAndGet()
        val (code, body) = answer(chain.request().url)
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("test").body(body.toResponseBody()).build()
    }.build()

    @Test
    fun `une panne n'est pas retenue comme une absence`() = runBlocking {
        for (status in listOf(429, 500, 503)) {
            var down = true
            val repo = LyricsRepository(client { url ->
                if (down) status to "" else if (url.encodedPath == "/api/get") 200 to synced else 404 to ""
            })
            assertNull(repo.lyricsFor(track))
            down = false
            assertNotNull("après un $status", repo.lyricsFor(track))
        }
    }

    @Test
    fun `une vraie absence n'est pas redemandée`() = runBlocking {
        val repo = LyricsRepository(client { 404 to "" })
        assertNull(repo.lyricsFor(track))
        val first = calls.get()
        assertNull(repo.lyricsFor(track))
        assertEquals(first, calls.get())
    }

    @Test
    fun `LRCLIB garde le résultat de l'autre requête`() = runBlocking {
        val bySearch = LrclibProvider(client { if (it.encodedPath == "/api/search") 200 to "[$synced]" else 503 to "" })
        assertEquals(3, bySearch.find(track)!!.lines.size)
        val plain = LrclibProvider(client { if (it.encodedPath == "/api/get") 200 to synced.replace("syncedLyrics", "plainLyrics") else 503 to "" })
        val answer = plain.search(track)
        assertNull(answer.lyrics)
        assertNotNull(answer.spare)
    }

    @Test
    fun `LyricsPlus ne signale une panne que si aucun miroir n'a répondu`() = runBlocking {
        assertTrue(runCatching { LyricsPlusProvider(client { 502 to "" }).find(track) }.exceptionOrNull() is IOException)
        val hosts = mutableListOf<String>()
        assertNull(LyricsPlusProvider(client { url ->
            synchronized(hosts) { if (url.host !in hosts) hosts += url.host; if (hosts.first() == url.host) 404 to "" else 502 to "" }
        }).find(track))
        val lyrics = """{"lyrics":[{"time":1000,"text":"a"},{"time":2000,"text":"b"},{"time":3000,"text":"c"}]}"""
        val mirrors = mutableListOf<String>()
        assertNotNull(LyricsPlusProvider(client { url ->
            synchronized(mirrors) { if (url.host !in mirrors) mirrors += url.host; if (mirrors.first() == url.host) 502 to "" else 200 to lyrics }
        }).find(track))
    }
}
