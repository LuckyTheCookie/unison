package fr.lulu.unison.net

import android.content.Context
import android.util.Log
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.ConnectionType
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.model.JoinInfo
import fr.lulu.unison.session.Msg
import fr.lulu.unison.session.decodeMsg
import fr.lulu.unison.session.encode
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

private const val SERVICE_ID = "fr.lulu.unison"
private val STRATEGY = Strategy.P2P_STAR

private fun pack(msg: Msg): ByteArray =
    ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(msg.encode().toByteArray()) } }.toByteArray()

private fun unpack(bytes: ByteArray): Msg? =
    runCatching { GZIPInputStream(ByteArrayInputStream(bytes)).use { decodeMsg(it.readBytes().decodeToString()) } }.getOrNull()

private class NearbyConnection(
    private val client: ConnectionsClient,
    private val endpointId: String,
    override val channel: String,
) : Connection {
    override val id: String = endpointId
    override val incoming = Channel<Msg>(Channel.UNLIMITED)

    override suspend fun send(msg: Msg) {
        runCatching { client.sendPayload(endpointId, Payload.fromBytes(pack(msg))).await() }
    }

    override suspend fun close() = cut()

    fun cut() {
        client.disconnectFromEndpoint(endpointId)
        incoming.close()
    }
}

/** Le jeton que Nearby tire de l'échange de clés de ce lien. */
private fun ConnectionInfo.channel(): String = Base64.getEncoder().encodeToString(rawAuthenticationToken)

/** Réception des paquets, routés vers la bonne connexion. */
private class Router : PayloadCallback() {
    val links = ConcurrentHashMap<String, NearbyConnection>()

    override fun onPayloadReceived(endpointId: String, payload: Payload) {
        val bytes = payload.asBytes() ?: return
        val msg = unpack(bytes) ?: return
        links[endpointId]?.incoming?.trySend(msg)
    }

    override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
}

/** Hôte sans Wi-Fi : Bluetooth + Wi-Fi Direct via Nearby Connections. */
class NearbyHost(context: Context, private val hostName: String, private val sessionId: String, @Volatile private var inCar: Boolean) : HostTransport {
    @Volatile private var running = false
    private val client = Nearby.getConnectionsClient(context)
    private val router = Router()
    override val connections = Channel<Connection>(Channel.UNLIMITED)

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            // L'authentification réelle se fait avec le secret du QR code (message Hello).
            router.links[endpointId] = NearbyConnection(client, endpointId, info.channel())
            client.acceptConnection(endpointId, router)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            val link = router.links[endpointId] ?: return
            if (result.status.isSuccess) connections.trySend(link)
            else router.links.remove(endpointId)?.incoming?.close()
        }

        override fun onDisconnected(endpointId: String) {
            router.links.remove(endpointId)?.incoming?.close()
        }
    }

    override suspend fun start(): Pair<String?, Int?> {
        try {
            advertise().await()
            running = true
        } catch (t: Throwable) {
            throw TransportException(tr(R.string.couldnt_start_no_wi_fi_mode_is), t)
        }
        return null to null
    }

    private fun advertise() = client.startAdvertising(
        NearbyName.of(hostName, sessionId, inCar), SERVICE_ID, lifecycle,
        AdvertisingOptions.Builder().setStrategy(STRATEGY)
            // Android Auto sans fil occupe déjà le Wi-Fi du téléphone : on ne le lui prend pas.
            .setConnectionType(if (inCar) ConnectionType.NON_DISRUPTIVE else ConnectionType.BALANCED).build(),
    )

    /** Le nom annoncé ne se change pas en route : on annonce de nouveau. Les passagers déjà là restent connectés. */
    override fun announceCar(inCar: Boolean) {
        if (inCar == this.inCar) return
        this.inCar = inCar
        if (!running) return
        client.stopAdvertising()
        advertise().addOnFailureListener { Log.w("UnisonNearby", "annonce", it) }
    }

    override suspend fun stop() {
        running = false
        client.stopAdvertising()
        // Seulement les siens : le même Nearby peut déjà tenir le lien vers la session qu'on rejoint.
        router.links.values.forEach { it.cut() }
        router.links.clear()
        connections.close()
    }
}

/** Invité sans Wi-Fi. */
class NearbyClient(context: Context) : ClientTransport {
    private val client = Nearby.getConnectionsClient(context)
    private val router = Router()

    override suspend fun connect(info: JoinInfo, myName: String): Connection {
        val result = CompletableDeferred<Connection>()

        val lifecycle = object : ConnectionLifecycleCallback() {
            override fun onConnectionInitiated(endpointId: String, ci: ConnectionInfo) {
                if (closed) { client.rejectConnection(endpointId); return }
                router.links[endpointId] = NearbyConnection(client, endpointId, ci.channel())
                client.acceptConnection(endpointId, router)
            }

            override fun onConnectionResult(endpointId: String, res: ConnectionResolution) {
                val link = router.links[endpointId]
                if (res.status.isSuccess && link != null) result.complete(link)
                else result.completeExceptionally(TransportException(tr(R.string.connection_declined_by, info.hostName)))
            }

            override fun onDisconnected(endpointId: String) {
                router.links.remove(endpointId)?.incoming?.close()
            }
        }

        val discovery = object : EndpointDiscoveryCallback() {
            override fun onEndpointFound(endpointId: String, ei: DiscoveredEndpointInfo) {
                if (!ei.endpointName.endsWith("|${info.sessionId}")) return
                client.stopDiscovery()
                client.requestConnection(myName, endpointId, lifecycle)
                    .addOnFailureListener { result.completeExceptionally(TransportException(tr(R.string.connection_failed), it)) }
            }

            override fun onEndpointLost(endpointId: String) = Unit
        }

        try {
            client.startDiscovery(SERVICE_ID, discovery, DiscoveryOptions.Builder().setStrategy(STRATEGY).build()).await()
            return withTimeout(45_000) { result.await() }
        } catch (t: TransportException) {
            client.stopDiscovery(); throw t
        } catch (t: Throwable) {
            client.stopDiscovery()
            // On a renoncé : ce n'est pas un échec. Le délai dépassé, si.
            if (t is CancellationException && t !is TimeoutCancellationException) throw t
            throw TransportException(tr(R.string.cant_be_found_nearby, info.hostName), t)
        }
    }

    override suspend fun shutdown() {
        closed = true
        client.stopDiscovery()
        router.links.values.forEach { it.cut() }
        router.links.clear()
    }

    @Volatile private var closed = false
}

fun nearbyHost(context: Context, hostName: String, sessionId: String, inCar: Boolean): HostTransport = NearbyHost(context, hostName, sessionId, inCar)

fun nearbyClient(context: Context): ClientTransport = NearbyClient(context)

/**
 * Les personnes à proximité qui ont ouvert leur file, tant que quelqu'un regarde. À arrêter avant de rejoindre : Nearby
 * n'accepte qu'une recherche à la fois.
 */
fun nearbyPeople(context: Context): Flow<List<NearbyPerson>> = callbackFlow {
    val client = Nearby.getConnectionsClient(context)
    val found = LinkedHashMap<String, NearbyPerson>()
    fun publish() { trySend(found.values.distinctBy { it.sessionId }) }
    val callback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            found[endpointId] = NearbyName.parse(info.endpointName) ?: return
            publish()
        }

        override fun onEndpointLost(endpointId: String) {
            if (found.remove(endpointId) != null) publish()
        }
    }
    publish()
    client.startDiscovery(SERVICE_ID, callback, DiscoveryOptions.Builder().setStrategy(STRATEGY).build())
        .addOnFailureListener { close(TransportException(tr(R.string.couldnt_start_no_wi_fi_mode_is), it)) }
    awaitClose { client.stopDiscovery() }
}
