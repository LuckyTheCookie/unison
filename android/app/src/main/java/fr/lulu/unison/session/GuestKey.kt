package fr.lulu.unison.session

import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Ce qui fait reconnaître un téléphone par l'hôte qui l'a déjà accepté. Seule la moitié publique est montrée : l'hôte pose
 * une question nouvelle à chaque fois, et la réponse ne vaut que pour cette question et pour ce lien. Quelqu'un qui se
 * fait passer pour l'hôte n'apprend donc rien qui lui ouvre la porte d'un autre.
 */
class GuestKey(val public: String, private val private: PrivateKey) {
    fun sign(nonce: String, channel: String): String =
        Base64.getEncoder().encodeToString(Signature.getInstance(ALGORITHM).run { initSign(private); update(text(nonce, channel)); sign() })

    companion object {
        private const val ALGORITHM = "SHA256withECDSA"

        private fun text(nonce: String, channel: String) = "unison-guest|$nonce|$channel".toByteArray()

        /** Vrai si [signature] vient bien du téléphone à qui appartient [public]. */
        fun verify(public: String, nonce: String, channel: String, signature: String): Boolean = runCatching {
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(public)))
            Signature.getInstance(ALGORITHM).run { initVerify(key); update(text(nonce, channel)); verify(Base64.getDecoder().decode(signature)) }
        }.getOrDefault(false)
    }
}
