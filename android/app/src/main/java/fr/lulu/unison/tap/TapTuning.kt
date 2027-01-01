package fr.lulu.unison.tap

/** Les réglages de la détection, à ajuster sur de vrais téléphones depuis le menu développeur. */
data class TapTuning(
    /** Force d'un choc, en m/s². Plus bas : un effleurement suffit, mais les faux chocs montent. */
    val shock: Float = SHOCK,
    /** Écart accepté entre les deux chocs, en millisecondes. */
    val windowMs: Int = WINDOW_MS,
    /** Signal (dBm) à partir duquel on se connecte à un téléphone. */
    val reach: Int = REACH,
) {
    companion object {
        const val SHOCK = 3.5f
        const val WINDOW_MS = 150
        const val REACH = -72
        /** Signal de deux téléphones presque collés. */
        const val TOUCHING = -40

        /** De 0 (à portée) à 1 (presque collés). */
        fun closeness(rssi: Float, reach: Int = REACH): Float = ((rssi - reach) / (TOUCHING - reach)).coerceIn(0f, 1f)
    }
}
