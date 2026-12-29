package fr.lulu.unison

import fr.lulu.unison.model.Track
import fr.lulu.unison.source.ImportedSource
import fr.lulu.unison.source.ManifestSource
import fr.lulu.unison.source.MusicSource
import fr.lulu.unison.source.ResolverSettings
import fr.lulu.unison.source.SourceConfig
import fr.lulu.unison.source.SourceHealth
import fr.lulu.unison.source.SourceIds
import fr.lulu.unison.source.SourcePolicy
import fr.lulu.unison.source.SourceResolver
import fr.lulu.unison.source.StreamGuard
import fr.lulu.unison.source.StreamInfo
import fr.lulu.unison.source.StreamRequest
import fr.lulu.unison.source.TrackRef
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** Titres gardés d'une source sans `/stream`, relus après un redémarrage (aucune recherche en mémoire). */
class SourceRowAfterRestartTest {
    init { FileTexts.french() }

    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer(); server.start() }
    @After fun tearDown() = server.close()

    private fun source(): ManifestSource {
        val base = server.url("/addon").toString().trimEnd('/')
        return ManifestSource(
            SourceConfig(SourceConfig.idFor(base), "org.exemple.source", "Ma source", "1.0", base, streamEndpoint = false),
            SourcePolicy(debugLocal = false), OkHttpClient(), StreamGuard(), "Unison/test",
        )
    }

    private fun answer(vararg ids: String) {
        val rows = ids.joinToString(",") { """{"id":"$it","title":"Titre","artist":"A","streamURL":"${server.url("/$it.mp3")}"}""" }
        server.enqueue(MockResponse.Builder().setHeader("Content-Type", "application/json").body("""{"tracks":[$rows]}""").build())
    }

    private object NoYouTube : MusicSource {
        override val id = SourceIds.YOUTUBE
        override val displayName = id
        override suspend fun health() = SourceHealth.Ok
        override suspend fun search(query: String, limit: Int) = emptyList<Track>()
        override suspend fun stream(trackId: String, request: StreamRequest): StreamInfo? = null
        override fun invalidate(trackId: String) = Unit
    }

    @Test fun aSavedTrackIsSearchedAgain() = runBlocking<Unit> {
        val s = source()
        val r = SourceResolver(NoYouTube, { if (it == s.id) ImportedSource(s, true) else null }, { ResolverSettings(listOf(s.id), fallbackToYouTube = false) })
        val ref = TrackRef("src:${s.id}::r1", "Titre", "A")
        answer("r2", "r1")
        assertEquals(server.url("/r1.mp3").toString(), r.resolve(ref).url)
        assertEquals("/addon/search?q=Titre%20A", server.takeRequest().target)
        r.resolve(ref)
        assertEquals(1, server.requestCount)
    }

    @Test fun onlyTheExactIdIsUsed() = runBlocking<Unit> {
        val s = source()
        answer("r2"); answer("r3")
        s.prepare("r1", "Titre (Remastered)", "A, B")
        assertNull(s.stream("r1", StreamRequest.Best))
        assertEquals("/addon/search?q=Titre%20%28Remastered%29%20A%2C%20B", server.takeRequest().target)
        assertEquals("/addon/search?q=A%20Titre", server.takeRequest().target)
        // Absent des recherches précédentes, trouvé par une autre : l'absence n'a pas été gardée.
        answer("r1")
        s.search("autre", 5)
        assertNotNull(s.stream("r1", StreamRequest.Best))
    }

    @Test fun noSearchWithoutATitle() = runBlocking<Unit> {
        val s = source()
        s.prepare("r1", " ", "A")
        assertNull(s.stream("r1", StreamRequest.Best))
        assertEquals(0, server.requestCount)
    }
}
