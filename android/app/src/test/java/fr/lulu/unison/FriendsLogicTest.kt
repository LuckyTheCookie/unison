package fr.lulu.unison

import fr.lulu.unison.friends.Affinity
import fr.lulu.unison.friends.DuoMix
import fr.lulu.unison.friends.Reactions
import fr.lulu.unison.friends.SongPrints
import fr.lulu.unison.friends.Taste
import fr.lulu.unison.friends.TasteArtist
import fr.lulu.unison.friends.TasteCard
import fr.lulu.unison.friends.TasteGenre
import fr.lulu.unison.friends.knownSongs
import fr.lulu.unison.library.Play
import fr.lulu.unison.library.Recommend
import fr.lulu.unison.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

private const val DAY = 86_400_000L
private const val NOW = 1_800_000_000_000L

private fun song(artist: String, n: Int, id: String = "$artist-$n".replace(' ', '_')) =
    Track(id, "Titre $n de $artist", artist, "Album", "https://i.ytimg.com/vi/$id/hq.jpg", 200_000)

private fun taste(vararg artists: String, songs: Int = 6) =
    TasteCard.build(TasteCard.Source(favorites = artists.flatMap { a -> (1..songs).map { song(a, it) } }), NOW)

class TasteCardTest {
    @Test fun recentListeningWeighsMore() {
        val old = (1..20).map { Play(song("Vieux", it % 4), NOW - 300 * DAY) }
        val fresh = (1..12).map { Play(song("Neuf", it % 4), NOW - 2 * DAY) }
        assertEquals("Neuf", TasteCard.build(TasteCard.Source(old + fresh), NOW).artists.first().name)
    }

    @Test fun nothingHiddenLeaves() {
        val source = TasteCard.Source(
            favorites = listOf(
                song("Caché", 1), song("Visible", 1), song("Visible", 2, "masque"),
                Track("local:abc", "Mon fichier", "Moi", "", "", 1), Track("src:x::1", "Source", "Visible", "", "", 1),
            ),
            hidden = setOf("masque"), hiddenArtists = setOf(Recommend.artistKey("Caché")),
        )
        val card = TasteCard.build(source, NOW)
        assertEquals(listOf("Visible"), card.artists.map { it.name })
        assertEquals(listOf("Visible-1"), card.tracks.map { it.id })
        val text = card.toJson().toString()
        for (secret in listOf("Caché", "masque", "local:", "src:", "Mon fichier")) assertFalse(secret, secret in text)
    }

    @Test fun aHugeLibraryStillFitsOnTheServer() {
        val long = "é".repeat(200)
        val tracks = (1..400).map { Track("id$it", "$it $long", "Artiste ${it % 60} $long", long, "https://lh3.googleusercontent.com/" + "x".repeat(250), 1) }
        val likes = tracks.take(60).map { Reactions.Liked(it) }
        val no = (1..100).map { Reactions.Excluded("$it$long".take(120), "x") }
        val card = TasteCard.build(TasteCard.Source(favorites = tracks, reactions = Reactions.State(likes, no)), NOW)
        assertTrue("${TasteCard.size(card)}", TasteCard.size(card) <= 40_000)
        assertTrue(card.artists.size <= 30)
    }

    @Test fun theCardSurvivesTheTripAndBadOnesAreIgnored() {
        val card = taste("A", "B")
        assertEquals(card, Taste.parse(card.toJson()))
        assertNull(Taste.parse(kotlinx.serialization.json.JsonObject(mapOf("artists" to kotlinx.serialization.json.JsonPrimitive("x")))))
    }

    @Test fun aFriendCannotSlipInAnAddressOfTheirOwn() {
        val card = taste("A")
        val trap = card.copy(tracks = listOf(card.tracks[0].copy(cover = "https://piege.example/x.png"), card.tracks[1].copy(id = "src:x::1"), card.tracks[2]))
        assertEquals(listOf("", card.tracks[2].cover), Taste.parse(trap.toJson())!!.tracks.map { it.cover })
    }

    @Test fun aLikeLiftsItsArtistAndANoRemovesIt() {
        val base = TasteCard.Source(favorites = (1..3).map { song("A", it) } + (1..2).map { song("B", it) })
        assertEquals("A", TasteCard.build(base, NOW).artists.first().name)
        val liked = Reactions.State().like(song("B", 1), true)
        assertEquals("B", TasteCard.build(TasteCard.Source(favorites = base.favorites, reactions = liked), NOW).artists.first().name)
        val without = Reactions.State().exclude(Reactions.artistKey("a"), "A", true)
        assertEquals(listOf("B"), TasteCard.build(TasteCard.Source(favorites = base.favorites, reactions = without), NOW).artists.map { it.name })
    }
}

class AffinityTest {
    @Test fun identicalAndOppositeTastesReachTheBounds() {
        val a = taste("A", "B", "C").copy(genres = listOf(TasteGenre("Rock", 1000)))
        val keys = a.tracks.map { it.title }
        assertEquals(100, Affinity.of(a, a, SongPrints.of(keys, "c"), SongPrints.of(keys, "c")).percent)
        val z = taste("X", "Y").copy(genres = listOf(TasteGenre("Rap", 1000)))
        val none = Affinity.of(a, z, SongPrints.of(keys, "c"), SongPrints.of(listOf("autre"), "c"))
        assertEquals(0, none.percent)
        assertEquals(Affinity.Headline.Discover, none.headline)
    }

    @Test fun bothPhonesGetTheSameResult() {
        repeat(200) { seed ->
            val r = java.util.Random(seed.toLong())
            fun one() = Taste(
                artists = (0 until 1 + r.nextInt(30)).map { TasteArtist("artiste ${r.nextInt(40)}", 1 + r.nextInt(1000)) }.distinctBy { it.key },
                genres = (0 until r.nextInt(8)).map { TasteGenre("g${r.nextInt(12)}", 1 + r.nextInt(1000)) }.distinctBy { it.name },
            )
            val a = one(); val b = one()
            val pa = SongPrints.of((0..r.nextInt(50)).map { "t${r.nextInt(80)}" }, "code"); val pb = SongPrints.of((0..r.nextInt(50)).map { "t${r.nextInt(80)}" }, "code")
            val here = Affinity.of(a, b, pa, pb)
            assertEquals(here, Affinity.of(b, a, pb, pa))
            assertTrue(here.percent!! in 0..100)
        }
    }

    @Test fun theSentenceFollowsWhatIsShared() {
        val fans = Affinity.of(taste("System of a Down", "X"), taste("System Of A Down", "Y"))
        assertEquals("System Of A Down", (fans.headline as Affinity.Headline.Fans).artist)
        val rock = listOf(TasteGenre("Hard Rock", 1000))
        assertEquals(Affinity.Headline.Genre("Hard Rock"), Affinity.of(taste("X").copy(genres = rock), taste("Y").copy(genres = rock)).headline)
        assertNull(Affinity.of(Taste(), taste("Y")).percent)
    }

    @Test fun moreInCommonMeansAHigherScore() {
        val me = taste("A", "B", "C", "D", "E", "F")
        val scores = listOf(taste("U", "V", "W", "X", "Y", "Z"), taste("A", "V", "W", "X", "Y", "Z"), taste("A", "B", "C", "X", "Y", "Z"), me).map { Affinity.of(me, it).percent!! }
        assertEquals(scores.sorted(), scores)
        assertEquals(4, scores.distinct().size)
    }

    @Test fun printsOnlyCompareWithinOneTap() {
        val songs = (1..500).map { "chanson $it|artiste" }
        val sent = SongPrints.decode(SongPrints.of(songs, "un").encode())
        assertEquals(250, SongPrints.of(songs.take(250), "un").common(sent))
        assertEquals(0, SongPrints.of(songs, "deux").common(sent))
        assertEquals(0, SongPrints.decode("pas du base64 !").size)
    }
}

class DuoMixTest {
    private val day = LocalDate.of(2027, 1, 5)
    private val lea = DuoMix.Member("bbb", taste("A", "B", "C", "D", "E", "F", "G", "H", "I", "J"))
    private val sam = DuoMix.Member("aaa", taste("A", "K", "L", "M", "N", "O", "P", "Q", "R", "S"))

    @Test fun bothSidesComposeTheSameMix() {
        val mix = DuoMix.of(listOf(lea, sam), day)
        assertEquals(mix, DuoMix.of(listOf(sam, lea), day))
        assertEquals(DuoMix.SIZE, mix.size)
        assertEquals(mix.size, mix.distinctBy { it.track.id }.size)
    }

    @Test fun itChangesEveryDayAndIsShared() {
        val mix = DuoMix.of(listOf(lea, sam), day)
        assertNotEquals(mix.map { it.track.id }, DuoMix.of(listOf(lea, sam), day.plusDays(1)).map { it.track.id })
        val fromLea = mix.count { "bbb" in it.from }
        assertTrue("$fromLea", fromLea in 15..28)
        assertTrue(mix.groupBy { it.track.artist }.values.all { it.size <= 3 })
        assertTrue(mix.zipWithNext().none { (a, b) -> a.track.artist == b.track.artist })
    }

    @Test fun whatEitherRefusesIsLeftOut() {
        val no = sam.copy(taste = sam.taste.copy(excluded = listOf(Reactions.artistKey("a"), Reactions.trackKey(song("B", 1)))))
        val ids = DuoMix.of(listOf(lea, no), day).map { it.track.id }
        assertTrue(ids.none { it.startsWith("A-") || it == "B-1" })
    }

    @Test fun worksWithThreeAndNeedsTwo() {
        val third = DuoMix.Member("ccc", taste("T", "U", "V", "W", "X"))
        val mix = DuoMix.of(listOf(lea, sam, third), day)
        assertEquals(DuoMix.SIZE, mix.size)
        assertTrue(mix.count { "ccc" in it.from } >= 8)
        assertTrue(DuoMix.of(listOf(lea), day).isEmpty())
        assertTrue(DuoMix.of(listOf(lea, sam.copy(taste = Taste())), day).isEmpty())
    }

    @Test fun discoveriesAreReallyNew() {
        val known = knownSongs(listOf(song("A", 1, "autre-version")))
        val found = DuoMix.discoveries(lea.taste, sam.taste, known)
        assertTrue(found.none { it.id == "A-1" })
        assertEquals("A", found.first().artist)
    }
}

class ReactionsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun likingAndRefusingExcludeEachOtherAndCanBeUndone() {
        val t = song("A", 1)
        val liked = Reactions.State().like(t, true)
        val refused = liked.exclude(Reactions.trackKey(t), t.title, true)
        assertTrue(refused.likes.isEmpty())
        assertEquals(1, refused.excluded.size)
        assertEquals(liked, refused.like(t, true))
        assertEquals(Reactions.State(), liked.like(t, false))
    }

    @Test fun theOldestGoFirst() {
        var s = Reactions.State()
        for (i in 1..70) s = s.like(song("A", i), true)
        for (i in 1..120) s = s.exclude("k$i", "k$i", true)
        assertEquals(Reactions.MAX_LIKES, s.likes.size)
        assertEquals("A-70", s.likes.last().track.id)
        assertEquals(Reactions.MAX_EXCLUDED, s.excluded.size)
    }

    @Test fun aNewPhoneTakesBackTheOnesOfTheAccount() {
        val file = File(tmp.root, "r.json")
        val t = song("A", 1)
        val card = TasteCard.build(TasteCard.Source(reactions = Reactions.State().like(t, true).exclude("@b", "B", true)), NOW)
        Reactions(file).adopt(card)
        val back = Reactions(file)
        assertEquals(setOf(Reactions.trackKey(t)), back.state.value.likedKeys)
        assertEquals(setOf("@b"), back.state.value.excludedKeys)
        back.like(t, false)
        back.adopt(card)
        assertTrue(back.state.value.likes.isEmpty())
    }
}
