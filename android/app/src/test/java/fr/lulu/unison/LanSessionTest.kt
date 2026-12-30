package fr.lulu.unison

import fr.lulu.unison.model.JoinInfo
import fr.lulu.unison.model.Member
import fr.lulu.unison.model.Track
import fr.lulu.unison.model.TransportKind
import fr.lulu.unison.net.LanClient
import fr.lulu.unison.net.LanHost
import fr.lulu.unison.net.TransportException
import fr.lulu.unison.session.ClientSession
import fr.lulu.unison.session.Cmd
import fr.lulu.unison.session.HostSession
import fr.lulu.unison.session.LinkStatus
import fr.lulu.unison.session.Msg
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Hôte + invités réels sur le réseau local (WebSocket), sans téléphone. */
class LanSessionTest {
    init { FileTexts.french() }

    private fun track(id: String, title: String) = Track(id, title, "Artiste", durationMs = 200_000)

    @Test fun soloQueueOpensToGuestsAndCloses() = runBlocking {
        // On écoute d'abord seul : la file existe avant la session.
        val host = HostSession(Member("host", "Hôte", 1, isHost = true))
        host.send(Cmd.AddTrack(track("a", "Premier")))
        assertEquals("a", host.snapshot.value.anchor.item?.track?.id)
        assertEquals(TransportKind.LOCAL, host.snapshot.value.transport)

        val transport = LanHost()
        val (ip, port) = transport.start()
        val info = JoinInfo("sess1234", "s3cret", "Hôte", TransportKind.LAN, ip, port)
        host.share(transport, info)
        assertEquals("a", host.snapshot.value.anchor.item?.track?.id) // la musique continue

        val guest = ClientSession.join(LanClient(), info, Member("g1", "Léa", 2))
        val guest2 = ClientSession.join(LanClient(), info, Member("g2", "Max", 3))
        withTimeout(5_000) { host.snapshot.first { it.members.size == 3 } }
        assertEquals("a", guest.snapshot.value.anchor.item?.track?.id)

        guest2.send(Cmd.AddTrack(track("b", "Deuxième")))
        withTimeout(5_000) { host.snapshot.first { it.queue.size == 1 } }
        host.send(Cmd.AddTrack(track("c", "Troisième")))

        val hostState = withTimeout(5_000) { host.snapshot.first { it.queue.size == 2 } }
        // « Au moins » cette version : l'hôte peut en avoir publié une autre entre-temps (un invité ne voit que la
        // dernière), et l'attente d'une version exacte expirait alors de temps en temps.
        val g1 = withTimeout(5_000) { guest.snapshot.first { it.version >= hostState.version } }
        val g2 = withTimeout(5_000) { guest2.snapshot.first { it.version >= hostState.version } }
        assertEquals(hostState.queue, g1.queue)
        assertEquals(hostState.queue, g2.queue)
        assertEquals(listOf("Max", "Hôte"), g1.queue.map { q -> g1.member(q.addedBy)?.name })

        // Réordonnancement depuis un invité.
        guest2.send(Cmd.Move(hostState.queue[1].uid, 0))
        val moved = withTimeout(5_000) { guest.snapshot.first { it.queue.firstOrNull()?.track?.id == "c" } }
        assertEquals(listOf("c", "b"), moved.queue.map { it.track.id })

        // À plusieurs, un nouveau titre démarre en différé pour laisser à chacun le temps de le charger.
        guest.send(Cmd.Skip)
        val skipped = withTimeout(5_000) { host.snapshot.first { it.anchor.item?.track?.id == "c" } }
        assertTrue(skipped.anchor.hostTimeMs > System.currentTimeMillis() + 500)

        // Horloge synchronisée (même machine : écart quasi nul).
        Thread.sleep(1_500)
        assertTrue(kotlin.math.abs(guest.hostNow() - System.currentTimeMillis()) < 50)

        guest2.leave()
        withTimeout(5_000) { host.snapshot.first { it.members.size == 2 } }

        // L'hôte referme la session : il garde sa file et redevient seul.
        host.unshare()
        val alone = host.snapshot.value
        assertEquals(1, alone.members.size)
        assertEquals(TransportKind.LOCAL, alone.transport)
        assertEquals("c", alone.anchor.item?.track?.id)
        assertNull(host.joinInfo.value)
        guest.leave()
        host.close()
    }

    @Test fun closingTheSessionTellsEveryGuest() = runBlocking {
        val transport = LanHost()
        val (ip, port) = transport.start()
        val info = JoinInfo("sess9999", "s3cret", "Hôte", TransportKind.LAN, ip, port)
        val host = HostSession(Member("host", "Hôte", 1, isHost = true))
        host.share(transport, info)
        val guests = (1..4).map { ClientSession.join(LanClient(), info, Member("g$it", "Invité $it", it)) }
        withTimeout(5_000) { host.snapshot.first { it.members.size == 5 } }
        host.unshare()
        // Le premier changement d'état du lien est la fin annoncée, pas une reconnexion.
        guests.forEach { g ->
            val status = withTimeout(5_000) { g.status.first { it != LinkStatus.Connected } }
            assertTrue("$status", status is LinkStatus.Lost)
        }
        guests.forEach { it.leave() }
        host.close()
    }

    @Test fun aGuestCanPauseWhileTheLinkIsDown() = runBlocking {
        val transport = LanHost()
        val (ip, port) = transport.start()
        val info = JoinInfo("sess7777", "s3cret", "Hôte", TransportKind.LAN, ip, port)
        val host = HostSession(Member("host", "Hôte", 1, isHost = true))
        host.send(Cmd.AddTrack(track("a", "Premier")))
        host.send(Cmd.AddTrack(track("b", "Deuxième")))
        host.share(transport, info)
        val guest = ClientSession.join(LanClient(), info, Member("g1", "Léa", 2))
        withTimeout(5_000) { host.snapshot.first { it.members.size == 2 } }
        transport.stop() // coupure sans adieu
        withTimeout(5_000) { guest.status.first { it is LinkStatus.Reconnecting } }

        val before = guest.snapshot.value
        assertTrue(before.anchor.playing)
        guest.send(Cmd.Pause)
        val paused = guest.snapshot.value
        assertTrue(!paused.anchor.playing)
        assertEquals(before.version, paused.version) // le prochain état de l'hôte reste accepté
        guest.send(Cmd.Skip)
        assertEquals(paused, guest.snapshot.value)
        guest.send(Cmd.Resume)
        assertTrue(guest.snapshot.value.anchor.playing)
        assertEquals(before.version, guest.snapshot.value.version)
        guest.leave()
        host.close()
    }

    /** L'hôte répond non à un invité qui revient : inutile d'insister pendant des minutes. */
    @Test fun aRefusedGuestStopsReconnecting() = runBlocking {
        suspend fun open(secret: String): Triple<HostSession, LanHost, JoinInfo> {
            val transport = LanHost()
            val (ip, port) = transport.start()
            val info = JoinInfo("sess4242", secret, "Hôte", TransportKind.LAN, ip, port)
            return Triple(HostSession(Member("host", "Hôte", 1, isHost = true)).also { it.share(transport, info) }, transport, info)
        }
        val (first, transport, info) = open("avant")
        val (second, _, elsewhere) = open("après")
        var connected = 0
        val guest = ClientSession.join(object : fr.lulu.unison.net.ClientTransport {
            override suspend fun connect(info: JoinInfo, myName: String) = LanClient().connect(if (connected++ == 0) info else elsewhere, myName)
        }, info, Member("g1", "Léa", 2))
        withTimeout(5_000) { first.snapshot.first { it.members.size == 2 } }
        transport.stop() // coupure sans adieu
        withTimeout(6_000) { guest.status.first { it is LinkStatus.Lost } }
        assertEquals(2, connected)
        guest.leave(); first.close(); second.close()
    }

    @Test fun wrongSecretAndOldVersionAreRejected() = runBlocking {
        val transport = LanHost()
        val (ip, port) = transport.start()
        val info = JoinInfo("sess5678", "good", "Hôte", TransportKind.LAN, ip, port)
        val host = HostSession(Member("host", "Hôte", 1, true))
        host.share(transport, info)
        try {
            ClientSession.join(LanClient(), info.copy(secret = "bad"), Member("x", "Intrus", 0))
            fail("aurait dû être refusé")
        } catch (e: TransportException) {
            assertTrue(e.message!!.contains("invalide"))
        }
        // Un téléphone resté en 2.1 (protocole 2) est refusé avec un message clair, sans entrer dans la session.
        val old = LanClient().connect(info, "Ancien")
        old.send(Msg.Hello("old", "Ancien", 0, info.secret, v = 2))
        val reply = withTimeout(5_000) { old.incoming.receive() }
        assertTrue(reply is Msg.Rejected && reply.reason.contains("à jour"))
        old.close()
        // Une app copiée porte l'identifiant de l'hôte : l'accepter effacerait l'hôte de la liste.
        try {
            ClientSession.join(LanClient(), info, Member("host", "Copie", 0))
            fail("aurait dû être refusé")
        } catch (e: TransportException) {
            assertTrue(e.message!!.contains("identifiant"))
        }
        assertTrue(host.snapshot.value.members.single().isHost)
        host.close()
    }
}
