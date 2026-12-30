package fr.lulu.unison

import fr.lulu.unison.lyrics.Karaoke
import fr.lulu.unison.lyrics.LyricLine
import fr.lulu.unison.lyrics.LyricWord
import fr.lulu.unison.lyrics.LyricsPlusProvider
import fr.lulu.unison.model.Track
import fr.lulu.unison.source.AudioTwin
import fr.lulu.unison.source.TrackRef
import fr.lulu.unison.source.TrackUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.Response
import okhttp3.Protocol
import okhttp3.OkHttpClient
import kotlinx.coroutines.runBlocking
import fr.lulu.unison.lyrics.LyricsRepository

/** Paroles surlignées trop tôt : faux minutages de LyricsPlus, et clips vidéo. */
class LyricsTimingTest {
    private fun line(vararg w: LyricWord) = LyricLine(w.first().startMs, w.joinToString("") { it.text }, w.toList())

    @Test
    fun `un premier mot étiré sur l'instrumental est recalé`() {
        // « World Eater » : « As » dure 61,8 s ; LRCLIB fait commencer la ligne à 123,42 s.
        val fixed = Karaoke.anchored(line(LyricWord(62_037, 123_887, "As "), LyricWord(123_912, 124_200, "silence")))
        assertEquals(123_312, fixed.timeMs)
        assertEquals(LyricWord(123_312, 123_912, "As "), fixed.words!![0])
    }

    @Test
    fun `un premier mot isolé loin avant la suite aussi`() {
        val fixed = Karaoke.anchored(line(LyricWord(160_850, 161_250, "As "), LyricWord(166_537, 166_700, "the")))
        assertEquals(166_137, fixed.timeMs)
    }

    @Test
    fun `un mot tenu ne bouge pas`() {
        val held = line(LyricWord(10_000, 15_000, "Yeah "), LyricWord(15_100, 15_400, "now"))
        assertEquals(held, Karaoke.anchored(held))
    }

    @Test
    fun `la ligne des auteurs est retirée`() {
        fun l(t: Long, text: String) = LyricsPlusProvider.Line(time = t, text = text)
        val lines = LyricsPlusProvider.parse(
            LyricsPlusProvider.Response(lyrics = listOf(l(1_669, "Tate McRae/Ryan Tedder/Grant Boutin"), l(10_916, "Hey cute jeans"))),
        )
        assertEquals(listOf("Hey cute jeans"), lines.map { it.text })
    }

    @Test
    fun `des minutages aberrants font préférer une autre source`() = runBlocking {
        val plus = """{"lyrics":[
            {"time":32862,"syllabus":[{"time":32862,"duration":15688,"text":"World "},{"time":61025,"duration":225,"text":"eater"}]},
            {"time":126000,"text":"b"},{"time":129000,"text":"c"}]}"""
        val lrc = """{"trackName":"World Eater","duration":295,"syncedLyrics":"[00:12.74]World eater\n[02:03.42]b\n[02:06.29]c"}"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            val body = when {
                url.encodedPath == "/v2/lyrics/get" -> plus
                url.encodedPath == "/api/get" -> lrc
                else -> null
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (body == null) 404 else 200)
                .message("test").body(body.orEmpty().toResponseBody()).build()
        }.build()
        val found = LyricsRepository(http).lyricsFor(Track("w", "World Eater", "Bolt Thrower", durationMs = 295_000))!!
        assertEquals("LRCLIB", found.source)
        assertEquals(12_740, found.lines.first { it.text.isNotBlank() }.timeMs)
    }

    private val clip = Track("7InTkBxPtK4", "Sports car", "Tate McRae", cover = "https://i.ytimg.com/vi/x/hq720.jpg", durationMs = 188_000)
    private fun song(id: String, title: String, artist: String = "Tate McRae", ms: Long = 165_000) =
        Track(id, title, artist, cover = "https://lh3.googleusercontent.com/x", durationMs = ms)

    @Test
    fun `un clip prend la version audio, pas un live ni un remix`() {
        val songs = listOf(
            song("live", "Sports car (Live)"),
            song("remix", "Sports car (Remix)"),
            song("other", "Sports car", artist = "Someone Else"),
            song("long", "Sports car", ms = 400_000),
            song("audio", "Sports car"),
        )
        assertEquals("audio", AudioTwin.pick(clip, songs)?.id)
        assertNull(AudioTwin.pick(clip, songs.dropLast(1)))
    }

    @Test
    fun `l'adresse du titre dit que c'est un clip`() {
        assertEquals(true, TrackUri.parse(TrackUri.build(clip))!!.clip)
        assertEquals(false, TrackRef.of(song("a", "b")).clip)
    }
}
