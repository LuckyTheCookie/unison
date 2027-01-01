package fr.lulu.unison

import fr.lulu.unison.tap.Covers
import fr.lulu.unison.tap.Shock
import fr.lulu.unison.tap.ShockDetector
import fr.lulu.unison.tap.SimulatedAir
import fr.lulu.unison.tap.SimulatedFriend
import fr.lulu.unison.tap.TapKeys
import fr.lulu.unison.tap.TapMatcher
import fr.lulu.unison.tap.TapMe
import fr.lulu.unison.tap.TapMessage
import fr.lulu.unison.tap.TapPerson
import fr.lulu.unison.tap.TapSession
import fr.lulu.unison.tap.TapState
import fr.lulu.unison.tap.TapTuning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class ShockDetectorTest {
    /** Trois secondes à 200 mesures par seconde ; [motion] donne l'accélération ajoutée à la pesanteur. */
    private fun shocks(gravity: Triple<Float, Float, Float> = Triple(0f, 7f, 7f), motion: (Double) -> Triple<Double, Double, Double>): List<Shock> {
        val d = ShockDetector()
        return (0 until 600).mapNotNull { i ->
            val t = i / 200.0
            val (x, y, z) = motion(t)
            d.feed((t * 1e9).toLong(), gravity.first + x.toFloat(), gravity.second + y.toFloat(), gravity.third + z.toFloat())
        }
    }
    /** Un choc de quelques millisecondes, qui rebondit. */
    private fun bump(t: Double, at: Double, force: Double) = if (t < at) 0.0 else force * exp(-(t - at) / 0.012) * sin(2 * PI * 45 * (t - at) + PI / 2)

    @Test fun aSmallTapOnTheTopIsFeltOnce() {
        val found = shocks { t -> Triple(0.0, -bump(t, 1.0, 8.0), bump(t, 1.0, 1.5)) }
        assertEquals(1, found.size)
        assertTrue("${found[0].at}", found[0].at in 1000..1015)
    }

    @Test fun walkingIsNotATap() = assertEquals(emptyList<Shock>(), shocks { t -> Triple(sin(2 * PI * t), 4 * sin(2 * PI * 2 * t), 2 * sin(2 * PI * 4 * t)) })

    @Test fun layingThePhoneFlatIsNotATap() =
        assertEquals(emptyList<Shock>(), shocks(Triple(0f, 0f, 9.8f)) { t -> Triple(bump(t, 1.0, 1.0), bump(t, 1.0, 3.0), bump(t, 1.0, 15.0)) })

    @Test fun twoTapsAreTwoShocks() = assertEquals(2, shocks { t -> Triple(0.0, bump(t, 1.0, 8.0) + bump(t, 2.0, 8.0), 0.0) }.size)

    /** Un capteur qui reprend après une coupure ne prend pas la pesanteur pour un choc. */
    @Test fun aGapInTheSensorIsNotATap() {
        val d = ShockDetector()
        assertNull(d.feed(0, 0f, 0f, 9.8f))
        assertNull(d.feed(1_000_000_000, 0f, 9.8f, 0f))
        for (i in 1..40) assertNull(d.feed(1_000_000_000L + i * 5_000_000L, 0f, 9.8f, 0f))
    }
}

class TapMatcherTest {
    private fun remote(peer: String, at: Long, rssi: Float = -45f, doubt: Long = 10) = TapMatcher.Remote(peer, at, doubt, rssi)

    @Test fun onlySimultaneousShocksMatch() {
        val m = TapMatcher()
        assertNull(m.mine(Shock(1_000, 5f)))
        assertNull(m.theirs(remote("a", 1_400)))
        assertEquals("a", m.theirs(remote("a", 1_100))!!.peer)
        assertEquals("a", TapMatcher().apply { theirs(remote("a", 900)) }.mine(Shock(1_000, 5f))!!.peer)
    }

    @Test fun theMostSimultaneousWinsThenTheClosest() {
        val m = TapMatcher()
        m.theirs(remote("table", 1_120, rssi = -40f)); m.theirs(remote("friend", 1_005, rssi = -55f))
        assertEquals("friend", m.mine(Shock(1_000, 5f))!!.peer)
        val same = TapMatcher()
        same.theirs(remote("far", 1_004, rssi = -65f)); same.theirs(remote("near", 1_010, rssi = -42f))
        assertEquals("near", same.mine(Shock(1_000, 5f))!!.peer)
    }

    @Test fun someoneWhoLeftNoLongerMatches() {
        val m = TapMatcher()
        m.theirs(remote("a", 1_000)); m.forget("a")
        assertNull(m.mine(Shock(1_000, 5f)))
    }
}

class TapCryptoTest {
    @Test fun bothSidesAgreeAndReadEachOther() {
        val a = TapKeys(); val b = TapKeys()
        val ca = a.agree(b.public); val cb = b.agree(a.public)
        assertEquals(ca.code, cb.code)
        assertTrue(ca.code.matches(Regex("[0-9a-f]{64}")))
        repeat(3) { i ->
            assertArrayEquals("aller $i".toByteArray(), cb.open(ca.seal("aller $i".toByteArray())))
            assertArrayEquals("retour $i".toByteArray(), ca.open(cb.seal("retour $i".toByteArray())))
        }
        assertNotEquals(ca.code, TapKeys().agree(b.public).code)
    }

    @Test fun replayedReflectedOrChangedMessagesAreRefused() {
        val a = TapKeys(); val b = TapKeys()
        val ca = a.agree(b.public); val cb = b.agree(a.public)
        val first = ca.seal("un".toByteArray())
        assertTrue(runCatching { ca.open(first) }.isFailure)
        cb.open(first)
        assertTrue(runCatching { cb.open(first) }.isFailure)
        val other = TapKeys()
        assertTrue(runCatching { b.agree(other.public).open(first) }.isFailure)
        val changed = a.agree(b.public).seal("deux".toByteArray()).also { it[0] = (it[0] + 1).toByte() }
        assertTrue(runCatching { b.agree(a.public).open(changed) }.isFailure)
        assertTrue(runCatching { a.agree(a.public) }.isFailure)
        assertTrue(runCatching { a.agree(ByteArray(91)) }.isFailure)
    }
}

class TapMessageTest {
    @Test fun messagesSurviveTheTrip() {
        for (m in listOf(TapMessage.Ping(4), TapMessage.Match, TapMessage.Covers(listOf("https://a")), TapMessage.Answer(true), TapMessage.Person(TapPerson("Léa", 3, prints = "xyz"))))
            assertEquals(m, TapMessage.decode(TapMessage.encode(m)))
    }

    @Test fun damagedOrHugeMessagesAreIgnored() {
        assertNull(TapMessage.decode(ByteArray(0)))
        assertNull(TapMessage.decode(ByteArray(50) { 7 }))
        assertNull(TapMessage.decode(TapMessage.encode(TapMessage.Person(TapPerson("x".repeat(TapMessage.MAX_BYTES + 1), 0)))))
    }

    @Test fun onlyCoversFromKnownHostsAreLoaded() {
        assertTrue(Covers.trusted("https://lh3.googleusercontent.com/abc=w544"))
        assertTrue(Covers.trusted("https://i.ytimg.com/vi/x/hq.jpg"))
        for (bad in listOf("http://i.ytimg.com/x", "https://evil.com/ytimg.com", "https://ytimg.com.evil.com/x", "https://ytimg.com@evil.com/x", "https://evilytimg.com/x", "file:///x", ""))
            assertFalse(bad, Covers.trusted(bad))
    }
}

class TapSessionTest {
    /** Un téléphone simulé, avec sa propre horloge, décalée de [skew]. */
    private inner class Phone(air: SimulatedAir, id: String, val name: String, val skew: Long = 0) {
        val shocks = MutableSharedFlow<Shock>(extraBufferCapacity = 8)
        val radio = air.radio(id)
        val now = { System.nanoTime() / 1_000_000 + skew }
        val session = TapSession(radio, shocks, object : TapMe {
            override suspend fun covers() = listOf("https://i.ytimg.com/$name.jpg", "https://evil.com/$name.jpg")
            override suspend fun person(code: String) = TapPerson(name, 1)
        }, now = now)
        fun shake(late: Long = 0) { shocks.tryEmit(Shock(now() + late, 8f)) }
        suspend fun ready() = session.state.first { it is TapState.Near && it.ready && it.covers.isNotEmpty() } as TapState.Near
        suspend fun touched() = session.state.first { it is TapState.Touched && it.person != null } as TapState.Touched
    }

    private fun play(block: suspend CoroutineScope.(SimulatedAir) -> Unit) = runBlocking(Dispatchers.Default) {
        withTimeout(20_000) { block(SimulatedAir()); coroutineContext.cancelChildren() }
    }

    private fun CoroutineScope.meet(air: SimulatedAir, vararg phones: Phone) {
        phones.forEach { launch { it.session.run() } }
        launch { while (true) { air.hear(TapTuning.TOUCHING); delay(50) } }
    }

    private val a = "00".repeat(8); private val b = "11".repeat(8); private val c = "22".repeat(8)

    @Test fun aTapIntroducesTheTwoPhones() = play { air ->
        val alice = Phone(air, a, "Alice"); val bob = Phone(air, b, "Bob", skew = 5_000_000)
        meet(air, alice, bob)
        assertEquals(listOf("https://i.ytimg.com/Bob.jpg"), alice.ready().covers)
        bob.ready(); delay(400)
        alice.shake(); bob.shake(late = 20)
        val seenByAlice = alice.touched(); val seenByBob = bob.touched()
        assertEquals("Bob", seenByAlice.person!!.name)
        assertEquals("Alice", seenByBob.person!!.name)
        assertEquals(seenByAlice.code, seenByBob.code)
        assertNull(seenByBob.theirs)
        alice.session.answer(true); bob.session.answer(false)
        bob.session.state.first { it is TapState.Touched && it.theirs == true }
        alice.session.state.first { it is TapState.Touched && it.theirs == false }
    }

    @Test fun shakingAloneOrTooLateSaysNothing() = play { air ->
        val alice = Phone(air, a, "Alice"); val bob = Phone(air, b, "Bob")
        meet(air, alice, bob)
        alice.ready(); bob.ready(); delay(400)
        assertNotEquals("une couleur chacun", (alice.session.state.value as TapState.Near).rose, (bob.session.state.value as TapState.Near).rose)
        alice.shake(); delay(600); bob.shake(); delay(400)
        assertTrue(alice.session.state.value is TapState.Near)
        assertTrue(bob.session.state.value is TapState.Near)
    }

    @Test fun aThirdPhoneNearbyIsNotPicked() = play { air ->
        val alice = Phone(air, a, "Alice"); val bob = Phone(air, b, "Bob"); val cleo = Phone(air, c, "Cléo")
        meet(air, alice, bob, cleo)
        alice.ready(); bob.ready(); cleo.ready(); delay(1_500)
        bob.shake(); cleo.shake(late = 5)
        assertEquals("Cléo", bob.touched().person!!.name)
        assertEquals("Bob", cleo.touched().person!!.name)
        assertFalse(alice.session.state.value is TapState.Touched)
    }

    /** Trop loin : on se voit, sans se connecter. */
    @Test fun farPhonesAreLeftAlone() = play { air ->
        val alice = Phone(air, a, "Alice"); val bob = Phone(air, b, "Bob")
        listOf(alice, bob).forEach { launch { it.session.run() } }
        repeat(20) { air.hear(-85); delay(50) }
        assertEquals(TapState.Searching, alice.session.state.value)
        assertTrue(alice.session.trace.value.linked.isEmpty() && alice.session.trace.value.peers.size == 1)
    }

    @Test fun theSimulatedFriendTapsAndAccepts() = play { _ ->
        val now = { System.nanoTime() / 1_000_000 }
        val friend = SimulatedFriend({ TapPerson("Léa", 4) }, listOf("https://i.ytimg.com/x.jpg"), now, pace = 0.1f)
        val session = TapSession(friend.radio, friend.shocks, object : TapMe {
            override suspend fun covers() = emptyList<String>()
            override suspend fun person(code: String) = TapPerson("Moi", 1)
        }, now = now)
        launch { session.run() }
        friend.start(this)
        assertEquals("Léa", (session.state.first { it is TapState.Touched && it.person != null } as TapState.Touched).person!!.name)
        session.state.first { it is TapState.Touched && it.theirs == true }
    }
}
