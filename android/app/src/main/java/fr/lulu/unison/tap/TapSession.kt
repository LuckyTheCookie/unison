package fr.lulu.unison.tap

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

sealed interface TapState {
    /** Personne à portée. */
    data object Searching : TapState
    /** Un téléphone approche. [ready] : relié, il ne manque plus que le toc. */
    data class Near(
        val closeness: Float, val covers: List<String>, val ready: Boolean,
        /** Une couleur chacun : vrai sur un seul des deux téléphones. */
        val rose: Boolean = true,
    ) : TapState
    /** Toc ! [person] arrive un instant après. */
    data class Touched(
        val covers: List<String>, val person: TapPerson? = null, val code: String,
        /** Ce que l'autre a répondu ; null tant qu'il n'a pas choisi. */
        val theirs: Boolean? = null,
    ) : TapState
    data class Failed(val reason: Reason, val message: String? = null) : TapState

    enum class Reason { RADIO, LOST }
}

/** Ce qu'on donne à l'autre téléphone. */
interface TapMe {
    /** Quelques pochettes, données avant le toc. */
    suspend fun covers(): List<String>
    /** Nom et goûts, donnés après le toc. [code] sale les empreintes des titres. */
    suspend fun person(code: String): TapPerson
}

/** Ce que voit l'écran de mesure du menu développeur. */
data class TapTrace(
    val peers: Map<String, Float> = emptyMap(),
    val linked: Set<String> = emptySet(),
    val rttMs: Long = -1,
    val shocks: Int = 0,
    val theirShocks: Int = 0,
    val lastStrength: Float = 0f,
    /** L'écart entre nos deux derniers chocs, même s'ils ne concordent pas. */
    val lastGapMs: Long? = null,
    val linkMs: Long? = null,
)

/**
 * Un toc, de la recherche à la réponse. Ne connaît ni le Bluetooth ni les capteurs, seulement [radio] et [shocks] :
 * les tests et l'ami simulé suivent donc exactement le même chemin.
 */
class TapSession(
    private val radio: TapRadio,
    private val shocks: Flow<Shock>,
    private val me: TapMe,
    private val tuning: () -> TapTuning = { TapTuning() },
    /** Même horloge que [Shock.at]. */
    private val now: () -> Long,
) {
    private val _state = MutableStateFlow<TapState>(TapState.Searching)
    val state: StateFlow<TapState> = _state.asStateFlow()
    private val _trace = MutableStateFlow(TapTrace())
    val trace: StateFlow<TapTrace> = _trace.asStateFlow()

    private class Peer(val id: String, var rssi: Float, var seenAt: Long, val firstAt: Long) {
        var link: TapLink? = null
        var covers: List<String> = emptyList()
        var dialing: Job? = null
        var retryAt = 0L
    }

    // Tout l'état ci-dessous n'est touché que depuis [confined], un fil à la fois.
    private val confined = Dispatchers.Default.limitedParallelism(1)
    private val peers = HashMap<String, Peer>()
    private val matcher = TapMatcher { tuning().windowMs }
    private var lastMine: Shock? = null
    private var chosen: Peer? = null
    private val toc = CompletableDeferred<Peer>()
    private val readers = HashMap<TapLink, Job>()
    /** L'heure du choc qui a compté ; elle désigne le même instant sur les deux téléphones. */
    @Volatile var touchedAt = 0L
        private set
    private lateinit var outer: CoroutineScope
    private val person = CompletableDeferred<TapPerson>()
    private val answer = CompletableDeferred<Boolean>()

    /** « Ajouter » ou « Pas maintenant ». */
    fun answer(add: Boolean) { answer.complete(add) }

    /** Tourne jusqu'à ce qu'on l'annule, ou que le toc soit fini. */
    suspend fun run() = withContext(confined) {
        try {
            radio.start()
            coroutineScope {
                outer = this
                val search = launch { search() }
                val touched = launch { shocks.collect(::onShock) }
                val ticks = launch { while (true) { tick(); delay(TICK_MS) } }
                val touchedPeer = toc.await()
                search.cancel(); touched.cancel(); ticks.cancel()
                finish(touchedPeer)
                peers.values.forEach { it.dialing?.cancel() }
                readers.values.forEach { it.cancel() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TapException) {
            _state.value = TapState.Failed(TapState.Reason.RADIO, e.message)
        } finally {
            radio.stop()
            peers.values.forEach { it.link?.close() }
        }
    }

    private suspend fun search() = coroutineScope {
        launch {
            radio.sightings.collect { s ->
                if (s.id == radio.id) return@collect
                val at = now()
                val p = peers.getOrPut(s.id) { Peer(s.id, s.rssi.toFloat(), at, at) }
                // Le signal saute beaucoup d'une mesure à l'autre.
                p.rssi += (s.rssi - p.rssi) * SMOOTH
                p.seenAt = at
            }
        }
        for (wire in radio.accepted) outer.launch { link(wire, dialed = false) }
    }

    private fun tick() {
        if (chosen != null) return
        val at = now()
        peers.values.removeAll { it.link == null && it.dialing?.isActive != true && at - it.seenAt > GONE_MS }
        val reach = tuning().reach
        for (p in peers.values) {
            if (p.link != null || p.dialing?.isActive == true || p.rssi < reach || at < p.retryAt) continue
            // Un seul des deux appelle, sinon deux liens se croisent. L'autre s'y met si rien ne vient : il est
            // peut-être le seul à capter l'annonce.
            if (radio.id > p.id && at - p.firstAt < BACKUP_DIAL_MS) continue
            p.dialing = outer.launch {
                val started = now()
                val wire = try {
                    withTimeoutOrNull(DIAL_MS) { radio.dial(p.id) }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
                p.retryAt = now() + RETRY_MS
                if (wire != null && link(wire, dialed = true)) _trace.update { it.copy(linkMs = now() - started) }
            }
        }
        val near = nearest()
        _state.value = if (near == null) TapState.Searching
        else TapState.Near(TapTuning.closeness(near.rssi, reach), near.covers, near.link != null, rose = radio.id < near.id)
        _trace.update { t ->
            t.copy(peers = peers.mapValues { it.value.rssi }, linked = peers.values.filter { it.link != null }.map { it.id }.toSet(), rttMs = near?.link?.clock?.rttMs ?: -1)
        }
    }

    private fun nearest(): Peer? = peers.values.filter { it.link != null || it.rssi >= tuning().reach }
        .maxWithOrNull(compareBy<Peer> { it.link != null }.thenBy { it.rssi })

    /** Se présente sur [wire] puis le garde ouvert ; faux si le lien n'a pas servi. */
    private suspend fun link(wire: TapWire, dialed: Boolean): Boolean {
        val link = try {
            withTimeout(HELLO_MS) { TapLink.open(wire, radio.id, dialed) }
        } catch (e: Exception) {
            wire.close()
            if (e is CancellationException && !kotlin.coroutines.coroutineContext.isActive) throw e
            return false
        }
        val at = now()
        val p = peers.getOrPut(link.peer) { Peer(link.peer, tuning().reach.toFloat(), at, at) }
        val old = p.link
        if (old != null) {
            // Deux liens se sont croisés : les deux téléphones gardent celui qu'a ouvert le plus petit numéro.
            val keepNew = link.dialed == (radio.id < link.peer) && old.dialed != link.dialed
            if (!keepNew || chosen != null) { link.close(); return false }
            readers.remove(old)?.cancel()
            old.close()
        }
        if (chosen != null && chosen !== p) { link.close(); return false }
        p.link = link
        readers[link] = outer.launch { read(p, link) }
        return true
    }

    private suspend fun read(p: Peer, link: TapLink) = coroutineScope {
        val pings = launch {
            try {
                link.send(TapMessage.Covers(me.covers()))
                // Quelques mesures rapprochées suffisent à caler les horloges, puis on entretient.
                var n = 0
                while (true) { link.send(TapMessage.Ping(now())); delay(if (n++ < 6) 120 else 1_500) }
            } catch (e: java.io.IOException) { /* la lecture s'arrête aussi */ }
        }
        try {
            link.messages.collect { m -> onMessage(p, link, m) }
        } finally {
            pings.cancel()
        }
        if (p.link === link) {
            p.link = null
            p.covers = emptyList()
            matcher.forget(p.id)
            p.retryAt = now() + RETRY_MS
        }
        link.close()
        readers.remove(link)
    }

    private suspend fun onMessage(p: Peer, link: TapLink, m: TapMessage) {
        when (m) {
            is TapMessage.Ping -> say(link, TapMessage.Pong(m.t, now()))
            is TapMessage.Pong -> link.clock.addSample(m.t, m.at, now())
            is TapMessage.Covers -> p.covers = m.urls.filter(Covers::trusted).take(Covers.MAX)
            is TapMessage.Shock -> {
                // Sans horloge calée, on ne peut pas dire quand c'était.
                if (link.clock.rttMs < 0) return
                val at = m.at - link.clock.offsetMs
                _trace.update { t -> t.copy(theirShocks = t.theirShocks + 1, lastGapMs = lastMine?.let { at - it.at }) }
                matched(matcher.theirs(TapMatcher.Remote(p.id, at, link.clock.rttMs / 2, p.rssi)))
            }
            // L'autre a reconnu notre choc : on le croit si on vient bien d'en sentir un.
            TapMessage.Match -> if (chosen == null && lastMine?.let { now() - it.at < TRUST_MS } == true) choose(p)
            is TapMessage.Person -> if (chosen === p) person.complete(m.person.copy(name = m.person.name.trim().take(24).ifEmpty { "?" }))
            is TapMessage.Answer -> _state.update { s -> if (s is TapState.Touched && chosen === p) s.copy(theirs = m.add) else s }
        }
    }

    private suspend fun onShock(s: Shock) {
        lastMine = s
        _trace.update { it.copy(shocks = it.shocks + 1, lastStrength = s.strength) }
        val match = matcher.mine(s)
        for (p in peers.values.toList()) p.link?.let { say(it, TapMessage.Shock(s.at)) }
        matched(match)
    }

    private suspend fun matched(m: TapMatcher.Match?) {
        if (m == null || chosen != null) return
        val p = peers[m.peer]?.takeIf { it.link != null } ?: return
        choose(p)
        p.link?.let { say(it, TapMessage.Match) }
    }

    private fun choose(p: Peer) {
        val link = p.link ?: return
        chosen = p
        touchedAt = lastMine?.at ?: now()
        _state.value = TapState.Touched(p.covers, code = link.code)
        toc.complete(p)
    }

    private suspend fun finish(p: Peer) = coroutineScope {
        val link = p.link ?: return@coroutineScope lost()
        peers.values.filter { it !== p }.forEach { it.link?.close() }
        val sending = launch { say(link, TapMessage.Person(me.person(link.code))) }
        val got = withTimeoutOrNull(PERSON_MS) { person.await() }
        if (got == null) { sending.cancel(); return@coroutineScope lost() }
        _state.update { if (it is TapState.Touched) it.copy(person = got) else it }
        // Même si l'autre range son téléphone, notre réponse reste à donner : le code, lui, est déjà connu des deux.
        say(link, TapMessage.Answer(answer.await()))
        delay(LINGER_MS)
    }

    private fun lost() { _state.value = TapState.Failed(TapState.Reason.LOST) }

    private suspend fun say(link: TapLink, m: TapMessage) {
        try { link.send(m) } catch (e: java.io.IOException) { link.close() }
    }

    private companion object {
        const val TICK_MS = 100L
        const val SMOOTH = 0.35f
        const val GONE_MS = 4_000L
        const val BACKUP_DIAL_MS = 2_500L
        const val DIAL_MS = 6_000L
        const val RETRY_MS = 800L
        const val HELLO_MS = 5_000L
        const val TRUST_MS = 1_500L
        const val PERSON_MS = 8_000L
        /** Le temps que la réponse arrive et que celle de l'autre soit lue. */
        const val LINGER_MS = 60_000L
    }
}

/** Les pochettes reçues d'un autre : seulement chez les hébergeurs connus, pour qu'une adresse piégée ne nous trahisse pas. */
object Covers {
    const val MAX = 12
    private val hosts = listOf("googleusercontent.com", "ytimg.com", "ggpht.com", "dzcdn.net", "mzstatic.com")

    fun trusted(url: String): Boolean {
        if (url.length > 600 || !url.startsWith("https://")) return false
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return false
        return hosts.any { host == it || host.endsWith(".$it") }
    }
}
