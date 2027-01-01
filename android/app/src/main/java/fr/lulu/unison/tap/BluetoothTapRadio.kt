package fr.lulu.unison.tap

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.util.Log
import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.DataInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Le toc par Bluetooth basse consommation, sans appairage ni services Google. Chaque téléphone s'annonce, écoute les
 * annonces des autres pour savoir s'ils approchent, et ouvre un canal L2CAP pour leur parler.
 *
 * L'annonce porte un numéro tiré au sort et le canal où se connecter, rien d'autre. L'appelant a déjà obtenu les
 * autorisations Bluetooth.
 */
@SuppressLint("MissingPermission")
class BluetoothTapRadio(context: Context) : TapRadio {
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override val id: String = ByteArray(TapLink.ID_BYTES).also { SecureRandom().nextBytes(it) }.hex()
    override val sightings = MutableSharedFlow<Sighting>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val accepted = Channel<TapWire>(Channel.UNLIMITED)

    private class Seen(val device: BluetoothDevice, val channel: Int)
    private val seen = ConcurrentHashMap<String, Seen>()
    private var server: BluetoothServerSocket? = null
    @Volatile private var stopped = false

    private val scan = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val data = result.scanRecord?.getServiceData(SERVICE) ?: return
            if (data.size < TapLink.ID_BYTES + 2) return
            val peer = data.copyOf(TapLink.ID_BYTES).hex()
            seen[peer] = Seen(result.device, ByteBuffer.wrap(data, TapLink.ID_BYTES, 2).short.toInt() and 0xffff)
            sightings.tryEmit(Sighting(peer, result.rssi))
        }

        override fun onScanFailed(errorCode: Int) { Log.w(TAG, "recherche refusée ($errorCode)") }
    }

    private var advertising: AdvertiseCallback? = null

    override suspend fun start() = withContext(Dispatchers.IO) {
        val a = adapter?.takeIf { it.isEnabled } ?: throw TapException(tr(R.string.tap_bluetooth_off))
        val scanner = a.bluetoothLeScanner ?: throw TapException(tr(R.string.tap_bluetooth_off))
        val advertiser = a.bluetoothLeAdvertiser ?: throw TapException(tr(R.string.tap_not_supported))
        try {
            val socket = a.listenUsingInsecureL2capChannel()
            server = socket
            if (stopped) { socket.close(); return@withContext }
            scope.launch { accept(socket) }
            advertise(advertiser, socket.psm)
            scanner.startScan(
                listOf(ScanFilter.Builder().setServiceUuid(SERVICE).build()),
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE).build(),
                scan,
            )
        } catch (e: IOException) {
            throw TapException(tr(R.string.tap_bluetooth_failed), e)
        } catch (e: SecurityException) {
            throw TapException(tr(R.string.tap_bluetooth_failed), e)
        } catch (e: IllegalStateException) {
            // Le Bluetooth vient d'être coupé.
            throw TapException(tr(R.string.tap_bluetooth_off), e)
        }
    }

    private suspend fun advertise(advertiser: android.bluetooth.le.BluetoothLeAdvertiser, channel: Int) {
        val started = CompletableDeferred<Int?>()
        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settings: AdvertiseSettings) { started.complete(null) }
            override fun onStartFailure(errorCode: Int) { started.complete(errorCode) }
        }
        advertising = callback
        // L'annonce ne fait que 31 octets : l'identifiant du service y tient, le reste passe dans la réponse à la recherche.
        advertiser.startAdvertising(
            AdvertiseSettings.Builder().setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM).setConnectable(true).build(),
            AdvertiseData.Builder().addServiceUuid(SERVICE).build(),
            AdvertiseData.Builder().addServiceData(SERVICE, ByteBuffer.allocate(TapLink.ID_BYTES + 2).put(id.unhex()).putShort(channel.toShort()).array()).build(),
            callback,
        )
        val error = withTimeoutOrNull(START_MS) { started.await() }
        if (error != null) {
            Log.w(TAG, "annonce refusée ($error)")
            throw TapException(tr(R.string.tap_bluetooth_failed))
        }
    }

    private suspend fun accept(socket: BluetoothServerSocket) {
        while (!stopped) {
            val client = try { runInterruptible { socket.accept() } } catch (e: IOException) { return }
            accepted.trySend(SocketWire(client))
        }
    }

    override suspend fun dial(id: String): TapWire {
        val to = seen[id] ?: throw IOException("téléphone inconnu")
        val socket = to.device.createInsecureL2capChannel(to.channel)
        // connect() ne s'interrompt qu'en fermant la prise.
        return suspendCancellableCoroutine { c ->
            c.invokeOnCancellation { runCatching { socket.close() } }
            scope.launch {
                try {
                    socket.connect()
                    val wire = SocketWire(socket)
                    if (c.isActive) c.resume(wire) else wire.close()
                } catch (e: IOException) {
                    runCatching { socket.close() }
                    if (c.isActive) c.resumeWithException(e)
                }
            }
        }
    }

    override fun stop() {
        stopped = true
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scan) }
        advertising?.let { cb -> runCatching { adapter?.bluetoothLeAdvertiser?.stopAdvertising(cb) } }
        runCatching { server?.close() }
        accepted.close()
        while (true) accepted.tryReceive().getOrNull()?.close() ?: break
        // Les liens encore ouverts sont fermés par la session, qui sait lequel sert.
        scope.cancel()
    }

    /** Chaque paquet est précédé de sa taille : un canal L2CAP se lit comme un flux. */
    private class SocketWire(private val socket: BluetoothSocket) : TapWire {
        override val incoming = Channel<ByteArray>(Channel.UNLIMITED)
        private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        init {
            io.launch {
                try {
                    val input = DataInputStream(socket.inputStream.buffered(8192))
                    while (true) {
                        val size = input.readInt()
                        if (size !in 1..TapMessage.MAX_BYTES) break
                        incoming.send(ByteArray(size).also(input::readFully))
                    }
                } catch (e: IOException) {
                    // L'autre téléphone est parti.
                } finally { close() }
            }
        }

        override suspend fun send(bytes: ByteArray) = withContext(Dispatchers.IO) {
            val out = socket.outputStream
            val framed = ByteBuffer.allocate(4 + bytes.size).putInt(bytes.size).put(bytes).array()
            // Une écriture plus grande que le paquet du canal est refusée par certains téléphones.
            val step = socket.maxTransmitPacketSize.coerceIn(23, 16_384)
            for (from in framed.indices step step) out.write(framed, from, minOf(step, framed.size - from))
            out.flush()
        }

        override fun close() {
            runCatching { socket.close() }
            incoming.close()
            io.cancel()
        }
    }

    private companion object {
        const val TAG = "UnisonTap"
        val SERVICE: ParcelUuid = ParcelUuid.fromString("8c1f5b52-6d0e-4d1b-9a53-756e69736f6e")
        const val START_MS = 3_000L
    }
}
