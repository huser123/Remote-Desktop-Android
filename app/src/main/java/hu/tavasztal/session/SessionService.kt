package hu.tavasztal.session

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import hu.tavasztal.App
import hu.tavasztal.R
import hu.tavasztal.data.Protocol
import hu.tavasztal.tr
import hu.tavasztal.trn
import hu.tavasztal.ui.MainActivity
import hu.tavasztal.ui.SessionActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Élő kapcsolat alatt fut, hogy a rendszer (különösen a MIUI/HyperOS) háttérben se állítsa le a munkamenetet. */
class SessionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun onCreate() {
        super.onCreate()
        show(emptyList())
        wifi = applicationContext.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "tavasztal").apply { setReferenceCounted(false); acquire() }
        val manager = App.of(this).sessions
        scope.launch {
            val live = manager.sessions.flatMapLatest { map ->
                if (map.isEmpty()) flowOf(emptyList()) else combine(map.values.map { it.state }) { _ -> map.values.filter { it.active } }
            }
            combine(live, manager.transfer) { a, b -> a to b }.collect { (a, b) -> if (a.isEmpty() && b == null) stopSelf() else show(a, b) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) App.of(this).sessions.stopAll()
        else if (intent?.action == ACTION_STOP_TRANSFER) App.of(this).sessions.stopTransfer?.invoke()
        else App.of(this).sessions.let { m -> show(m.sessions.value.values.filter { it.active }, m.transfer.value) }
        return START_NOT_STICKY
    }

    private fun show(live: List<RemoteSession>, transfer: String? = null) {
        // Létező csatornánál ez csak a nevét frissíti, így nyelvváltás után is helyes.
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW))
        val open = if (live.size == 1) SessionActivity.intent(this, live[0].profile.id) else Intent(this, MainActivity::class.java)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_monitor)
            .setContentTitle(if (live.size > 1) trn(R.plurals.active_connections, live.size) else live.firstOrNull()?.profile?.title ?: if (transfer != null) tr(R.string.notif_transfer) else tr(R.string.notif_connecting))
            .setContentText(transfer ?: if (live.size > 1) live.joinToString { it.profile.title } else tr(R.string.notif_return))
            .setOngoing(true).setSilent(true).setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(PendingIntent.getActivity(this, 0, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags))
            .apply { if (live.isNotEmpty()) addAction(0, tr(R.string.disconnect), PendingIntent.getService(this@SessionService, 1, Intent(this@SessionService, SessionService::class.java).setAction(ACTION_STOP), flags)) }
            .apply { if (transfer != null) addAction(0, tr(R.string.stop_transfer), PendingIntent.getService(this@SessionService, 2, Intent(this@SessionService, SessionService::class.java).setAction(ACTION_STOP_TRANSFER), flags)) }
            .build()
        val base = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        // Android 11-től a háttérben csak külön jelölt szolgáltatás mellett szól a mikrofon. A jelölést a rendszer háttérből indítva megtagadhatja.
        val mic = Build.VERSION.SDK_INT >= 30 && live.any { it.profile.protocol == Protocol.RDP && it.profile.rdp.microphone } &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (mic) try { return ServiceCompat.startForeground(this, 1, n, base or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) } catch (_: SecurityException) { }
        ServiceCompat.startForeground(this, 1, n, base)
    }

    override fun onDestroy() {
        wifi?.release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "kapcsolat"
        private const val ACTION_STOP = "hu.tavasztal.BONTAS"
        private const val ACTION_STOP_TRANSFER = "hu.tavasztal.ATVITEL_VEGE"
    }
}
