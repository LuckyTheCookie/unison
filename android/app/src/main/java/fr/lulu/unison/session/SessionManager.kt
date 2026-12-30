package fr.lulu.unison.session

import android.content.Context
import android.content.Intent
import android.util.Log
import fr.lulu.unison.R
import fr.lulu.unison.data.Prefs
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.model.JoinInfo
import fr.lulu.unison.model.Member
import fr.lulu.unison.model.SessionSnapshot
import fr.lulu.unison.model.TransportKind
import fr.lulu.unison.net.ClientTransport
import fr.lulu.unison.net.LanClient
import fr.lulu.unison.net.LanHost
import fr.lulu.unison.net.NearbyPerson
import fr.lulu.unison.net.nearbyClient
import fr.lulu.unison.net.nearbyHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.SecureRandom

/**
 * Le lecteur du point de vue « qui décide de la file » : la file locale ([local]), qu'on peut ouvrir
 * à d'autres téléphones, ou celle d'un hôte qu'on a rejoint ([guest]).
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SessionManager(
    private val context: Context,
    private val prefs: Prefs,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gate = Mutex()
    private val queueFile = File(context.filesDir, "queue.json")

    /** Fournie par le lecteur : position réelle du titre en cours. */
    @Volatile
    var playerPosition: () -> Pair<String, Long>? = { null }

    /** Fournie par le lecteur : durée réelle du titre en cours. */
    @Volatile
    var playerDuration: () -> Pair<String, Long>? = { null }

    val local = HostSession(
        me = Member("local", tr(R.string.me), 0, isHost = true),
        initial = restore(),
        playerPosition = { playerPosition() },
        playerDuration = { playerDuration() },
        trusted = prefs,
    )

    private val _guest = MutableStateFlow<ClientSession?>(null)
    val guest: StateFlow<ClientSession?> = _guest.asStateFlow()

    private val _active = MutableStateFlow<SessionHandle>(local)
    /** La session qui pilote le lecteur en ce moment. */
    val active: StateFlow<SessionHandle> = _active.asStateFlow()

    val snapshot: StateFlow<SessionSnapshot> =
        active.flatMapLatest { it.snapshot }.stateIn(scope, SharingStarted.Eagerly, local.snapshot.value)

    /** Invitation en cours (hôte) ou session rejointe (invité) ; nul quand on écoute seul. */
    val joinInfo: StateFlow<JoinInfo?> =
        active.flatMapLatest { it.joinInfo }.stateIn(scope, SharingStarted.Eagerly, null)

    val status: StateFlow<LinkStatus> =
        active.flatMapLatest { it.status }.stateIn(scope, SharingStarted.Eagerly, LinkStatus.Connected)

    private val _listenHere = MutableStateFlow(true)
    /** « Écouter sur ce téléphone » : si faux, on gère la file sans jouer le son ici. */
    val listenHere: StateFlow<Boolean> = _listenHere.asStateFlow()

    init {
        scope.launch {
            val p = prefs.current()
            local.updateMe(Member(p.deviceId, p.name, p.color, isHost = true))
            prefs.profile.collect { if (it.deviceId.isNotEmpty()) local.updateMe(Member(it.deviceId, it.name, it.color, isHost = true)) }
        }
        // La file locale survit au redémarrage de l'app.
        scope.launch {
            local.snapshot.debounce(1_500).collect { s -> withContext(Dispatchers.IO) { persist(s) } }
        }
        // Pendant la lecture rien ne change dans la file : l'endroit est noté régulièrement, au cas où l'app serait tuée.
        scope.launch {
            local.snapshot.map { it.anchor.playing }.distinctUntilChanged().collectLatest { playing ->
                while (playing) {
                    delay(PERSIST_PLAYING_MS)
                    withContext(Dispatchers.IO) { persist(local.snapshot.value) }
                }
            }
        }
        // La voiture peut se brancher en cours de route : ceux qui écoutaient déjà deviennent passagers.
        scope.launch {
            _guest.flatMapLatest { g -> g?.snapshot?.map { it.car }?.distinctUntilChanged()?.drop(1) ?: emptyFlow() }.collect { if (it) sound.inCar() }
        }
        // Le service de premier plan garde le lien réseau en vie tant qu'on est à plusieurs.
        scope.launch {
            combine(joinInfo, guest) { info, g -> info != null || g != null }.distinctUntilChanged().collect { on ->
                val intent = Intent(context, SessionService::class.java)
                if (on) runCatching { context.startForegroundService(intent) }.onFailure { Log.w(TAG, "service", it) }
                else context.stopService(intent)
            }
        }
    }

    /**
     * Passager d'une voiture, une pause (écouteurs débranchés, appel, notification) ne coupe que le son d'ici : la
     * musique est celle de la voiture.
     */
    fun send(cmd: Cmd) {
        when {
            cmd == Cmd.Pause && riding.value -> {
                val heard = _listenHere.value
                setListenHere(false)
                if (heard) muted = true
            }
            // « Lecture » au casque rend ce que la pause a coupé, et rien d'autre : le son du passager reste son choix.
            cmd == Cmd.Resume && muted && riding.value -> setListenHere(true)
            else -> _active.value.send(cmd)
        }
    }

    /** Le son d'ici a été coupé par une pause, chez un passager. */
    @Volatile
    private var muted = false

    /** Vrai chez un passager : la file rejointe est celle d'une voiture. */
    val riding: StateFlow<Boolean> =
        _guest.flatMapLatest { g -> g?.snapshot?.map { it.car } ?: flowOf(false) }.stateIn(scope, SharingStarted.Eagerly, false)

    private val sound = PassengerSound({ _listenHere.value }, ::setListenHere)

    private fun enter(session: ClientSession) {
        // Avant de suivre sa file : pas une seconde de musique ne doit sortir d'un téléphone de passager.
        if (session.snapshot.value.car) sound.inCar()
        _guest.value = session
        _active.value = session
    }

    fun hostNow(): Long = _active.value.hostNow()

    val isHost: Boolean get() = _active.value.isHost

    /** Vrai tant qu'une invitation est ouverte ici ou qu'on est chez quelqu'un. Faux dès le début du départ. */
    val together: Boolean get() = _guest.value != null || local.joinInfo.value != null

    fun setListenHere(value: Boolean) {
        muted = false
        _listenHere.value = value
        local.localPlayback = value
    }

    /** La file de ce téléphone, ou de la session où il est : jamais celle d'un appareil qu'on pilote. */
    val hereSnapshot: SessionSnapshot get() = (if (controlling) local else _active.value).snapshot.value

    /** Vrai pendant qu'on pilote un autre appareil (voir [control]). */
    val controlling: Boolean get() = _active.value is RemoteSession

    /** La valeur de [listenHere] d'avant qu'on pilote un autre appareil. */
    private var heardHere = true

    /** Pilote un autre appareil : sa file s'affiche à la place de la nôtre, et rien ne sort ici. */
    fun control(remote: RemoteSession) {
        if (blocksControl(_guest.value != null, local.snapshot.value.shared, joinInfo.value != null)) return
        if (_active.value !is RemoteSession) heardHere = _listenHere.value
        _listenHere.value = false
        _active.value = remote
    }

    /** Revient à notre propre file. */
    fun stopControl() {
        if (_active.value !is RemoteSession) return
        _active.value = local
        _listenHere.value = heardHere
    }

    /** Ouvre la file en cours à d'autres téléphones ; la musique continue. */
    suspend fun share(kind: TransportKind): JoinInfo = gate.withLock {
        stopControl()
        leaveGuest()
        val p = prefs.current()
        val sessionId = randomToken(8)
        val transport = when (kind) {
            TransportKind.NEARBY -> nearbyHost(context, p.name, sessionId, inCar)
            else -> LanHost()
        }
        val (host, port) = transport.start()
        val info = JoinInfo(sessionId, randomToken(16), p.name, if (kind == TransportKind.NEARBY) kind else TransportKind.LAN, host, port)
        local.share(transport, info)
        // En développement seulement : permet de rejoindre depuis un émulateur sans scanner le QR code.
        if (fr.lulu.unison.BuildConfig.DEBUG) Log.d(TAG, "join=${info.toUri()}")
        info
    }

    @Volatile
    private var inCar = false

    /** Ce téléphone est relié à une voiture, ou son mode voiture est ouvert. */
    fun setInCar(on: Boolean) {
        inCar = on
        local.setInCar(on)
    }

    suspend fun stopSharing() = gate.withLock { local.unshare() }

    /** Rejoint la session de quelqu'un : sa file remplace la nôtre le temps de la session. */
    suspend fun join(info: JoinInfo, over: ClientTransport? = null) =
        connect(info, over ?: if (info.transport == TransportKind.NEARBY) nearbyClient(context) else LanClient())

    /** Demande à entrer chez une personne à proximité, sans son QR code. */
    suspend fun ask(person: NearbyPerson) {
        val key = withContext(Dispatchers.IO) { prefs.guestKey }
        connect(JoinInfo(person.sessionId, "", person.name, TransportKind.NEARBY), nearbyClient(context), key)
    }

    /**
     * Rien ne change ici tant que l'autre n'a pas répondu oui : ni la musique, ni la file, ni ceux qui écoutent avec
     * nous. L'attente se fait hors du verrou : on peut quitter ou inviter entre-temps.
     */
    private suspend fun connect(info: JoinInfo, transport: ClientTransport, key: GuestKey? = null) {
        // Un lien déjà perdu n'a rien à garder, et sa recherche de l'hôte gênerait la nôtre (Nearby n'en accepte qu'une).
        gate.withLock { if (_guest.value?.status?.value.let { it != null && it != LinkStatus.Connected }) leaveGuest() }
        val p = prefs.current()
        val session = try {
            ClientSession.join(transport, info, Member(p.deviceId, p.name, p.color), key)
        } catch (e: Throwable) {
            withContext(NonCancellable) { runCatching { transport.shutdown() } }
            throw e
        }
        var entered = false
        try {
            gate.withLock {
                stopControl()
                leaveGuest()
                local.unshare()
                local.send(Cmd.Pause)
                enter(session)
                entered = true
            }
        } finally {
            // On a renoncé juste après la réponse : l'hôte ne doit pas garder un invité fantôme.
            if (!entered) session.leave()
        }
    }

    /** Quitte la session en cours (invité) ou referme l'invitation (hôte) ; on retrouve sa file. */
    suspend fun leave() = gate.withLock {
        leaveGuest()
        local.unshare()
    }

    /** [leave] pour qui peut disparaître en route : le service s'arrête dès le début du départ, qui doit aller au bout. */
    fun quit(): Job = scope.launch { leave() }

    suspend fun keepQueue() = gate.withLock {
        val guest = _guest.value ?: return@withLock false
        val s = guest.snapshot.value
        if (s.blind != null || s.anchor.item == null || local.snapshot.value.blind != null) return@withLock false
        val anchor = s.anchor.copy(positionMs = s.anchor.positionAt(guest.hostNow()))
        local.take(s.copy(anchor = anchor, history = emptyList()))
        leaveGuest()
        true
    }

    private suspend fun leaveGuest() {
        val g = _guest.value ?: return
        _active.value = local
        _guest.value = null
        sound.left()
        g.leave()
    }

    private fun restore(): SessionSnapshot = runCatching {
        if (!queueFile.exists()) return SessionSnapshot()
        val s = ProtocolJson.decodeFromString(SessionSnapshot.serializer(), queueFile.readText())
        // On reprend là où on s'était arrêté, en pause.
        val position = s.anchor.positionMs
        s.copy(anchor = s.anchor.copy(positionMs = position, hostTimeMs = 0, playing = false), members = emptyList(), blind = null, car = false)
    }.getOrElse { SessionSnapshot() }

    @Synchronized
    private fun persist(s: SessionSnapshot) {
        // Une partie de blind test ne se reprend pas : on garde la file d'avant, pas le titre mystère en cours.
        if (s.blind != null) return
        runCatching {
            val a = s.anchor
            val paused = s.copy(anchor = a.copy(positionMs = a.positionAt(System.currentTimeMillis()), hostTimeMs = 0, playing = false), members = emptyList(), blind = null, car = false)
            val tmp = File(queueFile.parentFile, queueFile.name + ".tmp")
            tmp.writeText(ProtocolJson.encodeToString(SessionSnapshot.serializer(), paused))
            tmp.renameTo(queueFile)
        }
    }

    companion object {
        private const val TAG = "UnisonSession"
        private const val PERSIST_PLAYING_MS = 15_000L

        /**
         * Vrai si [control] refuserait de piloter en ce moment : invité d'une session, à plusieurs, ou invitation en
         * cours. Partagé avec l'appelant (AppGraph) pour qu'il sache quand réessayer plutôt que de ne réagir qu'aux
         * changements de l'appareil visé.
         */
        fun blocksControl(guest: Boolean, shared: Boolean, hasJoinInfo: Boolean) = guest || shared || hasJoinInfo

        /**
         * Vrai si la lecture locale de ce téléphone est vraiment la sienne : ni à plusieurs, ni en blind test, ni
         * invité d'une session, ni simple relais d'un autre appareil (listenHere faux). Utilisé par le contrôle à
         * distance (`Remote.Player.mine`) pour décider s'il peut montrer ou déplacer ce qui joue ici.
         *
         * [controlling] : on pilote un autre appareil, ce qui coupe listenHere ([control]) sans que la file d'ici cesse
         * d'être la nôtre ; sans ça, on ne pourrait plus revenir ici ni passer à un autre appareil.
         */
        fun playsLocally(shared: Boolean, blindTest: Boolean, guest: Boolean, listenHere: Boolean, controlling: Boolean = false) =
            !shared && !blindTest && !guest && (listenHere || controlling)
    }
}

/** Une suite de lettres et de chiffres impossible à deviner. */
internal fun randomToken(len: Int): String {
    val alphabet = "abcdefghijkmnpqrstuvwxyz23456789"
    val r = SecureRandom()
    return (1..len).map { alphabet[r.nextInt(alphabet.length)] }.joinToString("")
}
