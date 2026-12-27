package fr.lulu.unison.auto

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import fr.lulu.unison.MainActivity
import fr.lulu.unison.R
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.widget.background
import kotlinx.coroutines.flow.first

/** Un appareil Bluetooth déjà associé au téléphone. */
data class PairedDevice(val address: String, val name: String, val car: Boolean)

/**
 * « Proposer le mode voiture » : une notification quand le téléphone se connecte au Bluetooth de la voiture. Rien ne
 * s'ouvre tout seul, Android l'interdit depuis l'arrière-plan.
 */
object CarBluetooth {
    /** Ouvre l'app en mode voiture. */
    const val OPEN = "fr.lulu.unison.OPEN_CAR_MODE"
    private const val CHANNEL = "car"
    private const val ID = 10
    /** Une proposition oubliée ne reste pas là toute la journée. */
    private const val STAYS_MS = 10 * 60_000L

    fun allowed(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Les appareils associés, les voitures d'abord ; vide si le Bluetooth est éteint. */
    @SuppressLint("MissingPermission")
    fun paired(context: Context): List<PairedDevice> {
        if (!allowed(context)) return emptyList()
        return runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices }.getOrNull().orEmpty()
            .map { PairedDevice(it.address, it.alias ?: it.name ?: it.address, it.bluetoothClass?.deviceClass in CARS) }
            .sortedWith(compareByDescending<PairedDevice> { it.car }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    private val CARS = setOf(BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO, BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE)

    fun suggest(context: Context, car: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.car_mode), NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            context, 2, Intent(context, MainActivity::class.java).setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n: Notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr(R.string.car_on_the_road))
            .setContentText(tr(R.string.car_on_the_road_detail))
            .setSubText(car)
            .setContentIntent(open)
            .addAction(R.drawable.ic_car_fill, tr(R.string.open_car_mode), open)
            .setAutoCancel(true)
            .setTimeoutAfter(STAYS_MS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        nm.notify(ID, n)
    }

    fun dismiss(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)
}

/** Le téléphone vient de se connecter à un appareil Bluetooth, ou de le quitter. */
class CarBluetoothReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != BluetoothDevice.ACTION_ACL_CONNECTED && action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return
        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
        background(context) {
            val chosen = prefs.carSuggestion.first()
            if (!chosen.on || device.address !in chosen.cars) return@background
            // Android Auto déjà branché, ou mode voiture déjà ouvert : rien à proposer.
            if (action == BluetoothDevice.ACTION_ACL_DISCONNECTED) CarBluetooth.dismiss(context)
            else if (!car.active.value) CarBluetooth.suggest(context, runCatching { device.alias ?: device.name }.getOrNull().orEmpty())
        }
    }
}
