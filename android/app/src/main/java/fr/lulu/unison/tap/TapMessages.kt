package fr.lulu.unison.tap

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/** Quelqu'un avec qui on vient de faire toc. Rien de tout ça ne part avant que les téléphones se soient touchés. */
@Serializable
data class TapPerson(
    val name: String,
    val color: Int,
    /** Le résumé de ses goûts, ou null si la personne n'a encore rien écouté. */
    val taste: JsonObject? = null,
    /** Empreintes de ses titres, qui ne se comparent que pendant ce toc. */
    val prints: String = "",
)

@Serializable
sealed interface TapMessage {
    /** Pour caler les horloges ; [t] revient dans la réponse. */
    @Serializable @SerialName("ping") data class Ping(val t: Long) : TapMessage
    @Serializable @SerialName("pong") data class Pong(val t: Long, val at: Long) : TapMessage
    /** Quelques pochettes, à charger avant le toc. Ni nom ni titres. */
    @Serializable @SerialName("covers") data class Covers(val urls: List<String>) : TapMessage
    /** « J'ai senti un choc », à l'heure de celui qui l'envoie. */
    @Serializable @SerialName("shock") data class Shock(val at: Long) : TapMessage
    /** « C'est avec toi » : les deux chocs concordent. */
    @Serializable @SerialName("match") data object Match : TapMessage
    @Serializable @SerialName("person") data class Person(val person: TapPerson) : TapMessage
    /** La personne a appuyé sur « Ajouter », ou sur « Pas maintenant ». */
    @Serializable @SerialName("answer") data class Answer(val add: Boolean) : TapMessage

    companion object {
        private val json = Json { ignoreUnknownKeys = true; classDiscriminator = "k" }
        /** Une fiche entière tient largement dedans ; au-delà, on refuse de décompresser. */
        const val MAX_BYTES = 400_000

        fun encode(m: TapMessage): ByteArray {
            val out = ByteArrayOutputStream()
            DeflaterOutputStream(out, Deflater(Deflater.BEST_SPEED)).use { it.write(json.encodeToString(serializer(), m).toByteArray()) }
            return out.toByteArray()
        }

        /** Null pour un message abîmé, démesuré, ou d'une version plus récente. */
        fun decode(bytes: ByteArray): TapMessage? = runCatching {
            val inflater = Inflater().apply { setInput(bytes) }
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            try {
                while (!inflater.finished()) {
                    val n = inflater.inflate(buffer)
                    if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) return null
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_BYTES) return null
                }
            } finally { inflater.end() }
            json.decodeFromString(serializer(), out.toByteArray().decodeToString())
        }.getOrNull()
    }
}
