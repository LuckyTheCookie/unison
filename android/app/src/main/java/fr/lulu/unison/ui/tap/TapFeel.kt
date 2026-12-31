package fr.lulu.unison.ui.tap

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import fr.lulu.unison.R
import kotlin.math.abs

/** Le son du toc : un verre qui chante de plus en plus fort à l'approche, la goutte, puis le compteur qui grimpe. */
internal class TapSound(private val context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val loaded = mutableSetOf<Int>()
    private val low = load(R.raw.tap_near_low)
    private val high = load(R.raw.tap_near_high)
    private val toc = load(R.raw.tap_toc)
    private val counts = listOf(10 to R.raw.tap_count_10, 30 to R.raw.tap_count_30, 60 to R.raw.tap_count_60, 90 to R.raw.tap_count_90).map { (score, res) -> score to load(res) }
    private var lowStream = 0
    private var highStream = 0
    private var one = 0

    init { pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded += id } }

    private fun load(res: Int) = pool.load(context, res, 1)

    /** En silencieux ou en vibreur, rien : le toc se fait souvent au milieu d'autres gens. */
    private val audible get() = context.getSystemService(AudioManager::class.java).ringerMode == AudioManager.RINGER_MODE_NORMAL

    /** [near] de 0 (personne) à 1 (presque collés). */
    fun approach(near: Float) {
        if (near < 0.02f || !audible) return hush()
        if (lowStream == 0 && low in loaded) lowStream = pool.play(low, 0f, 0f, 1, -1, 1f)
        if (highStream == 0 && high in loaded) highStream = pool.play(high, 0f, 0f, 1, -1, 1f)
        val a = 0.03f + 0.3f * near * near
        val b = 0.26f * ((near - 0.4f) / 0.6f).coerceIn(0f, 1f)
        pool.setVolume(lowStream, a, a)
        pool.setVolume(highStream, b, b)
    }

    fun hush() {
        if (lowStream != 0) pool.stop(lowStream)
        if (highStream != 0) pool.stop(highStream)
        lowStream = 0; highStream = 0
    }

    fun toc() { hush(); once(toc) }

    /** Les notes montent un peu selon le score : on prend le rendu le plus proche. */
    fun count(score: Int) = once(counts.minBy { abs(it.first - score) }.second)

    private fun once(id: Int) { if (audible && id in loaded) one = pool.play(id, 1f, 1f, 2, 0, 1f) }

    fun quiet() { hush(); if (one != 0) pool.stop(one); one = 0 }
    fun release() = pool.release()
}

/**
 * Les vibrations du toc : une pulsation qui s'accélère, le coup, les tics du compteur, puis un long coup à l'arrivée.
 * Beaucoup de moteurs ne savent ni jouer les effets d'Android ni changer de force (Nothing Phone) : la durée la remplace
 * alors, jamais sous [FELT_MS], en dessous de quoi le moteur n'a pas le temps de se lancer. Suit le réglage tactile.
 */
internal class TapHaptics(context: Context) {
    private val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val attributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
    private val rich = vibrator.areAllPrimitivesSupported(TICK, LOW, CLICK, THUD)
    private var last = 0L

    /** Une pulsation qui s'accélère. Faible exprès : l'accéléromètre ne doit pas la prendre pour un choc. */
    fun approach(near: Float, now: Long) {
        if (near < 0.05f || now - last < 1000 / (2.2f + 6.5f * near * near)) return
        last = now
        play(LOW, 0.12f + 0.28f * near, FELT_MS + (9 * near).toLong())
    }

    fun toc() {
        if (!vibrator.hasVibrator()) return
        if (rich) vibrator.vibrate(VibrationEffect.startComposition().addPrimitive(THUD, 1f).addPrimitive(TICK, 0.5f, 60).addPrimitive(LOW, 0.3f, 60).compose(), attributes)
        else vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 50, 70, 14), -1), attributes)
    }

    /** Un tic par nombre qui passe, tant qu'ils restent distincts sous le doigt. */
    fun count(progress: Float, now: Long) {
        if (now - last < 62) return
        last = now
        play(TICK, 0.2f + 0.6f * progress, FELT_MS + (7 * progress * progress).toLong())
    }

    fun landed() {
        if (!vibrator.hasVibrator()) return
        if (rich) vibrator.vibrate(VibrationEffect.startComposition().addPrimitive(CLICK, 1f).addPrimitive(THUD, 0.8f, 20).addPrimitive(LOW, 0.4f, 60).compose(), attributes)
        else vibrator.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE), attributes)
    }

    private fun play(primitive: Int, scale: Float, ms: Long) {
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(
            if (rich) VibrationEffect.startComposition().addPrimitive(primitive, scale).compose()
            else VibrationEffect.createOneShot(ms, if (vibrator.hasAmplitudeControl()) (255 * scale).toInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE),
            attributes,
        )
    }

    fun stop() = vibrator.cancel()

    private companion object {
        const val FELT_MS = 9L
        const val TICK = VibrationEffect.Composition.PRIMITIVE_TICK
        const val LOW = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
        const val CLICK = VibrationEffect.Composition.PRIMITIVE_CLICK
        const val THUD = VibrationEffect.Composition.PRIMITIVE_THUD
    }
}
