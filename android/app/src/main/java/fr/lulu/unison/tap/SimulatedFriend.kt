package fr.lulu.unison.tap

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList

/** Un air où des téléphones simulés se captent et s'appellent, à la place du Bluetooth. */
class SimulatedAir {
    private val radios = CopyOnWriteArrayList<Radio>()

    fun radio(id: String = ByteArray(TapLink.ID_BYTES).also { SecureRandom().nextBytes(it) }.hex()): Radio = Radio(id)

    /** Tous les autres captent chacun à la force [rssi]. */
    fun hear(rssi: Int, only: Radio? = null) {
        for (from in radios) if (only == null || from === only) for (to in radios) if (to !== from) to.sightings.tryEmit(Sighting(from.id, rssi))
    }

    inner class Radio(override val id: String) : TapRadio {
        override val sightings = MutableSharedFlow<Sighting>(extraBufferCapacity = 64)
        override val accepted = Channel<TapWire>(Channel.UNLIMITED)
        override suspend fun start() { radios += this }
        override suspend fun dial(id: String): TapWire {
            val other = radios.firstOrNull { it.id == id } ?: throw IOException("parti")
            val up = Channel<ByteArray>(Channel.UNLIMITED)
            val down = Channel<ByteArray>(Channel.UNLIMITED)
            if (!other.accepted.trySend(Wire(up, down)).isSuccess) throw IOException("parti")
            return Wire(down, up)
        }
        override fun stop() { radios -= this; accepted.close() }
    }

    private class Wire(override val incoming: Channel<ByteArray>, private val out: Channel<ByteArray>) : TapWire {
        override suspend fun send(bytes: ByteArray) { if (!out.trySend(bytes).isSuccess) throw IOException("fermé") }
        override fun close() { out.close(); incoming.close() }
    }
}

/**
 * Menu développeur : quelqu'un qui approche son téléphone, sans deuxième téléphone. Une vraie [TapSession] tourne en
 * face ; seuls le Bluetooth et le choc sont remplacés. [pace] : la lenteur de ses gestes, réduite dans les tests.
 */
class SimulatedFriend(private val person: suspend (code: String) -> TapPerson, private val covers: List<String>, private val now: () -> Long, private val pace: Float = 1f) {
    private val air = SimulatedAir()
    val radio: TapRadio = air.radio()
    private val _shocks = MutableSharedFlow<Shock>(extraBufferCapacity = 4)
    /** Les chocs à donner à la session de ce téléphone. */
    val shocks: Flow<Shock> = _shocks
    private val theirs = MutableSharedFlow<Shock>(extraBufferCapacity = 4)

    private suspend fun wait(ms: Long) = delay((ms * pace).toLong())

    /** Approche, fait toc, puis accepte. Tourne le temps de [scope]. */
    fun start(scope: CoroutineScope) = scope.launch {
        val friend = TapSession(air.radio(), theirs, object : TapMe {
            override suspend fun covers() = this@SimulatedFriend.covers
            override suspend fun person(code: String) = this@SimulatedFriend.person(code)
        }, now = now)
        launch { friend.run() }
        launch {
            wait(FAR_MS)
            for (i in 0..APPROACH) { air.hear(FROM + (TapTuning.TOUCHING + 2 - FROM) * i / APPROACH); wait(STEP_MS) }
            friend.state.first { it is TapState.Near && it.ready }
            while (friend.state.value is TapState.Near) {
                val at = now()
                _shocks.tryEmit(Shock(at, 9f)); theirs.tryEmit(Shock(at + 8, 8f))
                delay(700)
                air.hear(TapTuning.TOUCHING)
            }
        }
        friend.state.first { it is TapState.Touched && it.person != null }
        wait(ANSWER_MS)
        friend.answer(true)
    }

    private companion object {
        const val FAR_MS = 1_500L
        const val FROM = -80
        const val APPROACH = 24
        const val STEP_MS = 120L
        const val ANSWER_MS = 7_000L
    }
}
