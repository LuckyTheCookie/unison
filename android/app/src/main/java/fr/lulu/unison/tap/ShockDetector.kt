package fr.lulu.unison.tap

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/** Un choc senti par ce téléphone. [at] est en millisecondes, sur l'horloge des capteurs (`elapsedRealtime`). */
data class Shock(val at: Long, val strength: Float)

/**
 * Reconnaît un petit choc sur la tranche haute (ou basse) du téléphone, d'après l'accéléromètre.
 *
 * Un choc est bref, et poussé dans l'axe de la longueur. La marche est lente : le filtre l'efface presque. Poser le
 * téléphone à plat le secoue dans l'épaisseur : l'axe ne va pas. Un choc isolé ne prouve de toute façon rien, il faut
 * que l'autre téléphone ait senti le sien au même moment (voir [TapMatcher]).
 */
class ShockDetector(private val threshold: () -> Float = { TapTuning.SHOCK }) {
    private val slow = FloatArray(3)
    private var last = Long.MIN_VALUE
    private var quietUntil = Long.MIN_VALUE
    private var settling = 0

    /** [nanos] : l'heure de la mesure ; [y] est l'axe de la longueur. Renvoie le choc au moment où il commence. */
    fun feed(nanos: Long, x: Float, y: Float, z: Float): Shock? {
        val dt = if (last == Long.MIN_VALUE) Float.MAX_VALUE else (nanos - last) / 1e9f
        last = nanos
        // Première mesure, ou capteur interrompu : on repart de la pesanteur du moment.
        if (dt > MAX_GAP_S || dt < 0) {
            slow[0] = x; slow[1] = y; slow[2] = z
            settling = SETTLE
            return null
        }
        val lx = x - slow[0]
        val ly = y - slow[1]
        val lz = z - slow[2]
        val k = 1 - exp(-dt / TAU_S)
        slow[0] += lx * k; slow[1] += ly * k; slow[2] += lz * k
        if (settling > 0) { settling--; return null }
        val at = nanos / 1_000_000
        if (at < quietUntil) return null
        val along = abs(ly)
        if (along < threshold() || along < hypot(lx, lz) * AXIS) return null
        quietUntil = at + QUIET_MS
        return Shock(at, along)
    }

    private companion object {
        /** En dessous de cette durée, un mouvement passe le filtre ; au-delà, il est pris pour de la pesanteur. */
        const val TAU_S = 0.03f
        const val AXIS = 0.9f
        const val MAX_GAP_S = 0.25f
        const val SETTLE = 6
        /** Le téléphone vibre et rebondit après un choc : c'est encore le même. */
        const val QUIET_MS = 350L
    }
}
