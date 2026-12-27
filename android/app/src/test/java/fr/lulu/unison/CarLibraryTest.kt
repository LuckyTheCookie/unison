package fr.lulu.unison

import fr.lulu.unison.auto.CarLibrary
import fr.lulu.unison.auto.CarSource
import fr.lulu.unison.auto.CoverProvider
import fr.lulu.unison.auto.page
import fr.lulu.unison.library.PlaylistSummary
import fr.lulu.unison.library.SmartPlaylist
import fr.lulu.unison.model.Member
import fr.lulu.unison.model.PlayAnchor
import fr.lulu.unison.model.QueueItem
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.model.Track
import fr.lulu.unison.playback.Launch
import fr.lulu.unison.playback.ListLauncher
import fr.lulu.unison.session.Cmd
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CarLibraryTest {
    private fun track(id: String) = Track(id, "Titre $id", "Artiste", cover = "https://x/$id")

    private class Memory(
        var favorites: List<Track> = emptyList(),
        val lists: Map<Long, List<Track>> = emptyMap(),
        val recent: List<Track> = emptyList(),
        val downloaded: List<Track> = emptyList(),
        val smart: Map<SmartPlaylist, List<Track>> = emptyMap(),
        var online: Boolean = true,
    ) : CarSource {
        override suspend fun favorites() = favorites
        override suspend fun playlists() = lists.map { (pid, t) -> PlaylistSummary(pid, "Liste $pid", t.size, t.firstOrNull()?.cover) }
        override suspend fun playlistTracks(pid: Long) = lists[pid].orEmpty()
        override suspend fun recent() = recent
        override suspend fun downloads() = downloaded
        override suspend fun smart() = smart
        var mixed: List<Track> = emptyList()
        var homeMixes: List<fr.lulu.unison.library.HomeMix> = emptyList()
        override suspend fun mix() = mixed
        override suspend fun homeMixes() = homeMixes
        override suspend fun entries() = emptyList<fr.lulu.unison.library.LibraryEntry>()
        override fun playable(track: Track) = online || downloaded.any { it.id == track.id }
    }

    @Before fun french() = FileTexts.french()

    @Test fun fourTabsWithoutTouchingTheLibrary() {
        assertEquals(listOf("Accueil", "Favoris", "Playlists", "Hors ligne"), CarLibrary(Memory()).tabs().map { it.title })
    }

    /** La voiture montre 100 lignes, mais la suite de la liste joue quand même. */
    @Test fun aLongListIsShownInPartAndLaunchedWhole() = runBlocking {
        val all = (1..250).map { track("t$it") }
        val library = CarLibrary(Memory(favorites = all, lists = mapOf(7L to all)))
        val rows = library.children(CarLibrary.FAVORITES)!!
        assertEquals(CarLibrary.MAX_ROWS, rows.size)
        // Les favoris commencent par la lecture aléatoire, qui prend toute la liste.
        assertEquals(listOf("Lecture aléatoire", "Titre t1"), rows.take(2).map { it.title })
        assertEquals(rows[0], library.item(rows[0].id))
        val mixed = library.launch(rows[0].id)!!
        assertTrue(mixed.whole && mixed.shuffle && mixed.tracks.size == 250)
        val launch = library.launch(rows[5].id)!!
        assertEquals(4, launch.index)
        assertEquals(250, launch.tracks.size)
        assertEquals("fav", launch.from?.key)

        val playlist = library.children(CarLibrary.PLAYLIST + 7)!!
        assertEquals(CarLibrary.MAX_ROWS, playlist.size)
        assertEquals(listOf("Tout lire", "Lecture aléatoire", "Titre t1"), playlist.take(3).map { it.title })
        val whole = library.launch(playlist[0].id)!!
        assertTrue(whole.whole && !whole.shuffle && whole.tracks.size == 250)
        assertEquals("p:7", whole.from?.key)
        assertTrue(library.launch(playlist[1].id)!!.shuffle)
    }

    @Test fun sixShortcutsThatAllPlay() = runBlocking {
        val lists = (1L..8L).associateWith { listOf(track("p$it")) }
        val library = CarLibrary(Memory(listOf(track("f")), lists, downloaded = listOf(track("d")), smart = mapOf(SmartPlaylist.entries[0] to listOf(track("s")))).apply { mixed = listOf(track("m")) })
        val rows = library.shortcuts()
        assertEquals(listOf("Ton mix", "Favoris", "Liste 1", "Liste 2", "Liste 3", "Hors ligne"), rows.map { it.title })
        assertTrue(rows.all { library.launch(it.id)?.whole == true })
        // Peu de playlists : les sélections toutes faites complètent.
        val few = CarLibrary(Memory(listOf(track("f")), smart = mapOf(SmartPlaylist.entries[0] to listOf(track("s")))))
        assertEquals(3, few.shortcuts().size)
        assertEquals("s", few.launch(few.shortcuts()[2].id)!!.tracks.single().id)
        assertTrue(CarLibrary(Memory()).shortcuts().isEmpty())
    }

    /** Les mixes de l'accueil se lancent depuis la voiture, sans ouvrir l'app. */
    @Test fun mixesComeFirstOnTheHomeTab() = runBlocking {
        val source = Memory(favorites = listOf(track("f")), downloaded = listOf(track("d"))).apply {
            mixed = listOf(track("m1"), track("m2"))
            homeMixes = listOf(fr.lulu.unison.library.HomeMix("near:x", "Proche de X", "X, Y", listOf(track("n"), track("d"))), fr.lulu.unison.library.HomeMix("near:z", "Proche de Z", "Z", listOf(track("z"))))
        }
        val library = CarLibrary(source)
        val rows = library.children(CarLibrary.HOME)!!
        assertEquals(listOf("Ton mix", "Proche de X", "Proche de Z"), rows.take(3).map { it.title })
        val mix = library.launch(rows[0].id)!!
        assertTrue(mix.whole && mix.tracks.size == 2)
        assertEquals("Proche de X", library.launch(rows[1].id)!!.from?.title)
        assertEquals(rows[1], library.item(rows[1].id))
        // Sans réseau, il ne reste que ce qui peut se lire.
        source.online = false
        assertEquals(listOf("Proche de X"), library.children(CarLibrary.HOME)!!.map { it.title })
        assertEquals(listOf("d"), library.launch(rows[1].id)!!.tracks.map { it.id })
    }

    @Test fun aRowStaysRightWhenTheListChanges() = runBlocking {
        // Un identifiant de source peut contenir tous les caractères, « / » compris.
        val odd = track("src:https://a.b/c::d/1")
        val source = Memory(favorites = listOf(track("a"), odd, track("b"), odd))
        val library = CarLibrary(source)
        val rows = library.children(CarLibrary.FAVORITES)!!.drop(1)
        assertEquals(3, library.launch(rows[3].id)!!.index)
        source.favorites = listOf(track("new"), track("a"), odd, track("b"))
        assertEquals(2, library.launch(rows[1].id)!!.index)
        source.favorites = listOf(track("a"))
        assertNull(library.launch(rows[1].id))
        assertNull(library.launch("n'importe quoi"))
        assertNull(library.children("n'importe quoi"))
        assertEquals("Titre a", library.item(rows[0].id)?.title)
    }

    @Test fun offlineOnlyWhatCanPlayRemains() = runBlocking {
        val (a, b, c) = listOf("a", "b", "c").map(::track)
        val source = Memory(
            favorites = listOf(a, b, c), lists = mapOf(1L to listOf(a, b), 2L to listOf(c)), recent = listOf(c, b),
            downloaded = listOf(b), smart = mapOf(SmartPlaylist.Month to listOf(a, c), SmartPlaylist.Night to listOf(a, b)),
        )
        val library = CarLibrary(source)
        assertEquals(2, library.children(CarLibrary.PLAYLISTS)!!.size)
        source.online = false
        assertEquals(listOf("Lecture aléatoire", "Titre b"), library.children(CarLibrary.FAVORITES)!!.map { it.title })
        assertEquals(listOf("Liste 1" to "1 titre"), library.children(CarLibrary.PLAYLISTS)!!.map { it.title to it.subtitle })
        assertEquals(listOf("mix", "smart:night", "track/recent/0/b"), library.children(CarLibrary.HOME)!!.map { it.id })
        assertEquals(listOf(b), library.launch("smart:night")!!.tracks)
        assertNull(library.launch("smart:month"))
    }

    @Test fun aloneATrackReplacesTogetherItJoinsTheQueue() {
        val tracks = listOf(track("a"), track("b"))
        val me = Member("me", "Moi", 0, isHost = true)
        // Invitation ouverte que personne n'a rejointe : on est encore seul.
        val alone = SessionSnapshot(sessionId = "s", members = listOf(me), anchor = PlayAnchor(QueueItem("u", track("x"), "me")))
        val shared = alone.copy(members = listOf(me, Member("lea", "Léa", 1)))
        val tap = Launch(tracks, 1)
        assertEquals(Cmd.PlayTracks(tracks, 1), ListLauncher.command(alone, tap))
        assertEquals(Cmd.AddTrack(tracks[1]), ListLauncher.command(shared, tap))
        assertEquals(Cmd.PlayTracks(tracks, 1), ListLauncher.command(shared.copy(anchor = PlayAnchor()), tap))
        assertEquals(Cmd.PlayTracks(tracks, 0, shuffle = true), ListLauncher.command(shared, Launch(tracks, whole = true, shuffle = true)))
        assertNull(ListLauncher.command(alone, Launch(emptyList(), whole = true)))
    }

    @Test fun pages() {
        val l = (0..9).toList()
        assertEquals(l, l.page(0, Int.MAX_VALUE))
        assertEquals(listOf(8, 9), l.page(2, 4))
        assertEquals(emptyList<Int>(), l.page(3, 4))
        assertEquals(emptyList<Int>(), l.page(2, Int.MAX_VALUE))
    }

    @Test fun coverKeysHideTheAddress() {
        val key = CoverProvider.keyOf("https://lh3.googleusercontent.com/a")
        assertTrue(Regex("[0-9a-f]{32}").matches(key))
        assertFalse(key == CoverProvider.keyOf("https://lh3.googleusercontent.com/b"))
    }
}
