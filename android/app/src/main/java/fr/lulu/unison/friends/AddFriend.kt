package fr.lulu.unison.friends

import fr.lulu.unison.model.Track
import fr.lulu.unison.tap.SimulatedFriend
import fr.lulu.unison.tap.TapCenter
import fr.lulu.unison.tap.TapPerson
import fr.lulu.unison.tap.TapSession
import fr.lulu.unison.tap.TapState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Ce que l'écran « Ajouter un ami » montre. */
data class AddFriendUi(
    val tap: TapState = TapState.Searching,
    /** L'instant du toc sur l'horloge de ce téléphone (voir [TapCenter.now]) : tout ce qui suit en part. */
    val touchedAt: Long = 0,
    /** Ma couleur dans l'animation ; l'autre téléphone a la sienne. */
    val rose: Boolean = true,
    /** Mes pochettes, et celles de l'autre. */
    val mine: List<String> = emptyList(),
    val covers: List<String> = emptyList(),
    val result: Result? = null,
    val answer: Answer = Answer.None,
    /** Identifiant de l'ami sur le serveur, une fois l'amitié créée. */
    val friendId: String? = null,
) {
    data class Result(val person: TapPerson, val affinity: Affinity, val suggestions: List<Track>)

    enum class Answer { None, Declined, Waiting, Refused, Friends }
}

/** Un toc de bout en bout : la rencontre, le score, puis l'ajout accepté des deux côtés. */
class AddFriend(
    private val scope: CoroutineScope,
    private val center: TapCenter,
    private val source: TasteSource,
    private val friends: Friends,
    /** Menu développeur : Léa, qui n'existe pas. Rien ne part sur le serveur. */
    private val simulated: Boolean,
) {
    private val _ui = MutableStateFlow(AddFriendUi())
    val ui: StateFlow<AddFriendUi> = _ui.asStateFlow()
    private var running: Job? = null
    private var session: TapSession? = null

    /** Cherche un téléphone ; à rappeler pour recommencer. */
    fun start() {
        val before = running
        before?.cancel()
        _ui.value = AddFriendUi()
        running = scope.launch {
            before?.join()
            val me = source.ForTap(this)
            val s = if (simulated) simulatedFriend(me).let { lea -> lea.start(this); center.session(me, lea) } else center.session(me)
            session = s
            launch { watch(s, me) }
            launch { val mine = me.covers(); _ui.update { it.copy(mine = mine) } }
            s.run()
        }
    }

    fun stop() {
        running?.cancel()
        running = null
        session = null
    }

    private suspend fun watch(s: TapSession, me: TasteSource.ForTap) {
        s.state.collect { state ->
            _ui.update { ui ->
                val near = state as? TapState.Near
                val touched = state as? TapState.Touched
                ui.copy(
                    tap = state,
                    rose = near?.rose ?: ui.rose,
                    touchedAt = if (touched != null && ui.touchedAt == 0L) s.touchedAt else ui.touchedAt,
                    covers = (touched?.covers ?: near?.covers)?.ifEmpty { null } ?: ui.covers,
                )
            }
            val touched = state as? TapState.Touched ?: return@collect
            val person = touched.person
            if (person != null && _ui.value.result == null) {
                val mine = me.taste()
                val theirs = Taste.parse(person.taste) ?: Taste()
                val affinity = Affinity.of(mine, theirs, me.prints(touched.code), SongPrints.decode(person.prints))
                val tracks = DuoMix.discoveries(theirs, mine, source.known(), 3)
                _ui.update { it.copy(result = AddFriendUi.Result(person, affinity, tracks)) }
            }
            touched.theirs?.let { theirs -> if (_ui.value.answer == AddFriendUi.Answer.Waiting) settle(theirs) }
        }
    }

    fun accept() {
        val touched = _ui.value.tap as? TapState.Touched ?: return
        val person = _ui.value.result?.person ?: return
        if (_ui.value.answer != AddFriendUi.Answer.None) return
        _ui.update { it.copy(answer = AddFriendUi.Answer.Waiting) }
        session?.answer(true)
        touched.theirs?.let(::settle)
        // Hors de la page : l'ajout doit aboutir même si on la quitte tout de suite.
        if (!simulated) scope.launch {
            friends.add(touched.code, person.name, person.color)
            // L'autre appuie quelques secondes avant ou après : on redemande vite d'abord, puis de moins en moins.
            var told = false
            for (wait in RETRIES) {
                if (friends.state.value.pending.none { it.code == touched.code }) break
                if (told) delay(wait)
                else if (withTimeoutOrNull(wait) { _ui.first { it.answer == AddFriendUi.Answer.Friends } } != null) { told = true; delay(NOW_MS) }
                friends.poll(touched.code)
            }
            val id = friends.joined(touched.code) ?: return@launch
            _ui.update { if ((it.tap as? TapState.Touched)?.code == touched.code) it.copy(answer = AddFriendUi.Answer.Friends, friendId = id) else it }
        }
    }

    fun decline() {
        if (_ui.value.answer != AddFriendUi.Answer.None) return
        session?.answer(false)
        _ui.update { it.copy(answer = AddFriendUi.Answer.Declined) }
    }

    private fun settle(theirs: Boolean) {
        // Sans son accord, son code n'arrivera jamais.
        if (!theirs) (_ui.value.tap as? TapState.Touched)?.let { friends.forgetPending(it.code) }
        _ui.update { it.copy(answer = if (theirs) AddFriendUi.Answer.Friends else AddFriendUi.Answer.Refused) }
    }

    /** Léa aime une partie de ce qu'on écoute ici, et quelques artistes à elle. */
    private suspend fun simulatedFriend(me: TasteSource.ForTap) = SimulatedFriend(
        person = { code ->
            val mine = me.taste()
            val own = listOf("Angèle", "Phoenix", "Air", "Christine and the Queens", "M83", "Polo & Pan")
            val taste = mine.copy(
                artists = mine.artists.filterIndexed { i, _ -> i % 3 == 0 } + own.mapIndexed { i, n -> TasteArtist(n, 900 - i * 90) },
                tracks = mine.tracks.filterIndexed { i, _ -> i % 2 == 0 }, likes = emptyList(), excluded = emptyList(),
            )
            TapPerson("Léa", LEA, taste.toJson(), SongPrints.of(taste.tracks.map { Reactions.trackKey(it.toTrack()) } + List(60) { "léa $it" }, code).encode())
        },
        covers = me.covers().shuffled().take(6), now = center::now,
    )

    private companion object {
        val RETRIES = listOf(2_000L, 3_000L, 5_000L, 8_000L, 13_000L, 21_000L, 34_000L)
        /** Le temps que le code de l'autre arrive au serveur. */
        const val NOW_MS = 700L
        const val LEA = 0xFFE0609F.toInt()
    }
}
