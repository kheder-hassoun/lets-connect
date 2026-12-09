package pro.devapp.walkietalkiek.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import pro.devapp.walkietalkiek.link.LinkRepository
import timber.log.Timber

/**
 * Keeps the link online while the app is in the background: foreground service of type
 * microphone, a partial wake lock (sockets keep being serviced) and a Wi-Fi lock in
 * low-latency mode (no power-save batching of incoming audio).
 */
class LinkService : Service() {

    private val repository: LinkRepository by inject()
    private val notifications: NotificationController by inject()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Timber.i("LinkService: stop requested")
            shutdown()
            return START_NOT_STICKY
        }
        notifications.ensureChannel()
        try {
            ServiceCompat.startForeground(
                this,
                NotificationController.NOTIFICATION_ID,
                notifications.build(repository.state.value, repository.peer.value),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
            )
        } catch (e: Exception) {
            // E.g. restarted from the background on Android 14+, where a microphone
            // service may only start while the app is visible.
            Timber.w(e, "LinkService: cannot enter foreground")
            stopSelf()
            return START_NOT_STICKY
        }
        acquireLocks()
        if (!repository.goOnline()) {
            shutdown()
            return START_NOT_STICKY
        }
        if (notificationJob == null) {
            notificationJob = scope.launch {
                combine(repository.state, repository.peer) { state, peer -> state to peer }
                    .distinctUntilChanged()
                    .collect { (state, peer) -> notifications.update(state, peer) }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        repository.goOffline()
        releaseLocks()
        scope.cancel()
        super.onDestroy()
    }

    private fun shutdown() {
        repository.goOffline()
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireLocks() {
        if (wakeLock == null) {
            wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LetsConnect::Link")
                .apply {
                    setReferenceCounted(false)
                    acquire()
                }
        }
        if (wifiLock == null) {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = runCatching {
                (applicationContext.getSystemService(WIFI_SERVICE) as WifiManager)
                    .createWifiLock(mode, "LetsConnect::Link")
                    .apply {
                        setReferenceCounted(false)
                        acquire()
                    }
            }.onFailure { Timber.w(it, "wifi lock failed") }.getOrNull()
        }
    }

    private fun releaseLocks() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        wifiLock?.takeIf { it.isHeld }?.release()
        wifiLock = null
    }

    companion object {
        private const val ACTION_START = "pro.devapp.walkietalkiek.action.START"
        const val ACTION_STOP = "pro.devapp.walkietalkiek.action.STOP"

        fun start(context: Context) {
            val intent = Intent(context, LinkService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LinkService::class.java).setAction(ACTION_STOP))
        }
    }
}
