package fr.lulu.unison.net

import android.Manifest
import android.os.Build

/** Quelqu'un tout près qui a ouvert sa file aux autres. */
data class NearbyPerson(val name: String, val sessionId: String, val inCar: Boolean)

/**
 * Le nom qu'un hôte annonce autour de lui : « Prénom|marques|session ». Il finit toujours par la session, seule partie
 * que lisent les versions d'avant. Celles-là annoncent « Prénom|session », et ne savent pas répondre à une demande.
 */
object NearbyName {
    private const val ASKS = 'd'
    private const val CAR = 'c'

    fun of(hostName: String, sessionId: String, inCar: Boolean) =
        "${hostName.replace('|', ' ').take(20)}|$ASKS${if (inCar) CAR.toString() else ""}|$sessionId"

    /** Null pour une ancienne version : on ne peut la rejoindre que par son QR code. */
    fun parse(endpoint: String): NearbyPerson? {
        val p = endpoint.split('|')
        if (p.size != 3 || ASKS !in p[1] || p[2].isBlank()) return null
        return NearbyPerson(p[0].trim().take(20).ifEmpty { return null }, p[2], CAR in p[1])
    }
}

/** Ce que Nearby demande pour chercher autour de soi ou se connecter sans Wi-Fi. */
val nearbyPermissions: Array<String> = listOfNotNull(
    Manifest.permission.BLUETOOTH_SCAN,
    Manifest.permission.BLUETOOTH_ADVERTISE,
    Manifest.permission.BLUETOOTH_CONNECT,
    Manifest.permission.NEARBY_WIFI_DEVICES,
    // Depuis Android 17, Nearby refuse de démarrer sans elle.
    if (Build.VERSION.SDK_INT >= 37) Manifest.permission.ACCESS_LOCAL_NETWORK else null,
).toTypedArray()
