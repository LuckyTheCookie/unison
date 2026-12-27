package fr.lulu.unison.auto

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import fr.lulu.unison.BuildConfig
import fr.lulu.unison.widget.WidgetArt
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID

/**
 * Les pochettes, pour Android Auto : il ne sait pas charger une adresse web, seulement un fichier donné par l'app.
 * Seules les pochettes que l'app a elle-même proposées se lisent : l'adresse ne contient que leur empreinte.
 */
class CoverProvider : ContentProvider() {
    override fun onCreate() = true
    override fun getType(uri: Uri) = "image/jpeg"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val key = uri.lastPathSegment.orEmpty()
        if (mode != "r" || !KEY.matches(key)) throw FileNotFoundException()
        val context = context ?: throw FileNotFoundException()
        if (key == inviteKey) return ParcelFileDescriptor.open(inviteFile(context), ParcelFileDescriptor.MODE_READ_ONLY)
        val file = File(dir(context), "$key.jpg")
        if (file.isFile) file.setLastModified(System.currentTimeMillis()) else {
            val url = known[key] ?: throw FileNotFoundException()
            // Appelé sur un fil du système réservé à ça : attendre ici ne bloque pas l'app.
            val cover = runBlocking { withTimeoutOrNull(TIMEOUT_MS) { runCatching { WidgetArt.cover(context, url, SIZE_PX) }.getOrNull() } }
                ?: throw FileNotFoundException()
            save(file, cover)
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun save(file: File, cover: Bitmap) {
        val dir = file.parentFile ?: throw FileNotFoundException()
        dir.mkdirs()
        // Deux demandes en même temps n'écrivent pas dans le même fichier.
        val tmp = File.createTempFile("cover", ".tmp", dir)
        tmp.outputStream().use { cover.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        if (!tmp.renameTo(file)) { tmp.delete(); throw FileNotFoundException() }
        val kept = dir.listFiles().orEmpty()
        if (kept.size > MAX_FILES) kept.sortedBy { it.lastModified() }.take(kept.size - MAX_FILES * 3 / 4).forEach { it.delete() }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0

    companion object {
        private const val SIZE_PX = 544
        private const val TIMEOUT_MS = 8_000L
        private const val MAX_FILES = 400
        private const val MAX_KNOWN = 2_000
        private val KEY = Regex("[0-9a-f]{32}")

        private val known: MutableMap<String, String> = Collections.synchronizedMap(
            object : LinkedHashMap<String, String>() {
                override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > MAX_KNOWN
            },
        )

        private fun dir(context: Context) = File(context.cacheDir, "car-covers")

        internal fun keyOf(url: String): String =
            MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(16).joinToString("") { "%02x".format(it) }

        @Volatile private var inviteKey: String? = null
        private fun inviteFile(context: Context) = File(context.cacheDir, "car-invite.png")

        /** L'adresse du QR code d'invitation, qui n'existe que le temps de l'afficher ([forgetInvite]). */
        fun uriForInvite(context: Context, png: ByteArray): Uri {
            inviteFile(context).writeBytes(png)
            val key = UUID.randomUUID().toString().replace("-", "")
            inviteKey = key
            return address(key)
        }

        fun forgetInvite(context: Context) {
            inviteKey = null
            inviteFile(context).delete()
        }

        private fun address(key: String): Uri = Uri.Builder().scheme("content").authority("${BuildConfig.APPLICATION_ID}.covers").appendPath(key).build()

        /** L'adresse à donner à la voiture pour la pochette [url] ; null s'il n'y en a pas. */
        fun uriFor(url: String): Uri? {
            if (url.isBlank()) return null
            val key = keyOf(url)
            known[key] = url
            return address(key)
        }
    }
}
