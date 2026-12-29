package fr.lulu.unison

import fr.lulu.unison.model.JoinInfo
import fr.lulu.unison.model.Member
import fr.lulu.unison.model.RepeatMode
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.model.Track
import fr.lulu.unison.model.TransportKind
import fr.lulu.unison.playback.Launch
import fr.lulu.unison.playback.ListLauncher
import fr.lulu.unison.session.ClientSession
import fr.lulu.unison.session.Cmd
import fr.lulu.unison.session.HostSession
import fr.lulu.unison.session.LinkStatus
import fr.lulu.unison.session.Msg
import fr.lulu.unison.session.PassengerSound
import fr.lulu.unison.session.ProtocolJson
import fr.lulu.unison.session.SessionLogic
import fr.lulu.unison.session.addedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** « Tu es dans la voiture de Léa » : ce qu'un passager peut faire, et le son de son téléphone. */
class PassengerTest {
    @Before fun english() = FileTexts.english()

    private fun track(id: String) = Track(id, "T$id", "Artiste", durationMs = 200_000)
    private val lea = Member("lea", "Léa", 1, isHost = true)
    private val sam = Member("sam", "Sam", 2)
    private var n = 0
    private val logic = SessionLogic(newUid = { "u${n++}" })
    private val info = JoinInfo("sess", "secret", "Léa", TransportKind.NEARBY)

    /** En lecture : « a » ; à suivre : « b » de Léa, « c » de Sam. */
    private fun ride(car: Boolean = true): SessionSnapshot {
        var s = SessionSnapshot(members = listOf(lea, sam), car = car)
        s = logic.apply(s, Cmd.PlayTracks(listOf(track("a"), track("b"))), "lea")
        return logic.apply(s, Cmd.AddTrack(track("c")), "sam")
    }

    private fun SessionSnapshot.ids() = queue.map { it.track.id }
    private fun SessionSnapshot.uid(id: String) = queue.first { it.track.id == id }.uid

    @Test fun aPassengerAddsAndSkips() {
        val s = ride()
        assertEquals(listOf("b", "c", "d"), logic.apply(s, Cmd.AddTrack(track("d")), "sam").ids())
        // « Lire ensuite » passerait devant les titres des autres.
        assertEquals(listOf("b", "c", "d"), logic.apply(s, Cmd.AddTrack(track("d"), playNext = true), "sam").ids())
        val many = logic.apply(s, Cmd.AddTracks(listOf(track("d"), track("e")), playNext = true, auto = true), "sam")
        assertEquals(listOf("b", "c", "d", "e"), many.ids())
        assertTrue("signés Sam, pas la radio", many.queue.takeLast(2).all { it.addedBy == "sam" })
        assertEquals("b", logic.apply(s, Cmd.Skip, "sam").anchor.item?.track?.id)
    }

    @Test fun aPassengerRemovesOnlyTheirOwnTracks() {
        val s = ride()
        assertEquals(listOf("b"), logic.apply(s, Cmd.Remove(s.uid("c")), "sam").ids())
        assertSame(s, logic.apply(s, Cmd.Remove(s.uid("b")), "sam"))
        assertEquals(listOf("c"), logic.apply(s, Cmd.Remove(s.uid("b")), "lea").ids())
    }

    /** Une ancienne version, le PC ou l'iPhone croient remplacer la file. */
    @Test fun playingAListOnlyAddsTheTouchedTrack() {
        val s = logic.apply(ride(), Cmd.PlayTracks(listOf(track("x"), track("y"), track("z")), 1), "sam")
        assertEquals("a", s.anchor.item?.track?.id)
        assertEquals(listOf("b", "c", "y"), s.ids())
    }

    @Test fun everythingElseBelongsToTheCar() {
        val s = ride()
        val refused = listOf(
            Cmd.Pause, Cmd.Resume, Cmd.Previous, Cmd.Clear, Cmd.Seek(1_000), Cmd.PlayNow(s.uid("c")), Cmd.Move(s.uid("c"), 0),
            Cmd.SetShuffle(true), Cmd.SetRepeat(RepeatMode.ALL), Cmd.SetAutoplay(false), Cmd.BlindStart(emptyList()), Cmd.BlindEnd,
        )
        refused.forEach { assertSame("$it", s, logic.apply(s, it, "sam")) }
        // Hors voiture, rien ne change pour les invités.
        assertFalse(logic.apply(ride(car = false), Cmd.Pause, "sam").anchor.playing)
        assertTrue(logic.apply(ride(car = false), Cmd.Clear, "sam").queue.isEmpty())
        // Et la voiture garde tous les droits.
        assertFalse(logic.apply(s, Cmd.Pause, "lea").anchor.playing)
    }

    @Test fun aPassengerNeverReplacesTheQueue() {
        val list = listOf(track("x"), track("y"))
        val s = ride()
        assertEquals(Cmd.AddTrack(track("y")), ListLauncher.command(s, Launch(list, 1), passenger = true))
        assertEquals(Cmd.AddTracks(list), ListLauncher.command(s, Launch(list, whole = true), passenger = true))
        assertEquals(Cmd.PlayTracks(list), ListLauncher.command(s, Launch(list, whole = true)))
        assertEquals(1, s.addedBy("sam"))
        assertEquals(2, s.addedBy("lea"))
    }

    @Test fun theCarCanArriveAfterThePassengers() = runBlocking {
        val air = Air()
        val host = HostSession(lea)
        host.share(air, info)
        val guest = withTimeout(5_000) { ClientSession.join(air, info, sam) }
        assertFalse(guest.snapshot.value.car)
        host.setInCar(true)
        withTimeout(5_000) { guest.snapshot.first { it.car } }
        host.setInCar(false)
        withTimeout(5_000) { guest.snapshot.first { !it.car } }
        host.setInCar(true)
        // Une invitation ouverte en voiture l'annonce dès l'accueil.
        val noe = withTimeout(5_000) { ClientSession.join(air, info, Member("noe", "Noé", 3)) }
        assertTrue(noe.snapshot.value.car)
        // Invitation fermée : la file redevient ordinaire.
        host.unshare()
        assertFalse(host.snapshot.value.car)
        host.close()
    }

    @Test fun theDriverRemovesSomeone() = runBlocking {
        val air = Air()
        val host = HostSession(lea)
        host.share(air, info)
        val guest = withTimeout(5_000) { ClientSession.join(air, info, sam) }
        host.remove("sam")
        assertEquals(LinkStatus.Lost("You’re no longer in this session"), withTimeout(5_000) { guest.status.first { it is LinkStatus.Lost } })
        withTimeout(5_000) { host.snapshot.first { !it.shared } }
        // Une ancienne app PC revient toute seule avec le même code : pas ici.
        val pc = air.connect(info, "Sam")
        pc.send(Msg.Hello("sam", "Sam", 2, info.secret, JoinInfo.PROTOCOL))
        assertTrue(withTimeout(5_000) { pc.incoming.receive() } is Msg.Rejected)
        // Le QR code rouvre la porte.
        withTimeout(5_000) { ClientSession.join(air, info, sam) }
        host.close()
    }

    @Test fun thePassengersSoundComesBackAsItWas() {
        var on = true
        val sound = PassengerSound({ on }, { on = it })
        sound.inCar(); assertFalse(on)
        on = true // réactivé avec des écouteurs
        sound.inCar(); assertFalse("la voiture s'est rebranchée", on)
        sound.left(); assertTrue(on)
        on = false
        sound.left(); assertFalse("hors voiture, rien n'est touché", on)
        sound.inCar(); sound.left(); assertFalse("déjà coupé avant de monter", on)
    }

    @Test fun olderVersionsIgnoreTheCar() {
        val json = ProtocolJson.encodeToString(SessionSnapshot.serializer(), ride())
        assertTrue(ProtocolJson.decodeFromString(SessionSnapshot.serializer(), json).car)
        assertFalse(ProtocolJson.decodeFromString(SessionSnapshot.serializer(), """{"sessionId":"s","version":3}""").car)
    }
}
