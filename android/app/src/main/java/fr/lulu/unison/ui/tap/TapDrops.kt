package fr.lulu.unison.ui.tap

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Le déroulé de l'animation, en secondes depuis le toc. */
internal object TapTimeline {
    /** L'onde est passée, tout est sombre : le compteur attend ici si les goûts de l'autre ne sont pas arrivés. */
    const val HOLD = 1.9f
    const val COUNT_FROM = 2.1f
    const val COUNT_TO = 5f
    const val TEXT = 5.15f
    /** Sans score à donner, le texte arrive dès que l'onde est passée. */
    const val NO_COUNT = 2.2f
    /** Tout est posé : il ne reste que le fond qui respire. */
    const val SETTLED = 8f
    /** Lent au début, puis de plus en plus vite. */
    private const val CURVE = 2.3f

    fun progress(t: Float): Float = ((t - COUNT_FROM) / (COUNT_TO - COUNT_FROM)).coerceIn(0f, 1f).pow(CURVE)
    fun count(t: Float, score: Int): Int = if (t >= COUNT_TO) score else (score * progress(t)).toInt()

    /** T pendant l'approche : la goutte gonfle avec la distance, pas avec le temps. */
    fun approach(near: Float): Float = -1.9f + 1.6f * near.coerceIn(0f, 1f)
}

/** Où sont les gouttes à l'instant T : la grosse au bord de l'écran et celles qui y montent, puis l'éclatement. */
internal class TapDrops {
    /** Douze gouttes : x, y, z, rayon. */
    val at = FloatArray(48)
    /** À quel point deux gouttes voisines fondent l'une dans l'autre. */
    var melt = 0.12f
        private set
    /** La pellicule de liquide au bord de l'écran. */
    var film = 0f
        private set

    fun update(t: Float, time: Float, side: Float) {
        at.fill(0f)
        if (t <= 0f) before(t, time, side) else after(t)
    }

    private fun put(i: Int, x: Float, y: Float, z: Float, r: Float) { at[i * 4] = x; at[i * 4 + 1] = y; at[i * 4 + 2] = z; at[i * 4 + 3] = r }

    private fun before(t: Float, time: Float, side: Float) {
        val g = smooth(-1.75f, -0.04f, t)
        val pull = smooth(-0.45f, 0f, t)
        melt = 0.12f
        film = g
        put(0, 0.012f * sin(time * 2.1f), EDGE + mix(-0.19f, 0.03f, g) + 0.008f * sin(time * 5f) * (1 - pull), 0f, 0.2f * (0.55f + 0.45f * g))
        for (i in 1..5) {
            val f = fract(time * 0.75f + i * 0.2f)
            val x = sin(i * 2.4f + side) * 0.2f
            put(i, x * (1 - f * f), mix(0.56f, 0.10f, f * f), 0.02f, 0.027f * sin(f * PI.toFloat()) * smooth(0f, 0.3f, g) * (0.6f + 0.4f * sin(i * 5f)))
        }
    }

    private fun after(t: Float) {
        film = 0f
        melt = mix(0.17f, 0.06f, seg(t, 0.1f, 0.5f))
        if (t >= 1.45f) return
        val w = seg((t - 0.1f).coerceAtLeast(0f), 0f, 1.75f)
        val front = 2.15f * w * (1.35f - 0.35f * w)
        val squash = sin(seg(t, 0f, 0.22f) * PI.toFloat())
        val big = 0.2f * (1 - ease(seg(t, 0.10f, 0.42f)))
        put(0, -0.09f * squash, -0.06f, 0f, big)
        put(1, 0.09f * squash, 0.06f, 0f, big)
        for (i in 2..11) {
            val n = i - 2
            val h = hash(n.toFloat(), 3.7f)
            val angle = n * 0.6283f + 0.32f + (h - 0.5f) * 0.4f
            val reach = 0.05f + front * (0.44f + 0.30f * h)
            put(i, cos(angle) * reach * 0.8f, sin(angle) * reach, 0.03f, 0.062f * (0.62f + 0.6f * h) * seg(t, 0.02f, 0.16f) * (1 - ease(seg(t, 0.45f + h * 0.3f, 1.1f + h * 0.3f))))
        }
    }

    private companion object {
        const val EDGE = 0.03f
        fun mix(a: Float, b: Float, x: Float) = a + (b - a) * x
        fun fract(x: Float) = x - kotlin.math.floor(x)
        fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
        fun smooth(a: Float, b: Float, x: Float) = seg(x, a, b).let { it * it * (3 - 2 * it) }
        fun ease(x: Float) = x * x * x * (x * (x * 6 - 15) + 10)
        fun hash(x: Float, y: Float): Float {
            var a = fract(x * 123.34f)
            var b = fract(y * 456.21f)
            val d = a * (a + 45.32f) + b * (b + 45.32f)
            a += d; b += d
            return fract(a * b)
        }
    }
}
