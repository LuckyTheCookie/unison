package fr.lulu.unison

import fr.lulu.unison.model.Member
import fr.lulu.unison.model.Track
import fr.lulu.unison.session.ClientSession
import fr.lulu.unison.session.Cmd
import fr.lulu.unison.session.SimulatedCar
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SimulatedCarTest {
    @Before fun english() = FileTexts.english()

    private val me = Member("me", "Moi", 2)
    private fun track(i: Int) = Track("t$i", "T$i", "Artiste", durationMs = 200_000)

    /** La voiture simulée se comporte comme une vraie : mêmes droits, mêmes passagers. */
    @Test fun ridingInASimulatedCar() = runBlocking {
        val car = SimulatedCar((0 until 9).map(::track), connectMs = 0)
        val ride = withTimeout(5_000) { ClientSession.join(car, car.info, me) }
        val s = withTimeout(5_000) { ride.snapshot.first { it.queue.size == 8 && it.members.size == 3 } }
        assertTrue(s.car && s.anchor.playing)
        assertEquals("Léa", s.hostName)
        assertEquals(listOf("t2", "t5", "t8"), s.queue.filter { it.addedBy == SimulatedCar.PASSENGER.id }.map { it.track.id })
        ride.send(Cmd.Clear) // refusé
        ride.send(Cmd.AddTrack(track(99)))
        val after = withTimeout(5_000) { ride.snapshot.first { q -> q.queue.any { it.track.id == "t99" } } }
        assertEquals(9, after.queue.size)
        assertEquals("me", after.queue.last().addedBy)
        ride.leave()
    }

    @Test fun anEmptyLibraryStillGetsACar() = runBlocking {
        val car = SimulatedCar(emptyList(), connectMs = 0)
        val ride = withTimeout(5_000) { ClientSession.join(car, car.info, me) }
        assertTrue(ride.snapshot.value.car)
        ride.leave()
    }
}
