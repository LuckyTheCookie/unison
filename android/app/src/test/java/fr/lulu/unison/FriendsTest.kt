package fr.lulu.unison

import fr.lulu.unison.account.Account
import fr.lulu.unison.friends.Friends
import fr.lulu.unison.friends.FriendsMe
import fr.lulu.unison.friends.Genres
import fr.lulu.unison.friends.Reactions
import fr.lulu.unison.friends.Taste
import fr.lulu.unison.friends.TasteCard
import fr.lulu.unison.model.Track
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Collections

class FriendsTest {
    init { FileTexts.french() }

    @get:Rule val tmp = TemporaryFolder()

    private val code = "ab".repeat(32)
    private fun song(artist: String, n: Int) = Track("$artist-$n", "Titre $n de $artist", artist, "Album", "https://i.ytimg.com/vi/$n/hq.jpg", 200_000)
    private fun taste(vararg artists: String) = TasteCard.build(TasteCard.Source(favorites = artists.flatMap { a -> (1..6).map { song(a, it) } }), 0)

    private inner class Phone(name: String, rest: String, user: String?, token: String, var taste: Taste, auth: String = "http://127.0.0.1:1") {
        val account = File(tmp.root, "$name-account.json").apply {
            if (user != null) writeText("""{"userId":"$user","email":"a@b.fr","accessToken":"$token","refreshToken":"r","expiresAt":99999999999999}""")
        }
        val state = File(tmp.root, "$name-friends.json")
        val reactions = Reactions(File(tmp.root, "$name-reactions.json"))
        val friends = Friends(
            state, Account(account, OkHttpClient(), auth, "k"), OkHttpClient(),
            object : FriendsMe {
                override suspend fun name() = name
                override suspend fun color() = -123
                override suspend fun taste() = this@Phone.taste
            }, reactions, rest, "k",
        )
    }

    private class Server(private val answers: (RecordedRequest) -> MockResponse) : Dispatcher() {
        val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())
        override fun dispatch(request: RecordedRequest): MockResponse {
            asked += "${request.method} ${request.url.encodedPath}"
            return answers(request)
        }
    }

    @Test fun withoutAnAccountTheCodeWaitsOnThePhone() = runBlocking {
        val phone = Phone("Sam", "http://127.0.0.1:1", null, "", taste("A"))
        phone.friends.add(code, "Léa", 4)
        assertEquals("Léa", phone.friends.state.value.pending.single().name)
        // Et survit à la fermeture de l'app.
        assertTrue(code in phone.state.readText())
        phone.friends.signedOut()
        assertEquals(1, phone.friends.state.value.pending.size)
    }

    @Test fun nothingAboutTastesIsSentWithoutAFriend() = runBlocking {
        MockWebServer().use { web ->
            val server = Server { MockResponse(body = "[]") }
            web.dispatcher = server
            web.start()
            val phone = Phone("Sam", web.url("/").toString().trimEnd('/'), "u", "t", taste("A"))
            assertTrue(phone.friends.sync())
            assertEquals(listOf("GET /friendships"), server.asked)
        }
    }

    @Test fun anExpiredCodeIsForgottenAndAFailureKeepsIt() = runBlocking {
        MockWebServer().use { web ->
            var refuse = false
            web.dispatcher = Server { r ->
                if ("friend_join" !in r.url.encodedPath) MockResponse(body = "[]")
                else if (refuse) MockResponse(code = 400, body = """{"code":"22023","message":"invalid code"}""") else MockResponse(code = 503)
            }
            web.start()
            val phone = Phone("Sam", web.url("/").toString().trimEnd('/'), "u", "t", taste("A"))
            phone.friends.add(code, "Léa", 4)
            assertEquals(1, phone.friends.state.value.pending.size)
            assertNotNull(phone.friends.ui.value.error)
            refuse = true
            assertTrue(phone.friends.sync())
            assertTrue(phone.friends.state.value.pending.isEmpty())
        }
    }

    @Test fun genresAreAskedOnceAndMustMatchTheName() = runBlocking {
        MockWebServer().use { web ->
            val server = Server { r ->
                val name = r.url.queryParameter("term")
                if (name == "Jul") MockResponse(body = """{"results":[{"artistName":"Jul$","primaryGenreName":"Pop"},{"artistName":"JUL","primaryGenreName":"Hip-Hop/Rap"}]}""")
                else MockResponse(body = """{"results":[{"artistName":"Un autre","primaryGenreName":"Rock"}]}""")
            }
            web.dispatcher = server
            web.start()
            val file = File(tmp.root, "genres.json")
            fun genres() = Genres(file, OkHttpClient(), web.url("/search").toString(), spacingMs = 0)
            assertTrue(genres().learn(listOf("Jul", "Inconnu")))
            assertEquals("Hip-Hop/Rap", genres().of("jul"))
            assertNull(genres().of("inconnu"))
            assertFalse(genres().learn(listOf("Jul", "Inconnu")))
            assertEquals(2, server.asked.size)
        }
    }

    /**
     * Deux comptes face à un vrai PostgREST chargé avec les migrations. Sauté sans `FRIENDS_TEST_REST` (son adresse) et
     * `FRIENDS_TEST_USERS` (« identifiant=jeton,identifiant=jeton », deux comptes neufs).
     */
    @Test fun twoAccountsBecomeFriendsAndShareTheSameMix() = runBlocking {
        val rest = System.getenv("FRIENDS_TEST_REST")
        val users = System.getenv("FRIENDS_TEST_USERS")?.split(',')?.map { it.substringBefore('=') to it.substringAfter('=') }
        assumeTrue(rest != null && users != null)
        val sam = Phone("Sam", rest!!, users!![0].first, users[0].second, taste("A", "B", "C", "D", "E", "F", "G"))
        val lea = Phone("Léa", rest, users[1].first, users[1].second, taste("A", "R", "S", "T", "U", "V", "W"))
        suspend fun Phone.ok() = assertTrue(friends.ui.value.error, friends.sync())

        sam.friends.add(code, "Léa", 1)
        assertTrue(sam.friends.state.value.pending.single().sent)
        assertFalse(sam.friends.poll(code))
        lea.friends.add(code, "Sam", 2)
        assertEquals(users[0].first, lea.friends.joined(code))
        assertTrue(sam.friends.poll(code))
        lea.ok()

        val leaSeen = sam.friends.state.value.friends.single()
        val samSeen = lea.friends.state.value.friends.single()
        assertEquals("Léa", leaSeen.name)
        assertEquals(-123, leaSeen.color)
        assertEquals(lea.taste, leaSeen.card!!.taste)
        val mix = sam.friends.mix(leaSeen)
        assertEquals(40, mix.size)
        assertEquals(mix, lea.friends.mix(samSeen))
        assertEquals(emptyList<Track>(), sam.friends.commonFavorites(leaSeen.id))

        // Une réaction part le jour même, sans changer le mix du jour, même le jour de la rencontre.
        sam.reactions.like(mix.first().track, true)
        sam.taste = sam.taste.copy(likes = sam.reactions.state.value.likedKeys.toList())
        sam.ok(); lea.ok()
        assertEquals(sam.taste.likes, lea.friends.state.value.friends.single().card!!.taste!!.likes)

        assertEquals(mix, sam.friends.mix(sam.friends.state.value.friends.single()))
        assertEquals(mix, lea.friends.mix(lea.friends.state.value.friends.single()))

        // Partage coupé : les goûts disparaissent, le nom reste.
        sam.friends.setSharing(false)
        assertNull(sam.friends.state.value.mine!!.taste)
        lea.ok()
        assertNull(lea.friends.state.value.friends.single().card!!.taste)
        assertEquals("Sam", lea.friends.state.value.friends.single().name)
        assertTrue(lea.friends.mix(lea.friends.state.value.friends.single()).isEmpty())
        sam.friends.setSharing(true)
        assertNotNull(sam.friends.state.value.mine!!.taste)

        // Retirer un ami coupe des deux côtés, et les fiches quittent le serveur.
        assertTrue(lea.friends.remove(users[0].first))
        assertNull(lea.friends.state.value.mine)
        sam.ok()
        assertTrue(sam.friends.state.value.friends.isEmpty())
        assertNull(sam.friends.state.value.mine)
    }
}
