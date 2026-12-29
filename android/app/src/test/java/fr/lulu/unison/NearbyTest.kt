package fr.lulu.unison

import fr.lulu.unison.model.JoinInfo
import fr.lulu.unison.model.Member
import fr.lulu.unison.model.TransportKind
import fr.lulu.unison.net.NearbyName
import fr.lulu.unison.net.NearbyPerson
import fr.lulu.unison.net.TransportException
import fr.lulu.unison.session.ClientSession
import fr.lulu.unison.session.GuestKey
import fr.lulu.unison.session.HostSession
import fr.lulu.unison.session.JoinRequest
import fr.lulu.unison.session.JoinRequests
import fr.lulu.unison.session.TrustedGuests
import java.security.KeyPairGenerator
import java.util.Base64
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class NearbyTest {
    private class Memory : TrustedGuests {
        val prints = mutableSetOf<String>()
        override suspend fun knows(print: String) = print in prints
        override suspend fun trust(print: String) { prints += print }
    }

    @org.junit.Before fun english() = FileTexts.english()

    private val sam = Member("sam", "Sam", 2)
    private val key = guestKey()
    private fun guestKey() = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        .let { GuestKey(Base64.getEncoder().encodeToString(it.public.encoded), it.private) }
    private val info = JoinInfo("sess", "qr-secret", "Léa", TransportKind.NEARBY)
    private val asking = info.copy(secret = "")

    private suspend fun host(trusted: TrustedGuests, air: Air, info: JoinInfo = this.info) =
        HostSession(Member("lea", "Léa", 1, isHost = true), trusted = trusted).also { it.share(air, info) }

    /** Quelqu'un qui montre la clé publique d'un autre, sans avoir sa clé privée. */
    private fun guestKeyPrivate() = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair().private

    @Test fun announcedNamesStayReadableByOlderVersions() {
        val name = NearbyName.of("Léa | la vraie, avec un très long prénom", "sess", inCar = true)
        // Les anciennes versions cherchent un nom qui finit par « |session ».
        assertTrue(name.endsWith("|sess"))
        assertEquals(NearbyPerson("Léa   la vraie, avec", "sess", true), NearbyName.parse(name))
        assertEquals(false, NearbyName.parse(NearbyName.of("Léa", "sess", false))?.inCar)
        // Elles ne sauraient pas répondre à une demande : on ne les montre pas.
        assertNull(NearbyName.parse("Léa|sess"))
        assertNull(NearbyName.parse("|d|sess"))
        assertNull(NearbyName.parse("Léa|d|"))
    }

    @Test fun theHostLetsSomeoneIn() = runBlocking {
        val trusted = Memory(); val air = Air(); val host = host(trusted, air)
        val joining = async { ClientSession.join(air, asking, sam, key) }
        val request = withTimeout(5_000) { host.requests.list.first { it.isNotEmpty() } }.single()
        assertEquals(JoinRequest("sam", "Sam", 2), request)
        // Tant que l'hôte n'a pas répondu, personne n'est entré.
        assertFalse(host.snapshot.value.shared)
        host.requests.answer("sam", accept = true, always = true)
        val guest = withTimeout(5_000) { joining.await() }
        assertTrue(host.snapshot.value.shared)
        assertTrue(host.requests.list.value.isEmpty())
        // Avec le secret reçu, une coupure de réseau ne redemande rien à l'hôte.
        assertEquals("qr-secret", guest.joinInfo.value?.secret)
        guest.leave()

        // La fois d'après, le même téléphone entre directement ; un autre qui reprend son identifiant, non.
        withTimeout(5_000) { ClientSession.join(air, asking, sam, key) }.leave()
        val fake = async { runCatching { ClientSession.join(air, asking, sam, GuestKey(key.public, guestKeyPrivate())) } }
        withTimeout(5_000) { host.requests.list.first { it.isNotEmpty() } }
        host.requests.answer("sam", accept = false)
        assertTrue(fake.await().isFailure)
        assertEquals(1, trusted.prints.size)
        assertFalse("la clé elle-même n'est pas gardée", key.public in trusted.prints)
        host.close()
    }

    /** Un faux hôte transmet la question du vrai à l'invité : sa réponse ne vaut que pour leur lien à eux. */
    @Test fun aRelayedProofIsWorthless() = runBlocking {
        val trusted = Memory(); trusted.trust(JoinRequests.fingerprint(key.public))
        val air = Air(guestChannel = "lien avec le faux hôte"); val host = host(trusted, air)
        val joining = async { runCatching { ClientSession.join(air, asking, sam, key) } }
        withTimeout(5_000) { host.requests.list.first { it.isNotEmpty() } }
        host.requests.answer("sam", accept = false)
        assertTrue(withTimeout(5_000) { joining.await() }.isFailure)
        host.close()
    }

    @Test fun theHostDeclines() = runBlocking {
        val air = Air(); val host = host(Memory(), air)
        val joining = async { runCatching { ClientSession.join(air, asking, sam, key) } }
        withTimeout(5_000) { host.requests.list.first { it.isNotEmpty() } }
        host.requests.answer("sam", accept = false)
        assertEquals("Request declined", withTimeout(5_000) { joining.await() }.exceptionOrNull()?.message)
        assertFalse(host.snapshot.value.shared)
        // Insister tout de suite ne remet pas la demande à l'écran.
        assertTrue(withTimeout(5_000) { runCatching { ClientSession.join(air, asking, sam, key) } }.isFailure)
        assertTrue(host.requests.list.value.isEmpty())
        // Le QR code, lui, marche toujours.
        withTimeout(5_000) { ClientSession.join(air, info, sam) }.leave()
        host.close()
    }

    @Test fun givingUpRemovesTheRequest() = runBlocking {
        val air = Air(); val host = host(Memory(), air)
        val joining = launch { ClientSession.join(air, asking, sam, key) }
        withTimeout(5_000) { host.requests.list.first { it.isNotEmpty() } }
        joining.cancelAndJoin()
        withTimeout(5_000) { host.requests.list.first { it.isEmpty() } }
        delay(50)
        assertFalse(host.snapshot.value.shared)
        host.close()
    }

    /** Sur un réseau partagé, n'importe quel appareil pourrait demander : il faut le QR code. */
    @Test fun noRequestsOverTheNetwork() = runBlocking {
        val air = Air(); val host = host(Memory(), air, info.copy(transport = TransportKind.LAN, host = "1.2.3.4", port = 1))
        try {
            withTimeout(5_000) { ClientSession.join(air, asking, sam, key) }
            fail("aurait dû être refusé")
        } catch (e: TransportException) {
            assertEquals("Invalid session code", e.message)
        }
        assertTrue(host.requests.list.value.isEmpty())
        host.close()
    }

    @Test fun aLinkWithoutSecretIsNotASession() {
        assertEquals(JoinInfo.Companion.Parsed.Invalid, JoinInfo.inspect(asking.toUri()))
        assertTrue(JoinInfo.inspect(info.toUri()) is JoinInfo.Companion.Parsed.Ok)
    }
}
