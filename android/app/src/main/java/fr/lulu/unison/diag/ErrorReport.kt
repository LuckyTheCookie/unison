package fr.lulu.unison.diag

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import fr.lulu.unison.BuildConfig
import java.io.File

/** Ce qu'on envoie pour comprendre une panne : version, téléphone, réseau, l'erreur et le journal de l'application. */
object ErrorReport {
    private val address = Regex("""\b([a-z][a-z0-9+.-]*://)([^/\s?#]*)[^\s"')\]]*""", RegexOption.IGNORE_CASE)

    /** Les adresses réduites à leur serveur : le chemin d'une source ou d'une invitation peut contenir une clé. */
    fun redact(text: String): String = address.replace(text) { m ->
        val host = m.groupValues[2].substringAfterLast('@')
        "${m.groupValues[1]}$host/…"
    }

    /**
     * L'erreur telle qu'elle s'affiche, assez courte pour que la demande de capture et le bouton restent à l'écran :
     * version, erreurs en chaîne, et les deux lignes de code où elle est née (la pile entière va dans le fichier).
     */
    fun summary(error: Throwable): String {
        val chain = generateSequence(error) { it.cause }.take(3).joinToString("\ncause: ") { it.toString().take(200) }
        val origin = generateSequence(error) { it.cause }.last().stackTrace.take(2)
            .joinToString("") { "\n  ${it.fileName}:${it.lineNumber}" }
        return "Unison ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MODEL}\n\n" + redact(chain) + origin
    }

    /** Le fichier à partager. Android ne laisse lire à une application que ses propres lignes de journal. */
    fun write(context: Context, error: String): File {
        val log = runCatching {
            Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime")).inputStream.bufferedReader().use { it.readText() }
        }.getOrElse { "logcat: $it" }
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        return File(dir, "unison-log.txt").apply { writeText("$error\n\nnetwork: ${network(context)}\n\n${redact(log)}") }
    }

    private fun network(context: Context): String = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val c = manager.getNetworkCapabilities(manager.activeNetwork) ?: return "none"
        listOfNotNull(
            "wifi".takeIf { c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) },
            "cellular".takeIf { c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) },
            "vpn".takeIf { c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) },
            "validated".takeIf { c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) },
        ).joinToString()
    }.getOrElse { "unknown ($it)" }
}
