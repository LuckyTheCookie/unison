package fr.lulu.unison.tap

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Les chocs sentis par ce téléphone, écoutés tant que le flux est collecté. */
fun shocks(context: Context, threshold: () -> Float): Flow<Shock> = callbackFlow {
    val sensors = context.getSystemService(SensorManager::class.java)
    val accelerometer = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    val detector = ShockDetector(threshold)
    val thread = HandlerThread("toc").apply { start() }
    val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) { detector.feed(e.timestamp, e.values[0], e.values[1], e.values[2])?.let { trySend(it) } }
        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }
    // 200 mesures par seconde : le maximum sans autorisation, et assez pour un choc de quelques millisecondes.
    if (accelerometer != null) sensors.registerListener(listener, accelerometer, 5_000, Handler(thread.looper))
    awaitClose { sensors.unregisterListener(listener); thread.quitSafely() }
}
