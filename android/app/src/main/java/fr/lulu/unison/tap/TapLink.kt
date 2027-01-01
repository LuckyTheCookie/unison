package fr.lulu.unison.tap

import fr.lulu.unison.sync.ClockSync
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Un tuyau de paquets entre deux téléphones, sans chiffrement. */
interface TapWire {
    /** Se ferme quand l'autre s'en va. */
    val incoming: ReceiveChannel<ByteArray>
    /** Lève une [java.io.IOException] si le lien est tombé. */
    suspend fun send(bytes: ByteArray)
    fun close()
}

/** Une annonce captée. [id] est tiré au sort à chaque ouverture de l'écran : il ne suit personne. */
data class Sighting(val id: String, val rssi: Int)

/** Ce qui trouve les téléphones et les relie : le Bluetooth, ou une simulation. */
interface TapRadio {
    /** Le numéro qu'on annonce. */
    val id: String
    val sightings: Flow<Sighting>
    /** Les téléphones qui se connectent à nous. */
    val accepted: ReceiveChannel<TapWire>
    /** Lève une [TapException] si le Bluetooth ne démarre pas. */
    suspend fun start()
    suspend fun dial(id: String): TapWire
    fun stop()
}

class TapException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Un lien chiffré avec le téléphone [peer], et l'écart entre les deux horloges. */
class TapLink private constructor(private val wire: TapWire, private val cipher: TapCipher, val peer: String, val dialed: Boolean) {
    private val sending = Mutex()
    val clock = ClockSync()
    val code: String get() = cipher.code

    /** Le compteur du chiffrement suit l'ordre d'envoi : un message à la fois. */
    suspend fun send(m: TapMessage) = sending.withLock { wire.send(cipher.seal(TapMessage.encode(m))) }

    /** À ne lire qu'une fois. S'achève quand le lien tombe ou qu'un paquet n'est pas de l'autre téléphone. */
    val messages: Flow<TapMessage> = flow {
        for (bytes in wire.incoming) {
            val plain = runCatching { cipher.open(bytes) }.getOrNull() ?: break
            TapMessage.decode(plain)?.let { emit(it) }
        }
    }

    fun close() = wire.close()

    companion object {
        private const val VERSION: Byte = 1
        const val ID_BYTES = 8

        /** Se présente et échange les clés. Lève une exception si l'autre ne parle pas la même langue. */
        suspend fun open(wire: TapWire, myId: String, dialed: Boolean): TapLink {
            val keys = TapKeys()
            wire.send(byteArrayOf(VERSION) + myId.unhex() + keys.public)
            val hello = wire.incoming.receive()
            require(hello.size in (1 + ID_BYTES + 40)..400 && hello[0] == VERSION) { "présentation inconnue" }
            val peer = hello.copyOfRange(1, 1 + ID_BYTES).hex()
            require(peer != myId)
            return TapLink(wire, keys.agree(hello.copyOfRange(1 + ID_BYTES, hello.size)), peer, dialed)
        }
    }
}

internal fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
internal fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
