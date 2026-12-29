package fr.lulu.unison

import fr.lulu.unison.auto.CarSource
import fr.lulu.unison.auto.VoiceAnswer
import fr.lulu.unison.auto.VoiceRequest
import fr.lulu.unison.library.LibraryEntry
import fr.lulu.unison.library.LibrarySource
import fr.lulu.unison.library.PlaylistSummary
import fr.lulu.unison.library.SmartPlaylist
import fr.lulu.unison.model.Track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VoiceRequestTest {
    private val periph = Track("p", "Périph de nuit", "Nora Velt")
    private val vitres = Track("v", "Vitres baissées", "Nora Velt")
    private val citron = Track("c", "Citron givré", "Pamplune")
    private val metro = Track("m", "Dernier métro", "Les Rivages")
    private var online = true
    private var queue = false
    private var catalog: suspend (String) -> List<Track> = { emptyList() }
    private var favorites = listOf(periph, citron)
    private var downloaded = listOf(citron)

    private val source = object : CarSource {
        val route = listOf(vitres, metro)
        override suspend fun favorites() = favorites
        override suspend fun playlists() = listOf(PlaylistSummary(1, "Route des vacances", 2, null), PlaylistSummary(2, "Citron givré", 1, null))
        override suspend fun playlistTracks(pid: Long) = if (pid == 1L) route else listOf(metro)
        override suspend fun recent() = listOf(metro)
        override suspend fun downloads() = downloaded
        override suspend fun smart() = mapOf(SmartPlaylist.Month to listOf(metro, periph))
        override fun playable(track: Track) = online || downloaded.any { it.id == track.id }
        override suspend fun entries() = favorites.map { LibraryEntry(it, LibrarySource.Favorite) } + route.map { LibraryEntry(it, LibrarySource.Playlist("Route des vacances")) }
    }
    private val voice = VoiceRequest(source, { catalog(it) }, { online }, { queue })
    private fun ask(said: String) = runBlocking { voice.answer(said) }
    private fun played(said: String) = (ask(said) as VoiceAnswer.Play).what
    private fun sorry(said: String) = (ask(said) as VoiceAnswer.Sorry).message

    @Before fun french() = FileTexts.french()

    @Test fun nothingPreciseResumesThenFallsBack() {
        queue = true
        assertEquals(VoiceAnswer.Resume, ask("  "))
        queue = false
        assertTrue(played("").let { it.whole && it.shuffle && it.from?.key == "fav" })
        favorites = emptyList()
        assertEquals(listOf(citron), played("").tracks)
        downloaded = emptyList()
        assertEquals(listOf(metro), played("").tracks)
        online = false
        assertEquals("Pas de réseau, et rien n’est téléchargé.", sorry(""))
    }

    @Test fun listsByName() {
        assertEquals("fav", played("mes favoris").from?.key)
        assertEquals("p:1", played("route des vacances").from?.key)
        assertEquals("p:1", played("ma playlist vacances").from?.key)
        assertEquals("p:1", played("la playlist vacances").from?.key)
        // Un simple article ne parle pas d'une playlist : « les vacances » peut être un artiste.
        assertTrue(ask("les vacances") is VoiceAnswer.Sorry)
        assertEquals("dl", played("hors ligne").from?.key)
        assertEquals("s:month", played("Top du mois").from?.key)
        // Une playlist à soi passe avant le titre du même nom.
        assertEquals("p:2", played("Citron givré").from?.key)
    }

    @Test fun ownTracksComeBeforeTheCatalog() {
        catalog = { error("le catalogue ne doit pas être demandé") }
        assertEquals(listOf(periph), played("périph de nuit").tracks)
        assertEquals(listOf(periph), played("Periph de nuit de Nora Velt").tracks)
        assertEquals(listOf(periph, vitres), played("nora velt").tracks)
        assertTrue(played("nora velt").whole)
    }

    @Test fun theRestComesFromTheCatalog() {
        val hit = Track("x", "Inconnue", "Halo Nord"); val other = Track("y", "Orage bleu", "Halo Nord"); val cover = Track("z", "Inconnue (reprise)", "Quelqu'un")
        catalog = { listOf(hit, cover, other) }
        assertEquals(listOf(hit), played("inconnue").tracks)
        assertEquals(listOf(hit, other), played("halo nord").tracks)
        // Le mot « vacances » est celui d'une playlist, pas d'un titre : ses titres ne répondent pas à la demande.
        assertEquals(listOf(hit), played("vacances").tracks)
        catalog = { emptyList() }
        assertEquals("Rien trouvé pour « Norah Velte »", sorry("Norah Velte"))
        catalog = { throw java.io.IOException() }
        assertEquals("Pas de réseau. Réessaie dans un instant.", sorry("Norah Velte"))
    }

    @Test fun offlineOnlyWhatIsHere() {
        online = false
        assertEquals("Pas de réseau, et ce n’est pas téléchargé.", sorry("périph de nuit"))
        assertEquals(listOf(citron), played("citron givré").tracks)
        assertEquals(listOf(citron), played("mes favoris").tracks)
    }

    /** Le micro du mode voiture rend la phrase entière. */
    @Test fun onlyWhatIsAskedIsKept() {
        fun check(said: String, asked: String) = org.junit.Assert.assertEquals(said, asked, VoiceRequest.asked(said))
        check("Mets Nora Velt sur Unison", "Nora Velt")
        check("mets-moi Vitres baissées", "Vitres baissées")
        check("Mets moi ma playlist vacances.", "ma playlist vacances")
        check("Écoute Plein sud", "Plein sud")
        check("play Start Me Up on Unison", "Start Me Up")
        check("listen to Marée basse", "Marée basse")
        check("Moi Lolita", "Moi Lolita")
        check("À l'unisson", "À l'unisson")
        check("Unison", "Unison")
        check("mets de la musique", "")
        check("play some music", "")
        check("", "")
    }
}
