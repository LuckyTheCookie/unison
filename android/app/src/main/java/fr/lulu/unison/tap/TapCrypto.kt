package fr.lulu.unison.tap

import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Notre moitié de l'échange de clés, tirée au sort pour ce seul lien. */
class TapKeys {
    private val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    val public: ByteArray = pair.public.encoded

    /** Le lien chiffré avec le téléphone à qui appartient [other]. Lève une exception si cette clé ne vaut rien. */
    fun agree(other: ByteArray): TapCipher {
        require(!other.contentEquals(public)) { "clé renvoyée en miroir" }
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(other)) as ECPublicKey
        require(key.params.curve == (pair.public as ECPublicKey).params.curve) { "autre courbe" }
        val shared = KeyAgreement.getInstance("ECDH").run { init(pair.private); doPhase(key, true); generateSecret() }
        val iAmFirst = compare(public, other) < 0
        val (first, second) = if (iAmFirst) public to other else other to public
        val salt = MessageDigest.getInstance("SHA-256").run { update(first); update(second); digest() }
        val root = hmac(salt, shared)
        val a = expand(root, "unison-tap first")
        val b = expand(root, "unison-tap second")
        return TapCipher(if (iAmFirst) a else b, if (iAmFirst) b else a, expand(root, "unison-tap friend code"))
    }

    private companion object {
        fun compare(a: ByteArray, b: ByteArray): Int {
            for (i in 0 until minOf(a.size, b.size)) (a[i].toInt() and 0xff).compareTo(b[i].toInt() and 0xff).let { if (it != 0) return it }
            return a.size - b.size
        }

        fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

        /** Une clé de 32 octets par usage (HKDF, un seul bloc). */
        fun expand(root: ByteArray, use: String) = hmac(root, use.toByteArray() + 1)
    }
}

/**
 * Chiffre dans les deux sens (AES-GCM, un compteur par sens : un message rejoué, perdu ou déplacé ne se déchiffre pas).
 *
 * L'échange de clés protège de ceux qui écoutent. Il ne prouve pas qui est en face : c'est le toc qui le fait, puis la
 * personne qu'on a devant soi et dont le nom s'affiche.
 */
class TapCipher(sendKey: ByteArray, receiveKey: ByteArray, private val secret: ByteArray) {
    private val out = SecretKeySpec(sendKey, "AES")
    private val into = SecretKeySpec(receiveKey, "AES")
    private var sent = 0L
    private var received = 0L

    /** Le code que les deux téléphones ont en commun et que personne d'autre ne peut connaître : c'est lui qui rend amis. */
    val code: String = secret.joinToString("") { "%02x".format(it) }

    fun seal(plain: ByteArray): ByteArray = run(Cipher.ENCRYPT_MODE, out, sent++, plain)

    /** Lève une exception si le message n'est pas celui qu'on attend : le lien n'est plus sûr, il faut le fermer. */
    fun open(sealed: ByteArray): ByteArray = run(Cipher.DECRYPT_MODE, into, received++, sealed)

    private fun run(mode: Int, key: SecretKeySpec, count: Long, data: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, key, GCMParameterSpec(128, ByteBuffer.allocate(12).putInt(0).putLong(count).array()))
            doFinal(data)
        }
}
