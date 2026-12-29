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
import fr.lulu.unison.source.TrackMatcher
import fr.lulu.unison.source.TrackRef
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

/** Parties, mouvements et réenregistrements : même titre « propre », autre morceau. */
class TrackMatcherPartsTest {
    private fun same(a: String, b: String): Boolean {
        fun score(x: String, y: String) = TrackMatcher.score(TrackMatcher.Candidate(x, "A", 0), TrackMatcher.Candidate(y, "A", 0)) != null
        assertEquals("$a / $b", score(a, b), score(b, a))
        return score(a, b)
    }

    @Test fun otherPartsAreRejected() {
        assertFalse(same("Song (Part I)", "Song (Part II)"))
        assertFalse(same("Song, Pt. 1", "Song, Pt. 2"))
        assertFalse(same("Song (Pt. 2)", "Song"))
        assertFalse(same("Song - Partie 1", "Song - 2ème partie"))
        assertFalse(same("Song [Vol. 1]", "Song [Vol. 3]"))
        assertFalse(same("Song (Parts I-V)", "Song (Parts VI-IX)"))
        assertFalse(same("Symphony No. 5 - I. Allegro", "Symphony No. 5 - II. Andante"))
        assertFalse(same("Symphony No. 5 - 1. Allegro", "Symphony No. 5 - 2. Andante"))
        assertFalse(same("Symphony No. 5 (1st movement)", "Symphony No. 5 (4th movement)"))
    }

    @Test fun samePartWrittenDifferently() {
        assertTrue(same("Song (Part II)", "Song - Pt. 2"))
        assertTrue(same("Song (Part Two)", "Song (Part 2) [2011 Remaster]"))
        assertTrue(same("Song (Pts. 1-5)", "Song (Parts I-V)"))
        assertTrue(same("Symphony No. 5 - IV. Finale", "Symphony No. 5 - 4. Finale"))
    }

    @Test fun reRecordingsAreRejected() {
        assertFalse(same("Love Story", "Love Story (Taylor's Version)"))
        assertFalse(same("Love Story", "Love Story (Taylor’s Version)"))
        assertFalse(same("Song", "Song - Re-Recorded"))
        assertFalse(same("Song", "Song (Rerecorded)"))
        assertTrue(same("Love Story (Taylor's Version)", "Love Story - Taylor’s Version"))
    }

    @Test fun contextAloneIsStillTheSameRecording() {
        assertTrue(same("Song", "Song (2011 Remaster)"))
        assertTrue(same("Song", "Song - Remastered 2011"))
        assertTrue(same("Song", "Song (Album Version)"))
        assertTrue(same("Song - Single Version", "Song (Original Version)"))
        assertTrue(same("Song", "Song (From \"Some Film, Vol. 2\")"))
        assertTrue(same("Song", "Song - 2.0"))
    }
}
