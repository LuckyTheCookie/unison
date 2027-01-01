package fr.lulu.unison.friends

import fr.lulu.unison.R
import fr.lulu.unison.account.Account
import fr.lulu.unison.account.Backend
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.library.Recommend
import fr.lulu.unison.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** Une fiche telle que le serveur la garde. [taste] est null quand la personne ne partage pas ses goûts. */
@Serializable
data class Card(
    val userId: String, val name: String, val color: Int,
    val taste: Taste? = null,
    /** Les goûts d'avant le dernier jour où ils ont changé ([day], date UTC). */
    val previous: Taste? = null,
    val day: String = "", val updatedAt: String = "",
) {
    /** Les goûts tels qu'ils étaient avant [today] : les mêmes toute la journée, pour les deux téléphones. */
    fun settled(today: LocalDate): Taste? = if (previous != null && day == today.toString()) previous else taste
}

@Serializable
data class Friend(val id: String, val name: String, val color: Int, val card: Card? = null)

/** Un toc accepté ici, dont l'amitié n'existe pas encore : compte absent, réseau absent, ou l'autre n'a pas encore envoyé le code. */
@Serializable
data class PendingFriend(
    val code: String, val name: String, val color: Int, val at: Long,
    /** Le compte connecté au moment du toc ; vide si aucun. Le code ne part pas d'un autre compte. */
    val owner: String = "",
    /** Le serveur a déjà ce code : il n'attend plus que l'autre personne. */
    val sent: Boolean = false,
)

data class FriendsUi(val busy: Boolean = false, val error: String? = null)

/** Ce que ce téléphone peut dire de la personne connectée ; calculé à la demande. */
interface FriendsMe {
    suspend fun name(): String
    suspend fun color(): Int
    suspend fun taste(): Taste
}

/**
 * Les amis du compte Unison et leurs fiches. Le serveur ne reçoit qu'une fiche (voir [Taste]), une fois par jour
 * (ou après une réaction dans un mix), et seulement une fois qu'on a au moins un ami.
 */
class Friends(
    private val file: File,
    private val account: Account,
    private val http: OkHttpClient,
    private val me: FriendsMe,
    private val reactions: Reactions,
    private val restUrl: String = "${Backend.URL}/rest/v1",
    private val key: String = Backend.KEY,
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Serializable
    data class State(
        val userId: String = "",
        val friends: List<Friend> = emptyList(),
        val pending: List<PendingFriend> = emptyList(),
        /** Ma fiche, telle que le serveur la donne à mes amis. */
        val mine: Card? = null,
        /** « Partager mes goûts avec mes amis ». */
        val sharing: Boolean = true,
        /** Le réglage a changé ici et le serveur ne le sait pas encore. */
        val sharingDirty: Boolean = false,
        /** L'explication de ce que voient les amis a été lue. */
        val explained: Boolean = false,
        val fetchedAt: Long = 0,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private val _state = MutableStateFlow(runCatching { json.decodeFromString<State>(file.readText()) }.getOrDefault(State()))
    val state: StateFlow<State> = _state.asStateFlow()
    private val _ui = MutableStateFlow(FriendsUi())
    val ui: StateFlow<FriendsUi> = _ui.asStateFlow()

    private val joined = java.util.concurrent.ConcurrentHashMap<String, String>()
    /** L'ami qu'un toc de ce lancement a donné. */
    fun joined(code: String): String? = joined[code]

    /** Les fiches ont été relues depuis minuit (UTC) : le mix du jour ne bougera plus. */
    val freshToday: Boolean get() = DuoMix.today(_state.value.fetchedAt) == DuoMix.today(now())

    val signedIn: Boolean get() = account.session.value != null

    fun explained() = save { it.copy(explained = true) }

    /** On a appuyé sur « Ajouter ». Le code reste ici jusqu'à ce que l'amitié existe, ou qu'il expire. */
    suspend fun add(code: String, name: String, color: Int) {
        val owner = account.session.value?.userId.orEmpty()
        save { s -> s.copy(pending = s.pending.filterNot { it.code == code } + PendingFriend(code, name.take(40), color, now(), owner)) }
        sync()
    }

    fun forgetPending(code: String) = save { s -> s.copy(pending = s.pending.filterNot { it.code == code }) }

    /** L'amitié s'arrête des deux côtés. Renvoie faux si le serveur n'a pas pu être joint. */
    suspend fun remove(id: String): Boolean = attempt { token, user ->
        val (a, b) = if (user < id) user to id else id to user
        execute(request(token, "friendships", listOf("a" to "eq.$a", "b" to "eq.$b")).delete().build())
        save { s -> s.copy(friends = s.friends.filterNot { it.id == id }) }
        // Plus personne à qui la montrer : la fiche ne reste pas sur le serveur.
        if (_state.value.friends.isEmpty()) dropCard(token, user)
    }

    /** Coupé, les goûts sont effacés du serveur ; le nom reste, pour que les amis sachent qui c'est. */
    suspend fun setSharing(on: Boolean) {
        save { it.copy(sharing = on, sharingDirty = true) }
        sync(force = true)
    }

    /** Compte déconnecté : ses amis ne restent pas sur le téléphone. Les codes pas encore envoyés, si. */
    fun signedOut() = save { if (it.userId.isEmpty()) it else State(pending = it.pending, explained = it.explained) }

    /** Envoie ce qui attend et relit les fiches des amis. [force] : même si la fiche est déjà partie aujourd'hui. */
    suspend fun sync(force: Boolean = false): Boolean = attempt { token, user ->
        val s = _state.value
        if (s.userId != user) save { State(user, pending = it.pending, sharing = it.sharing, sharingDirty = it.sharingDirty, explained = it.explained) }
        join(token, user)
        fetch(token, user)
        push(token, user, force)
    }

    /** Un nouveau toc attend que l'autre envoie son code : on ne relit que ça. Renvoie vrai quand il n'attend plus rien. */
    suspend fun poll(code: String): Boolean {
        val before = _state.value.pending.firstOrNull { it.code == code } ?: return true
        attempt { token, user ->
            join(token, user)
            if (_state.value.pending.none { it.code == before.code }) { fetch(token, user); push(token, user, false) }
        }
        return _state.value.pending.none { it.code == code }
    }

    /** Les favoris que l'on partage, et seulement ceux-là ; null si le serveur ne répond pas. */
    suspend fun commonFavorites(id: String): List<Track>? {
        var found: List<Track>? = null
        attempt { token, _ ->
            val body = post(token, "rpc/common_favorites", emptyList(), buildJsonObject { put("friend", id) }.toString())
            found = json.parseToJsonElement(body).jsonArray.map { it.jsonObject }.map {
                Track(it.string("track_id"), it.string("title"), it.string("artist"), it.string("album"), it.string("cover"), it["duration_ms"]?.jsonPrimitive?.longOrNull ?: 0)
            }
        }
        return found
    }

    /** Le mix du jour avec [friend] ; vide si l'une des deux fiches manque. */
    fun mix(friend: Friend): List<MixTrack> {
        val s = _state.value
        val day = DuoMix.today(now())
        val mine = s.mine?.settled(day) ?: return emptyList()
        val theirs = friend.card?.settled(day) ?: return emptyList()
        return DuoMix.of(listOf(DuoMix.Member(s.userId, mine), DuoMix.Member(friend.id, theirs)), day)
    }

    // --- Serveur ---

    private suspend fun join(token: String, user: String) {
        for (p in _state.value.pending) {
            if (now() - p.at > PENDING_MS) { forgetPending(p.code); continue }
            if (p.owner.isNotEmpty() && p.owner != user) continue
            val answer = try {
                json.parseToJsonElement(post(token, "rpc/friend_join", emptyList(), buildJsonObject { put("code", p.code) }.toString()))
            } catch (e: Refused) {
                // Code expiré ou déjà pris par deux autres comptes : il ne servira plus.
                if (e.sqlState == "22023") { forgetPending(p.code); continue }
                if (e.sqlState == "54000") { _ui.update { it.copy(error = tr(R.string.friends_too_many)) }; continue }
                throw e
            }
            val id = if (answer is JsonNull) null else answer.jsonPrimitive.contentOrNull
            if (id != null) joined[p.code] = id
            save { s ->
                if (id == null) s.copy(pending = s.pending.map { if (it.code == p.code) it.copy(sent = true, owner = user) else it })
                else s.copy(
                    pending = s.pending.filterNot { it.code == p.code },
                    friends = if (s.friends.any { it.id == id }) s.friends else s.friends + Friend(id, p.name, p.color),
                )
            }
        }
    }

    private fun fetch(token: String, user: String) {
        val ids = get(token, "friendships", listOf("select" to "a,b", "order" to "created_at")).map { r -> r.string("a").let { if (it == user) r.string("b") else it } }
        val s = _state.value
        val known = s.friends.associateBy { it.id }
        // Les fiches déjà là ne reviennent que si elles ont changé.
        val fresh = ids.filter { known[it]?.card == null }
        // La mienne se suit à part : envoyée après la dernière lecture, elle cacherait celle d'un ami changée entre-temps.
        fun newer(than: String?) = than?.ifEmpty { null }?.let { "updated_at.gt.\"$it\"" }
        val wanted = listOfNotNull(
            newer(s.friends.mapNotNull { it.card?.updatedAt }.maxOrNull())?.let { "and(user_id.neq.$user,$it)" },
            newer(s.mine?.updatedAt)?.let { "and(user_id.eq.$user,$it)" },
            (fresh + if (s.mine == null) listOf(user) else emptyList()).ifEmpty { null }?.let { "user_id.in.(${it.joinToString(",")})" },
        )
        val cards = if (ids.isEmpty() && s.pending.isEmpty()) emptyMap()
        else get(token, "friend_cards", listOf("select" to "*", "or" to "(${wanted.joinToString(",")})")).map(::card).associateBy { it.userId }
        save { old ->
            old.copy(
                friends = ids.map { id ->
                    val card = cards[id] ?: known[id]?.card
                    Friend(id, card?.name ?: known[id]?.name ?: "?", card?.color ?: known[id]?.color ?: 0, card)
                },
                mine = cards[user] ?: old.mine, fetchedAt = now(),
            )
        }
        cards[user]?.taste?.let(reactions::adopt)
    }

    private suspend fun push(token: String, user: String, force: Boolean) {
        val s = _state.value
        val waiting = s.pending.any { it.sent && it.owner == user }
        if (s.friends.isEmpty() && !waiting) return if (s.mine != null) dropCard(token, user) else Unit
        val name = me.name().trim().take(40).ifEmpty { "?" }
        val color = me.color()
        // Réglage changé sur un autre appareil : c'est le compte qui dit vrai, sauf si on vient d'y toucher ici.
        if (!s.sharingDirty && s.mine != null && (s.mine.taste != null) != s.sharing) save { it.copy(sharing = s.mine.taste != null) }
        val sharing = _state.value.sharing
        val today = DuoMix.today(now()).toString()
        val same = s.mine != null && s.mine.name == name && s.mine.color == color
        val taste = when {
            !sharing -> null
            // La fiche du jour est déjà partie : la suite attendra demain. Sauf une réaction, qui doit compter dès demain.
            s.mine?.taste != null && s.mine.day == today && !force && !reacted(s.mine.taste) -> s.mine.taste
            else -> me.taste().takeIf { !it.isEmpty } ?: s.mine?.taste ?: Taste()
        }
        if (same && s.mine.taste == taste) return save { it.copy(sharingDirty = false) }
        val row = buildJsonObject { put("name", name); put("color", color); put("taste", taste?.toJson() ?: JsonNull) }
        val back = post(token, "friend_cards", listOf("on_conflict" to "user_id"), "[$row]", "resolution=merge-duplicates,return=representation")
        val mine = json.parseToJsonElement(back).jsonArray.firstOrNull()?.jsonObject?.let(::card)
        save { it.copy(mine = mine ?: it.mine, sharingDirty = false) }
    }

    private fun reacted(taste: Taste) =
        reactions.state.value.let { it.likedKeys != taste.likes.toSet() || it.excludedKeys != taste.excluded.toSet() }

    private fun dropCard(token: String, user: String) {
        execute(request(token, "friend_cards", listOf("user_id" to "eq.$user")).delete().build())
        save { it.copy(mine = null) }
    }

    private fun card(o: JsonObject) = Card(
        o.string("user_id"), o.string("name").take(40).ifBlank { "?" }, o["color"]?.jsonPrimitive?.intOrNull ?: 0,
        Taste.parse(o["taste"] as? JsonObject), Taste.parse(o["previous"] as? JsonObject), o.string("day"), o.string("updated_at"),
    )

    // --- Requêtes ---

    /** Lance [block] si un compte est connecté ; renvoie vrai s'il est allé au bout. */
    private suspend fun attempt(block: suspend (token: String, user: String) -> Unit): Boolean = lock.withLock {
        val user = account.session.value?.userId ?: return@withLock false
        _ui.value = FriendsUi(busy = true)
        try {
            withContext(Dispatchers.IO) { block(account.accessToken() ?: throw IOException("pas de jeton"), user) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            _ui.update { it.copy(error = tr(R.string.cant_reach_the_server_check_your)) }
            false
        } catch (e: Exception) {
            _ui.update { it.copy(error = tr(R.string.friends_server_refused)) }
            false
        } finally {
            _ui.update { it.copy(busy = false) }
        }
    }

    private fun save(change: (State) -> State) {
        _state.update(change)
        runCatching {
            synchronized(file) {
                val tmp = File(file.absoluteFile.parentFile, "${file.name}.tmp")
                tmp.writeText(json.encodeToString(State.serializer(), _state.value))
                tmp.renameTo(file)
            }
        }
    }

    private fun JsonObject.string(name: String) = runCatching { this[name]?.jsonPrimitive?.contentOrNull }.getOrNull().orEmpty()

    private fun request(token: String, path: String, query: List<Pair<String, String>>): Request.Builder {
        val url = "$restUrl/$path".toHttpUrl().newBuilder().apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        return Request.Builder().url(url).header("apikey", key).header("Authorization", "Bearer $token")
    }

    private fun get(token: String, path: String, query: List<Pair<String, String>>): List<JsonObject> =
        json.parseToJsonElement(execute(request(token, path, query).build())).jsonArray.map { it.jsonObject }

    private fun post(token: String, path: String, query: List<Pair<String, String>>, body: String, prefer: String? = null): String =
        execute(request(token, path, query).apply { if (prefer != null) header("Prefer", prefer) }.post(body.toRequestBody("application/json".toMediaType())).build())

    private fun execute(request: Request): String = http.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Refused(response.code, runCatching { json.parseToJsonElement(body).jsonObject.string("code") }.getOrDefault(""))
        body
    }

    private class Refused(code: Int, val sqlState: String) : IllegalStateException("amis : $code $sqlState")

    companion object {
        /** Comme sur le serveur. */
        const val PENDING_MS = 7L * 86_400_000
    }
}

/** Les titres qu'on a déjà, sous toutes leurs versions. */
fun knownSongs(tracks: Collection<Track>): Set<String> = tracks.mapTo(HashSet()) { Recommend.songKey(it) }
