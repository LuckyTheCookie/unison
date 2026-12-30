package fr.lulu.unison

import fr.lulu.unison.model.Member
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.model.Track
import fr.lulu.unison.session.Cmd
import fr.lulu.unison.session.SessionLogic
import fr.lulu.unison.source.AudioTwin
import fr.lulu.unison.source.MusicSource
import fr.lulu.unison.source.SourceHealth
import fr.lulu.unison.source.SourceIds
import fr.lulu.unison.source.SourceResolver
import fr.lulu.unison.source.StreamInfo
import fr.lulu.unison.source.StreamRequest
import fr.lulu.unison.source.StreamUnavailableException
import fr.lulu.unison.source.TrackRef
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

private val clip = Track("clip", "Sports car", "Tate McRae", cover = "https://i.ytimg.com/vi/x/hq720.jpg", durationMs = 188_000)
private val audio = Track("audio", "Sports car", "Tate McRae", cover = "https://lh3.googleusercontent.com/x", durationMs = 200_000)

/** Le clip et sa version audio, tels que le lecteur et les téléchargements les demandent. */
class ClipAudioTest {
    init { FileTexts.french() }

    private class YouTube(var broken: Set<String> = emptySet(), var offline: Boolean = false) : MusicSource {
        override val id = SourceIds.YOUTUBE
        override val displayName = id
        override suspend fun health() = SourceHealth.Ok
        override suspend fun search(query: String, limit: Int) = emptyList<Track>()
        override suspend fun stream(trackId: String, request: StreamRequest): StreamInfo {
            if (offline) throw IOException("hors ligne")
            if (trackId in broken) throw StreamUnavailableException("indisponible")
            return StreamInfo("https://a.example.test/$trackId", expiresAtMs = 0, sourceId = id, cacheKey = "$trackId.251", itag = 251)
        }
        override fun invalidate(trackId: String) = Unit
    }

    private fun resolver(yt: YouTube, awaited: Boolean = true, songs: suspend (String) -> List<Track>) =
        SourceResolver(yt, { null }, clips = AudioTwin(songs), awaited = { awaited })
    private suspend fun SourceResolver.key() = resolve(TrackRef.of(clip)).cacheKey

    @Test fun theAudioVersionPlaysInstead() = runTest {
        assertEquals("audio.251", resolver(YouTube()) { listOf(audio) }.key())
    }

    @Test fun anUnplayableAudioVersionFallsBackToTheClip() = runTest {
        val yt = YouTube(broken = setOf("audio"))
        val r = resolver(yt) { listOf(audio) }
        assertNull(r.playableAudio(clip))
        assertEquals("clip.251", r.key())
        // Rouvert plus tard (saut) : toujours le clip.
        yt.broken = emptySet()
        assertEquals("clip.251", r.key())
    }

    @Test fun aClipThatStartedStaysTheClip() = runTest {
        var down = true
        val r = resolver(YouTube()) { if (down) throw IOException("coupure") else listOf(audio) }
        assertEquals("clip.251", r.key())
        down = false
        assertEquals("clip.251", r.key())
    }

    @Test fun nothingIsChosenWhileOffline() = runTest {
        val yt = YouTube(offline = true)
        val r = resolver(yt) { if (yt.offline) throw IOException("hors ligne") else listOf(audio) }
        try { r.key(); fail("aucun flux attendu") } catch (_: IOException) { }
        yt.offline = false
        assertEquals("audio.251", r.key())
    }

    @Test fun aSlowSearchHardlyDelaysTheClip() = runTest {
        assertEquals("clip.251", resolver(YouTube()) { awaitCancellation() }.key())
        assertTrue("$currentTime ms", currentTime <= 2_500)
    }

    @Test fun aClipPreparedAheadWaitsLonger() = runTest {
        // En pause ou à suivre, personne n'attend : une recherche lente aboutit quand même.
        assertEquals("audio.251", resolver(YouTube(), awaited = false) { delay(4_000); listOf(audio) }.key())
        assertEquals("clip.251", resolver(YouTube()) { delay(4_000); listOf(audio) }.key())
    }

    @Test fun aClipAskedAsIsIsNotReplaced() = runTest {
        // À plusieurs, le lecteur demande exactement la vidéo de la file.
        assertEquals("clip.251", resolver(YouTube()) { listOf(audio) }.resolve(TrackRef.of(clip).copy(clip = false)).cacheKey)
    }
}

/** La version audio mise dans une file ouverte aux invités, et la fin d'un titre dont la durée annoncée est fausse. */
class SharedClipTest {
    private var clock = 1_000L
    private val logic = SessionLogic(now = { clock }, shuffler = { it.reversed() })
    private val me = Member("me", "Moi", 1, isHost = true)
    private fun t(id: String) = Track(id, id, "A", durationMs = 100_000)
    private fun playing(vararg tracks: Track) = logic.apply(SessionSnapshot(members = listOf(me)), Cmd.PlayTracks(tracks.toList(), 0, false), "me")
    private fun SessionSnapshot.withGuest() = copy(members = members + Member("g", "Léa", 2))

    @Test fun aComingClipBecomesAnotherItem() {
        val s = playing(t("a"), clip, t("b")).withGuest()
        val old = s.queue[0].uid
        val next = logic.useAudio(s, old, "clip", audio)
        assertEquals(listOf("audio", "b"), next.queue.map { it.track.id })
        assertNotEquals(old, next.queue[0].uid)
        assertTrue(next.version > s.version)
        assertEquals(s, logic.useAudio(s, old, "autre", audio))
    }

    @Test fun shuffleKeepsTheOriginalOrder() {
        val s = logic.apply(playing(t("a"), clip, t("b")), Cmd.SetShuffle(true), "me")
        val item = s.queue.first { it.track.id == "clip" }
        val next = logic.useAudio(s, item.uid, "clip", audio)
        assertEquals(listOf("audio", "b"), logic.apply(next, Cmd.SetShuffle(false), "me").queue.map { it.track.id })
    }

    @Test fun theCurrentClipIsReplacedOnlyWhileAlone() {
        val s = playing(clip, t("b"))
        val item = s.anchor.item!!
        val alone = logic.useAudio(s, item.uid, "clip", audio)
        assertEquals("audio", alone.anchor.item?.track?.id)
        assertEquals(item.uid, alone.anchor.item?.uid)
        assertEquals(s.withGuest(), logic.useAudio(s.withGuest(), item.uid, "clip", audio))
    }

    @Test fun thePlayerDurationDecidesTheEnd() {
        val s = playing(clip)
        clock += 193_000
        assertTrue(logic.isOverdue(s, 4_000))
        assertFalse(logic.isOverdue(s, 4_000, playerMs = 200_000))
        clock += 12_000
        assertTrue(logic.isOverdue(s, 4_000, playerMs = 200_000))
    }
}
