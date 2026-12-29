package fr.lulu.unison.session

import fr.lulu.unison.model.JoinInfo
import fr.lulu.unison.model.Member
import fr.lulu.unison.model.Track
import fr.lulu.unison.model.TransportKind
import fr.lulu.unison.net.ClientTransport
import fr.lulu.unison.net.Connection
import fr.lulu.unison.net.HostTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/**
 * Menu développeur : la voiture de quelqu'un, sans deuxième téléphone. Une vraie session tourne en mémoire, avec un
 * autre passager à bord ; on la rejoint par [ClientSession] comme n'importe quelle autre, seul le réseau est remplacé.
 */
class SimulatedCar(private val tracks: List<Track>, private val connectMs: Long = 1_500) : ClientTransport {
    val info = JoinInfo("simulated-" + UUID.randomUUID(), "simulated", DRIVER.name, TransportKind.NEARBY)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    // Personne n'entend cette voiture : ses titres s'enchaînent à leur durée annoncée.
    private val host = HostSession(DRIVER).apply { localPlayback = false; setInCar(true) }
    private val air = Air()
    private var started = false

    override suspend fun connect(info: JoinInfo, myName: String): Connection {
        // Le temps que prend une vraie connexion, pour voir l'écran d'attente.
        delay(connectMs)
        if (!started) { started = true; start() }
        return air.dial()
    }

    private suspend fun start() {
        if (tracks.isNotEmpty()) host.send(Cmd.PlayTracks(tracks.take(1)))
        host.share(air, info)
        val other = air.dial()
        other.send(Msg.Hello(PASSENGER.id, PASSENGER.name, PASSENGER.color, info.secret, JoinInfo.PROTOCOL))
        while (other.incoming.receive() !is Msg.Welcome) Unit
        // Un titre sur trois vient de l'autre passager. Chacun attend le précédent, pour que la file reste mêlée.
        tracks.drop(1).forEachIndexed { i, track ->
            val add = Cmd.AddTrack(track)
            if (i % 3 == 1) other.send(Msg.Command(add)) else host.send(add)
            withTimeoutOrNull(500) { host.snapshot.first { it.queue.size > i } }
        }
        // Rien à faire de ce que reçoit ce passager, mais rien ne doit s'accumuler.
        scope.launch { for (msg in other.incoming) Unit }
    }

    /** On quitte la voiture : elle disparaît. */
    override suspend fun shutdown() {
        host.close()
        scope.cancel()
    }

    private class Air : HostTransport {
        override val connections = Channel<Connection>(Channel.UNLIMITED)
        override suspend fun start(): Pair<String?, Int?> = null to null
        override suspend fun stop() { connections.close() }

        fun dial(): Connection {
            val up = Channel<Msg>(Channel.UNLIMITED)
            val down = Channel<Msg>(Channel.UNLIMITED)
            connections.trySend(Wire(incoming = up, out = down))
            return Wire(incoming = down, out = up)
        }
    }

    private class Wire(override val incoming: Channel<Msg>, private val out: Channel<Msg>) : Connection {
        override val id: String = UUID.randomUUID().toString()
        override suspend fun send(msg: Msg) { out.trySend(msg) }
        override suspend fun close() { out.close(); incoming.close() }
    }

    companion object {
        const val TRACKS = 9
        val DRIVER = Member("simulated-driver", "Léa", 1, isHost = true)
        val PASSENGER = Member("simulated-passenger", "Sam", 3)
    }
}
