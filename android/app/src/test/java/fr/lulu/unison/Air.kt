package fr.lulu.unison

import fr.lulu.unison.model.JoinInfo
import fr.lulu.unison.net.ClientTransport
import fr.lulu.unison.net.Connection
import fr.lulu.unison.net.HostTransport
import fr.lulu.unison.session.Msg
import kotlinx.coroutines.channels.Channel

/** Des téléphones reliés en mémoire, à la place de Nearby. [guestChannel] : le lien vu par l'invité, différent si quelqu'un s'est glissé entre les deux. */
class Air(private val guestChannel: String = "air") : HostTransport, ClientTransport {
    private class Pipe(override val id: String, val mine: Channel<Msg>, val theirs: Channel<Msg>, override val channel: String) : Connection {
        override val incoming = mine
        override suspend fun send(msg: Msg) { theirs.trySend(msg) }
        override suspend fun close() { mine.close(); theirs.close() }
    }

    override val connections = Channel<Connection>(Channel.UNLIMITED)
    override suspend fun start(): Pair<String?, Int?> = null to null
    override suspend fun stop() { connections.close() }
    override suspend fun connect(info: JoinInfo, myName: String): Connection {
        val a = Channel<Msg>(Channel.UNLIMITED); val b = Channel<Msg>(Channel.UNLIMITED)
        connections.send(Pipe("h", a, b, "air"))
        return Pipe("c", b, a, guestChannel)
    }
}
