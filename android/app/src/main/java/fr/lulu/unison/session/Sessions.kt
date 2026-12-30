package fr.lulu.unison.session

import android.util.Log
import fr.lulu.unison.R
import fr.lulu.unison.i18n.WireText
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.model.Track
import fr.lulu.unison.model.JoinInfo
import fr.lulu.unison.model.Member
import fr.lulu.unison.model.QueueItem
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.model.TransportKind
import fr.lulu.unison.net.ClientTransport
import fr.lulu.unison.net.Connection
import fr.lulu.unison.net.HostTransport
import fr.lulu.unison.net.RejectedException
import fr.lulu.unison.net.TransportException
import fr.lulu.unison.sync.ClockSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.withTimeoutOrNull

sealed interface LinkStatus {
    data object Connected : LinkStatus
    data class Reconnecting(val attempt: Int) : LinkStatus
    data class Lost(val reason: String) : LinkStatus
}

/** Ce que le reste de l'app voit du lecteur, qu'on écoute seul, qu'on invite ou qu'on soit invité. */
interface SessionHandle {
    val me: Member
    val isHost: Boolean
    /** Non nul quand d'autres téléphones peuvent rejoindre (ou qu'on a rejoint quelqu'un). */
    val joinInfo: StateFlow<JoinInfo?>
    val snapshot: StateFlow<SessionSnapshot>
    val status: StateFlow<LinkStatus>
    fun hostNow(): Long
    fun send(cmd: Cmd)
}

/**
 * La file de ce téléphone, dont il est la source de vérité. Elle existe toujours : seule par défaut,
 * elle s'ouvre aux invités avec [share] sans que la musique s'interrompe, et se referme avec [unshare].
 */
class HostSession(
    me: Member,
    initial: SessionSnapshot = SessionSnapshot(),
    private val logic: SessionLogic = SessionLogic(),
    /** Position réelle du lecteur local (uid du titre, position), pour repartir d'une ancre juste. */
    private val playerPosition: () -> Pair<String, Long>? = { null },
    /** Durée du titre chargé dans le lecteur local (uid du titre, durée) : le catalogue peut en annoncer une autre. */
    private val playerDuration: () -> Pair<String, Long>? = { null },
    trusted: TrustedGuests = TrustedGuests.None,
) : SessionHandle {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val state = MutableStateFlow(initial.solo(me))
    private val peers = ConcurrentHashMap<String, Connection>() // memberId -> lien
    private val _joinInfo = MutableStateFlow<JoinInfo?>(null)
    private var transport: HostTransport? = null
    private var accepting: Job? = null
    private val removed = ConcurrentHashMap<String, Long>()
    /** Les personnes à proximité qui demandent à entrer. */
    val requests = JoinRequests(trusted)

    @Volatile
    override var me: Member = me
        private set
    override val isHost = true
    override val joinInfo: StateFlow<JoinInfo?> = _joinInfo.asStateFlow()
    override val snapshot: StateFlow<SessionSnapshot> = state.asStateFlow()
    override val status: StateFlow<LinkStatus> = MutableStateFlow(LinkStatus.Connected)

    /** Faux quand ce téléphone ne joue pas le son lui-même : l'enchaînement se fait alors à la durée annoncée. */
    @Volatile
    var localPlayback: Boolean = true

    /** « Suivant » au bout de la file : vrai si la suite est en route et que le saut se fera à son arrivée. */
    @Volatile
    var holdSkip: (SessionSnapshot) -> Boolean = { false }

    init {
        scope.launch {
            state.distinctUntilChangedBy { it.version }.collect { s ->
                if (peers.isEmpty()) return@collect
                val common = if (s.blind?.config?.impostor == true) null else Msg.State(s.forGuests())
                peers.entries.forEach { (id, peer) ->
                    val msg = common ?: Msg.State(s.forGuests(id))
                    launch { runCatching { peer.send(msg) } }
                }
            }
        }
        // Filet de sécurité : si le lecteur local ne signale pas la fin du titre, on enchaîne quand même. Seulement
        // pendant la lecture ou un blind test : à l'arrêt, rien ne peut arriver à échéance, inutile de se réveiller.
        scope.launch {
            state.map { it.anchor.playing || it.blind != null }.distinctUntilChanged().collectLatest { running ->
                while (running && isActive) {
                    delay(200)
                    if (state.value.blind != null) mutate { logic.blindTick(it) }
                    val margin = if (localPlayback) OVERDUE_WITH_PLAYER_MS else 250L
                    fun overdue(s: SessionSnapshot) =
                        logic.isOverdue(s, margin, playerDuration()?.takeIf { localPlayback && it.first == s.anchor.item?.uid }?.second)
                    if (overdue(state.value)) mutate { if (overdue(it)) logic.advance(it) else it }
                }
            }
        }
    }

    override fun hostNow() = System.currentTimeMillis()

    /**
     * Retire un titre à suivre, ou toute la file ; rend de quoi annuler. L'annulation est refusée si la file a été
     * modifiée depuis ; la radio automatique, la pause ou un déplacement dans le titre ne comptent pas.
     */
    fun removePending(cmd: Cmd): (() -> Boolean)? {
        require(cmd is Cmd.Remove || cmd == Cmd.Clear)
        val before = state.value
        val after = logic.apply(before, cmd, me.id)
        if (after == before || !state.compareAndSet(before, after)) return null
        return {
            var restored = false
            mutate { now ->
                restored = onlyRadioSince(after, now)
                if (restored) now.copy(queue = before.queue, queueOrder = before.queueOrder, version = now.version + 1) else now
            }
            restored
        }
    }

    /** Vrai si, depuis [after], la file n'a reçu que des titres de la radio automatique. */
    private fun onlyRadioSince(after: SessionSnapshot, now: SessionSnapshot): Boolean {
        val kept = after.queue.map { it.uid }
        return now.blind == null && now.sessionId == after.sessionId && now.shuffle == after.shuffle &&
            now.anchor.item?.uid == after.anchor.item?.uid &&
            now.queue.filter { it.addedBy != QueueItem.AUTO || it.uid in kept }.map { it.uid } == kept
    }

    override fun send(cmd: Cmd) = command(cmd, me.id)

    @Volatile
    private var inCar = false

    /** En voiture, pas de blind test : la partie en cours s'arrête, et aucune ne démarre, d'où que vienne la demande. */
    fun setInCar(on: Boolean) {
        inCar = on
        transport?.announceCar(on)
        if (on && state.value.blind != null) send(Cmd.BlindEnd)
        // Les invités l'apprennent tout de suite, même si la voiture se branche après leur arrivée.
        if (transport != null) mutate { if (it.car == on) it else it.copy(car = on, version = it.version + 1) }
    }

    private fun command(cmd: Cmd, by: String) {
        if (cmd is Cmd.BlindStart && inCar) return
        // Le son a pu s'arrêter avant l'ancre (appel, erreur) : la pause garde l'endroit entendu.
        if (cmd == Cmd.Pause) playerPosition()?.let { (uid, pos) -> reanchor(uid, pos) }
        mutate { if (cmd == Cmd.Skip && holdSkip(it)) it else logic.apply(it, cmd, by) }
    }

    /**
     * Lance [track] directement à [positionMs], pour reprendre l'écoute d'un autre appareil. Seulement en écoute
     * seul : à plusieurs, la file est celle de tout le monde.
     */
    fun playAt(track: Track, positionMs: Long) = mutate {
        if (it.shared || it.blind != null) it else {
            val next = logic.apply(it, Cmd.PlayTracks(listOf(track)), me.id)
            next.copy(anchor = next.anchor.copy(positionMs = positionMs.coerceAtLeast(0)))
        }
    }

    /** Continue ici la lecture d'un autre appareil : sa file remplace la nôtre, à la position donnée par l'ancre. */
    fun take(from: SessionSnapshot) = mutate {
        if (it.shared || it.blind != null) it else it.copy(
            queue = from.queue, history = from.history, anchor = from.anchor.copy(hostTimeMs = hostNow()),
            repeat = from.repeat, shuffle = from.shuffle, autoplay = from.autoplay, queueOrder = from.queueOrder, round = from.round,
            version = it.version + 1,
        )
    }

    /** Le lecteur de ce téléphone a terminé le titre [uid]. */
    fun trackEnded(uid: String) = mutate { logic.ended(it, uid) }

    /** Le titre [uid] est illisible : on passe au suivant. */
    fun trackFailed(uid: String) = mutate {
        when {
            it.blind != null -> logic.blindFailed(it, uid)
            it.anchor.item?.uid == uid -> logic.advance(it, manual = true)
            else -> it
        }
    }

    /** Met la version [audio] à la place du clip [clipId] (voir [SessionLogic.useAudio]). */
    fun useAudio(uid: String, clipId: String, audio: Track) = mutate { logic.useAudio(it, uid, clipId, audio) }

    /** Recale l'ancre sur la position réelle du lecteur (sans effet à plusieurs). */
    fun reanchor(uid: String, positionMs: Long) = mutate { logic.reanchor(it, uid, positionMs) }

    fun updateMe(member: Member) {
        val old = me
        me = member.copy(isHost = true)
        mutate { s -> s.copy(members = s.members.map { if (it.id == old.id) me else it }, hostName = me.name, version = s.version + 1) }
    }

    @Synchronized
    private fun mutate(f: (SessionSnapshot) -> SessionSnapshot) = state.update(f)

    /** Ouvre la file aux invités. */
    suspend fun share(transport: HostTransport, info: JoinInfo) {
        unshare()
        this.transport = transport
        mutate { it.copy(sessionId = info.sessionId, hostName = info.hostName, transport = info.transport, car = inCar, version = it.version + 1) }
        _joinInfo.value = info
        removed.clear()
        accepting = scope.launch { for (conn in transport.connections) launch { handle(conn, info) } }
    }

    /** Fait sortir [id]. Le QR code lui rouvre la porte ; à proximité, il faudra redemander, même à un téléphone de confiance. */
    fun remove(id: String) {
        val peer = peers[id] ?: return
        removed[id] = System.currentTimeMillis()
        scope.launch { runCatching { peer.send(Msg.Rejected(WireText.REMOVED)) }; runCatching { peer.close() } }
    }

    suspend fun unshare() {
        val t = transport ?: return
        transport = null
        val job = accepting
        accepting = null
        _joinInfo.value = null // dès ici, [handle] renvoie lui-même un invité qui finirait d'entrer
        withContext(NonCancellable) {
            val leaving = peers.values.toList()
            peers.clear()
            // L'adieu part avant de couper l'accueil, qui ferme les liens. En parallèle : un lien mort ne retarde pas les autres.
            coroutineScope { leaving.forEach { launch { bye(it) } } }
            job?.cancel()
            runCatching { t.stop() }
        }
        mutate { it.solo(me).copy(version = it.version + 1) }
    }

    private suspend fun bye(conn: Connection) = withContext(NonCancellable) {
        withTimeoutOrNull(BYE_MS) { runCatching { conn.send(Msg.Bye) } }
        runCatching { conn.close() }
    }

    private suspend fun handle(conn: Connection, info: JoinInfo) {
        val hello = try {
            withTimeout(10_000) { conn.incoming.receive() } as? Msg.Hello
        } catch (_: Throwable) { null }
        // Une demande n'a de sens qu'à proximité : sur un réseau, n'importe quel appareil pourrait en envoyer.
        val asks = hello != null && hello.ask && hello.secret != info.secret && info.transport == TransportKind.NEARBY
        if (hello == null || (hello.secret != info.secret && !asks)) {
            runCatching { conn.send(Msg.Rejected(WireText.BAD_CODE)); conn.close() }; return
        }
        if (hello.v != JoinInfo.PROTOCOL) {
            runCatching { conn.send(Msg.Rejected(WireText.OUTDATED)); conn.close() }; return
        }
        // Une copie de l'app garde l'identifiant de l'original : l'accepter remplacerait l'hôte dans la liste.
        if (hello.deviceId == me.id) {
            runCatching { conn.send(Msg.Rejected(WireText.SAME_ID)); conn.close() }; return
        }
        // L'app PC revient toute seule après une coupure, renvoi compris : pendant ses essais, la porte reste fermée.
        if (!asks && !hello.scanned && removed[hello.deviceId]?.let { System.currentTimeMillis() - it < REMOVED_MS } == true) {
            runCatching { conn.send(Msg.Rejected(WireText.REMOVED)); conn.close() }; return
        }
        if (asks && !admitted(conn, hello)) {
            runCatching { conn.send(Msg.Rejected(WireText.DECLINED)); conn.close() }; return
        }
        val member = Member(hello.deviceId, hello.name.take(24).ifBlank { tr(R.string.guest) }, hello.color)
        // Tant qu'on était seul, l'ancre suivait le lecteur de loin : on la remet d'aplomb avant de la partager.
        playerPosition()?.let { (uid, pos) -> reanchor(uid, pos) }
        mutate { s ->
            val others = s.members.filterNot { it.id == member.id }
            s.copy(members = others + member, version = s.version + 1)
        }
        // Le Welcome part avant toute diffusion d'état vers ce lien.
        conn.send(Msg.Welcome(member.id, state.value.forGuests(member.id), if (asks) info.secret else ""))
        peers.put(member.id, conn)?.let { old -> scope.launch { old.close() } }
        // La session s'est refermée pendant son entrée : [unshare] ne l'a peut-être pas vu.
        if (_joinInfo.value !== info) { peers.remove(member.id, conn); bye(conn); return }
        conn.send(Msg.State(state.value.forGuests(member.id))) // rattrape un éventuel changement entre-temps
        try {
            for (msg in conn.incoming) when (msg) {
                is Msg.Command -> command(msg.cmd, member.id)
                is Msg.Ping -> conn.send(Msg.Pong(msg.clientTime, System.currentTimeMillis()))
                Msg.Bye -> break
                else -> Unit
            }
        } finally {
            if (peers.remove(member.id, conn)) {
                mutate { s -> s.copy(members = s.members.filterNot { it.id == member.id }, version = s.version + 1) }
            }
            runCatching { conn.close() }
        }
    }

    /** Demande l'accord de l'hôte ; faux aussi si la personne renonce ou s'éloigne en attendant. */
    private suspend fun admitted(conn: Connection, hello: Msg.Hello): Boolean = coroutineScope {
        val name = hello.name.trim().take(24).ifBlank { tr(R.string.guest) }
        val key = if (removed.containsKey(hello.deviceId)) "" else hello.key
        val proven = proves(conn, key)
        val answer = async { requests.admit(JoinRequest(hello.deviceId, name, hello.color), key, proven) }
        val gone = launch {
            // Rien n'est attendu de l'autre côté avant la réponse, sauf un départ.
            while (true) if (conn.incoming.receiveCatching().getOrNull().let { it == null || it == Msg.Bye }) break
            answer.cancel()
        }
        try { answer.await() } catch (e: CancellationException) { currentCoroutineContext().ensureActive(); false } finally { gone.cancel() }
    }

    /** Une clé de confiance ne suffit pas, elle est publique : le téléphone signe une question posée pour l'occasion. */
    private suspend fun proves(conn: Connection, key: String): Boolean {
        if (!requests.trusts(key)) return false
        val nonce = randomToken(32)
        conn.send(Msg.Challenge(nonce))
        val proof = withTimeoutOrNull(PROOF_MS) { conn.incoming.receiveCatching().getOrNull() } as? Msg.Proof
        return proof != null && GuestKey.verify(key, nonce, conn.channel, proof.signature)
    }

    suspend fun close() {
        unshare()
        scope.cancel()
    }

    private fun SessionSnapshot.solo(me: Member) =
        copy(sessionId = "", hostName = me.name, transport = TransportKind.LOCAL, car = false, members = listOf(me.copy(isHost = true)))

    private companion object {
        const val OVERDUE_WITH_PLAYER_MS = 4_000L
        const val PROOF_MS = 10_000L
        const val BYE_MS = 1_000L
        /** Les six essais de l'app PC s'étalent sur une vingtaine de secondes. */
        const val REMOVED_MS = 30_000L
    }
}

/** On pilote un autre appareil du compte : sa file s'affiche ici, et nos demandes lui sont envoyées. */
class RemoteSession(
    override val me: Member,
    override val snapshot: StateFlow<SessionSnapshot>,
    private val forward: (Cmd) -> Unit,
) : SessionHandle {
    override val isHost = false
    override val joinInfo: StateFlow<JoinInfo?> = MutableStateFlow(null)
    override val status: StateFlow<LinkStatus> = MutableStateFlow(LinkStatus.Connected)
    override fun hostNow() = System.currentTimeMillis()
    override fun send(cmd: Cmd) = forward(cmd)
}

/** Invité : reflète l'état de l'hôte et lui envoie ses demandes. */
class ClientSession private constructor(
    override val me: Member,
    /** Avec le secret : reçu dans l'accueil quand on est entré sur demande. */
    private val info: JoinInfo,
    private val transport: ClientTransport,
    welcome: Msg.Welcome,
    private var conn: Connection,
) : SessionHandle {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val clock = ClockSync()
    private val logic = SessionLogic(now = { clock.hostNow() })
    private val state = MutableStateFlow(welcome.snapshot)
    private val _status = MutableStateFlow<LinkStatus>(LinkStatus.Connected)
    private var leaving = false
    override val isHost = false
    override val joinInfo: StateFlow<JoinInfo?> = MutableStateFlow(info)
    override val snapshot: StateFlow<SessionSnapshot> = state.asStateFlow()
    override val status: StateFlow<LinkStatus> = _status.asStateFlow()

    init {
        run(conn)
        scope.launch {
            repeat(8) { ping(); delay(150) }
            while (isActive) { delay(10_000); ping() }
        }
    }

    override fun hostNow() = clock.hostNow()

    private suspend fun ping() {
        try {
            conn.send(Msg.Ping(System.currentTimeMillis()))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Lien en train de tomber : la boucle de réception s'occupe de la reconnexion.
        }
    }

    private fun run(c: Connection) = scope.launch {
        for (msg in c.incoming) when (msg) {
            // L'hôte envoie chaque état à part : deux états rapprochés peuvent arriver dans le désordre. Un état plus
            // ancien que celui qu'on a (même session) est ignoré, sinon l'invité resterait sur une file périmée.
            is Msg.State -> if (msg.snapshot.sessionId != state.value.sessionId || msg.snapshot.version >= state.value.version) state.value = msg.snapshot
            is Msg.Pong -> clock.addSample(msg.clientTime, msg.hostTime, System.currentTimeMillis())
            is Msg.Rejected -> { _status.value = LinkStatus.Lost(WireText.localized(msg.reason)); return@launch }
            Msg.Bye -> { _status.value = LinkStatus.Lost(tr(R.string.ended_the_session, info.hostName)); return@launch }
            else -> Unit
        }
        if (!leaving) reconnect()
    }

    private suspend fun reconnect() {
        // Une coupure de Wi-Fi ou une pièce trop loin dure souvent plus que quelques secondes.
        val until = System.nanoTime() + RECONNECT_MS * 1_000_000
        var attempt = 0
        while (System.nanoTime() < until) {
            attempt++
            _status.value = LinkStatus.Reconnecting(attempt)
            delay(1_000L * attempt.coerceAtMost(6))
            try {
                val (c, w) = handshake(transport, info, me)
                conn = c
                state.value = w.snapshot
                _status.value = LinkStatus.Connected
                run(c)
                repeat(4) { ping(); delay(150) }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: RejectedException) {
                _status.value = LinkStatus.Lost(e.message ?: tr(R.string.lost_connection_to, info.hostName))
                return
            } catch (t: Throwable) {
                Log.w("UnisonClient", "reconnexion $attempt", t)
            }
        }
        _status.value = LinkStatus.Lost(tr(R.string.lost_connection_to, info.hostName))
    }

    override fun send(cmd: Cmd) {
        if (_status.value != LinkStatus.Connected) {
            // L'hôte n'entend plus rien : pause et lecture agissent ici, le reste est perdu.
            if (cmd == Cmd.Pause || cmd == Cmd.Resume) state.update { offline(it, cmd) }
            return
        }
        scope.launch { runCatching { conn.send(Msg.Command(cmd)) } }
    }

    /** Seule l'ancre change, même en blind test : à version égale, le prochain état de l'hôte l'emporte. */
    private fun offline(s: SessionSnapshot, cmd: Cmd): SessionSnapshot =
        if (s.anchor.item == null) s else s.copy(anchor = logic.apply(s.copy(blind = null), cmd, me.id).anchor)

    suspend fun leave() {
        leaving = true
        withContext(NonCancellable) {
            runCatching { conn.send(Msg.Bye); conn.close() }
            runCatching { transport.shutdown() }
        }
        scope.cancel()
    }

    companion object {
        /** Au-delà, l'hôte est sans doute parti : on arrête de le chercher. */
        private const val RECONNECT_MS = 5 * 60_000L

        private suspend fun handshake(t: ClientTransport, info: JoinInfo, me: Member, key: GuestKey? = null, scanned: Boolean = false): Pair<Connection, Msg.Welcome> {
            val ask = info.secret.isEmpty()
            val c = t.connect(info, me.name)
            c.send(Msg.Hello(me.id, me.name, me.color, info.secret, JoinInfo.PROTOCOL, ask, if (ask) key?.public.orEmpty() else "", scanned))
            val reply = try {
                // Sur demande, l'hôte doit d'abord sortir son téléphone et répondre.
                withTimeout(if (ask) JoinRequests.WAIT_MS + 10_000 else 10_000) {
                    var m = c.incoming.receive()
                    while (m !is Msg.Welcome && m !is Msg.Rejected) {
                        if (m is Msg.Challenge && ask && key != null) c.send(Msg.Proof(key.sign(m.nonce, c.channel)))
                        m = c.incoming.receive()
                    }
                    m
                }
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) { c.close(); throw TransportException(tr(R.string.isnt_responding, info.hostName), e) }
                // On renonce : l'hôte retire la demande de son écran.
                withContext(NonCancellable) { runCatching { c.send(Msg.Bye) }; c.close() }
                throw e
            } catch (e: Throwable) {
                c.close(); throw TransportException(tr(R.string.isnt_responding, info.hostName), e)
            }
            return when (reply) {
                is Msg.Welcome -> c to reply
                is Msg.Rejected -> { c.close(); throw RejectedException(WireText.localized(reply.reason)) }
                else -> { c.close(); throw TransportException(tr(R.string.unexpected_response_from_the_host)) }
            }
        }

        suspend fun join(transport: ClientTransport, info: JoinInfo, me: Member, key: GuestKey? = null): ClientSession {
            val (c, w) = handshake(transport, info, me, key, scanned = true)
            return ClientSession(me.copy(id = w.memberId), if (info.secret.isEmpty()) info.copy(secret = w.secret) else info, transport, w, c)
        }
    }
}
