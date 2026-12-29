package fr.lulu.unison.session

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest

/** Quelqu'un à proximité demande à entrer, sans avoir scanné le QR code. */
data class JoinRequest(val id: String, val name: String, val color: Int)

/** Les personnes que l'hôte laisse entrer sans demander. On n'en garde que des empreintes. */
interface TrustedGuests {
    suspend fun knows(print: String): Boolean
    suspend fun trust(print: String)

    companion object {
        val None = object : TrustedGuests {
            override suspend fun knows(print: String) = false
            override suspend fun trust(print: String) = Unit
        }
    }
}

/**
 * La porte d'une session ouverte aux personnes à proximité : sans le secret du QR code, il faut l'accord de l'hôte.
 * L'identifiant d'un téléphone est connu de toute la session : seule sa clé le fait reconnaître la fois d'après, une fois
 * qu'il a prouvé qu'elle est à lui (voir [GuestKey]).
 */
class JoinRequests(private val trusted: TrustedGuests, private val now: () -> Long = System::currentTimeMillis) {
    private class Waiting(val request: JoinRequest, val answer: CompletableDeferred<Answer>)
    private data class Answer(val accept: Boolean, val always: Boolean)

    private val waiting = MutableStateFlow<List<Waiting>>(emptyList())
    private val _list = MutableStateFlow<List<JoinRequest>>(emptyList())
    /** Les demandes en attente, la plus ancienne d'abord. */
    val list: StateFlow<List<JoinRequest>> = _list.asStateFlow()

    private val refusedAt = HashMap<String, Long>()

    private fun print(key: String) = key.takeIf { it.length >= MIN_KEY }?.let(::fingerprint)

    /** L'hôte laisse déjà entrer le téléphone à qui appartient cette clé publique. */
    suspend fun trusts(key: String): Boolean = print(key)?.let { trusted.knows(it) } ?: false

    /** Vrai si la personne peut entrer ; attend la réponse de l'hôte, sauf si elle a [proven] être de confiance. */
    suspend fun admit(request: JoinRequest, key: String, proven: Boolean = false): Boolean {
        if (proven) return true
        val print = print(key)
        val refused = synchronized(refusedAt) { refusedAt[request.id] }
        if (refused != null && now() - refused < QUIET_MS) return false
        val mine = Waiting(request, CompletableDeferred())
        // Une seule demande par téléphone, et pas plus de quelques-unes à la fois : l'hôte n'est pas submergé.
        var added = false
        waiting.update { l ->
            added = l.size < MAX && l.none { it.request.id == request.id }
            if (added) l + mine else l
        }
        if (!added) return false
        publish()
        try {
            val answer = withTimeoutOrNull(WAIT_MS) { mine.answer.await() } ?: return false
            if (!answer.accept) synchronized(refusedAt) { refusedAt[request.id] = now() }
            else if (answer.always && print != null) trusted.trust(print)
            return answer.accept
        } finally {
            waiting.update { l -> l - mine }
            publish()
        }
    }

    /** Réponse de l'hôte ; [always] : laisser entrer ce téléphone directement la prochaine fois. */
    fun answer(id: String, accept: Boolean, always: Boolean = false) {
        waiting.value.firstOrNull { it.request.id == id }?.answer?.complete(Answer(accept, always))
    }

    private fun publish() { _list.value = waiting.value.map { it.request } }

    companion object {
        const val WAIT_MS = 60_000L
        private const val QUIET_MS = 30_000L
        private const val MAX = 5
        private const val MIN_KEY = 32

        fun fingerprint(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
