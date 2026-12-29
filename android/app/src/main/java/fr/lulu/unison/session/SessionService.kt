package fr.lulu.unison.session

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import fr.lulu.unison.MainActivity
import fr.lulu.unison.R
import fr.lulu.unison.UnisonApp
import fr.lulu.unison.i18n.Texts
import fr.lulu.unison.i18n.tr
import fr.lulu.unison.i18n.trn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Garde le lien avec les autres téléphones en vie, écran éteint, tant qu'on écoute ensemble. */
class SessionService : LifecycleService() {
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel())
        startForeground(ID, build("Unison", tr(R.string.group_listening)), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        // Changer la langue de l'app renomme aussi la catégorie de notifications.
        lifecycleScope.launch { Texts.locale.collect { nm.createNotificationChannel(channel()) } }

        wifiLock = getSystemService(WifiManager::class.java)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "unison:session")
            .apply { setReferenceCounted(false); acquire() }

        val graph = (application as UnisonApp).graph
        val manager = graph.sessions
        // Une demande arrive pendant que l'app n'est pas à l'écran, ou réduite à sa petite fenêtre : une notification la signale. Android Auto ne
        // montre que les messages et la navigation, elle reste donc sur le téléphone.
        lifecycleScope.launch {
            combine(manager.local.requests.list, graph.foreground, graph.smallWindow) { list, shown, small -> list.firstOrNull().takeIf { !shown || small } }.distinctUntilChanged().collect { r ->
                if (r == null) nm.cancel(REQUEST_ID)
                else {
                    nm.createNotificationChannel(NotificationChannel(REQUESTS, tr(R.string.join_requests), NotificationManager.IMPORTANCE_HIGH))
                    nm.notify(REQUEST_ID, request(r.name))
                }
            }
        }
        lifecycleScope.launch {
            combine(manager.snapshot, manager.status, Texts.locale) { s, st, _ -> s to st }.collect { (s, st) ->
                // Le départ change encore la session : la notification reviendrait après l'arrêt du service.
                if (!manager.together) return@collect
                val title = if (manager.isHost) trn(R.plurals.n_your_session_people_short, s.members.size) else trn(R.plurals.n_session_of_people_short, s.members.size, s.hostName)
                val text = when (st) {
                    is LinkStatus.Reconnecting -> tr(R.string.reconnecting)
                    is LinkStatus.Lost -> st.reason
                    LinkStatus.Connected -> if (manager.isHost && s.members.size < 2) tr(R.string.waiting_for_guests) else tr(R.string.playing_in_sync)
                }
                nm.notify(ID, build(title, text))
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val sessions = (application as UnisonApp).graph.sessions
        lifecycleScope.launch {
            if (intent?.action == ACTION_LEAVE) sessions.quit().join()
            // Déjà parti : rien ne changera plus dans la session, donc personne d'autre n'arrêterait ce service.
            if (!sessions.together) stopSelf(startId)
        }
        // Une session ne survit pas à l'arrêt de l'app : relancé tout seul, le service n'aurait rien à garder en vie.
        return START_NOT_STICKY
    }

    private fun channel() =
        NotificationChannel(CHANNEL, tr(R.string.group_listening), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }

    private fun build(title: String, text: String): Notification {
        val leave = PendingIntent.getService(
            this, 1, Intent(this, SessionService::class.java).setAction(ACTION_LEAVE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, tr(R.string.leave), leave)
            .build()
    }

    private fun request(name: String): Notification = NotificationCompat.Builder(this, REQUESTS)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(tr(R.string.wants_to_listen_with_you, name))
        .setContentText(tr(R.string.open_unison_to_answer))
        .setContentIntent(open())
        .setAutoCancel(true)
        .setTimeoutAfter(JoinRequests.WAIT_MS)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .build()

    private fun open() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    override fun onDestroy() {
        getSystemService(NotificationManager::class.java).cancel(REQUEST_ID)
        wifiLock?.release()
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(ID)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "session"
        /** Le 7 est pris par les téléchargements (voir [fr.lulu.unison.offline.OfflineDownloadService]). */
        private const val ID = 8
        private const val REQUEST_ID = 9
        private const val REQUESTS = "join_requests"
        private const val ACTION_LEAVE = "fr.lulu.unison.LEAVE"
    }
}
