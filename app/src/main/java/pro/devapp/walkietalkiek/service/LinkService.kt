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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.protocol.FloorState
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import pro.devapp.walkietalkiek.engine.SocketTransport
import pro.devapp.walkietalkiek.engine.Transport
import pro.devapp.walkietalkiek.link.LinkRepository
import pro.devapp.walkietalkiek.netbird.NetBirdManager
import pro.devapp.walkietalkiek.netbird.NetBirdState
import timber.log.Timber

/**
 * Keeps the link online while the app is in the background: a foreground service, a partial wake lock (sockets keep being serviced) and a Wi-Fi lock in
 * low-latency mode (no power-save batching of incoming audio).
 *
 * The service is of type connectedDevice while idle or listening, so the system does not show
 * the microphone as in use. It is promoted to connectedDevice|microphone only from the moment
 * the user asks to talk until the burst ends (see [watchMicrophone]).
 */
class LinkService : Service() {

    private val repository: LinkRepository by inject()
    private val notifications: NotificationController by inject()
    private val netbird: NetBirdManager by inject()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationJob: Job? = null
    private var bringUpJob: Job? = null
    private var messagesJob: Job? = null
    private var micJob: Job? = null

    /** Whether the foreground type currently includes the microphone. */
    private var micActive = false

    /** Which transport the running link uses: null = not running. */
    private var runningOnNetBird: Boolean? = null
    private val requestTone by lazy { RequestTone(this) }
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Timber.i("LinkService: stop requested")
            // From the switch or the notification button: remember that the user turned it off.
            repository.setEnabled(false)
            shutdown()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_ACCEPT_CALL || intent?.action == ACTION_DECLINE_CALL) {
            if (!repository.online.value) {
                stopSelf()
                return START_NOT_STICKY
            }
            if (intent.action == ACTION_ACCEPT_CALL) repository.acceptCall() else repository.declineCall()
            notifications.cancelIncomingCall()
            return START_STICKY
        }
        val requestKey = intent?.getStringExtra(EXTRA_KEY)
        if (requestKey != null &&
            (intent.action == ACTION_ACCEPT_REQUEST || intent.action == ACTION_DECLINE_REQUEST)
        ) {
            // Buttons on the "wants to connect" notification. Requests only exist while the link is online.
            if (!repository.online.value) {
                stopSelf()
                return START_NOT_STICKY
            }
            if (intent.action == ACTION_ACCEPT_REQUEST) repository.acceptRequest(requestKey)
            else repository.declineRequest(requestKey)
            notifications.cancelRequest(requestKey)
            return START_STICKY
        }
        notifications.ensureChannel()
        try {
            micActive = false
            notifications.encrypted = repository.audioEncryptionEnabled.value
            ServiceCompat.startForeground(
                this,
                NotificationController.NOTIFICATION_ID,
                notifications.build(repository.state.value, repository.peer.value),
                foregroundType(microphone = false)
            )
        } catch (e: Exception) {
            // E.g. restarted from the background on Android 14+, where a microphone
            // service may only start while the app is visible.
            Timber.w(e, "LinkService: cannot enter foreground")
            stopSelf()
            return START_NOT_STICKY
        }
        acquireLocks()
        if (micJob == null) micJob = scope.launch { watchMicrophone() }
        bringUpJob?.cancel()
        bringUpJob = scope.launch { bringUp(force = intent?.action == ACTION_RESTART) }
        if (notificationJob == null) {
            notificationJob = scope.launch {
                combine(repository.state, repository.peer, repository.audioEncryptionEnabled) { state, peer, secure ->
                    Triple(state, peer, secure)
                }
                    .distinctUntilChanged()
                    .collect { (state, peer, secure) ->
                        notifications.encrypted = secure
                        notifications.update(state, peer)
                    }
            }
        }
        if (messagesJob == null) {
            messagesJob = scope.launch {
                launch {
                    repository.incomingMessages.collect { message ->
                        if (!repository.chatVisible.value) notifications.notifyMessage(message.from, message.text)
                    }
                }
                launch { repository.chatVisible.collect { if (it) notifications.cancelMessage() } }
                launch { repository.requestArrived.collect { notifications.notifyRequest(it) } }
                launch {
                    repository.ringing.collect { peer ->
                        if (peer == null) {
                            notifications.cancelIncomingCall()
                            requestTone.stop()
                        } else {
                            notifications.notifyIncomingCall(repository.contactName(peer))
                            requestTone.start(repository.requestTone.value)
                        }
                    }
                }
                launch {
                    // Answered in the app: take the notification away too.
                    var shown = emptySet<String>()
                    repository.requests.collect { list ->
                        val now = list.map { it.keyHex }.toSet()
                        (shown - now).forEach(notifications::cancelRequest)
                        shown = now
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun foregroundType(microphone: Boolean): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        val connected = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        return if (microphone) connected or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else connected
    }

    /**
     * Adds the microphone type while we are asking for or holding the floor, and drops it again
     * shortly after, so the microphone shows as in use only while audio is being sent.
     */
    private suspend fun watchMicrophone() {
        repository.state
            .map { state ->
                when ((state as? LinkState.Connected)?.floor) {
                    is FloorState.Requesting, is FloorState.Talking -> true
                    else -> false
                }
            }
            .distinctUntilChanged()
            .collectLatest { wanted ->
                // A short grace period avoids flapping on quick taps and lets the last frames go out.
                if (!wanted) delay(MIC_RELEASE_DELAY_MS)
                setMicrophoneType(wanted)
            }
    }

    private fun setMicrophoneType(active: Boolean) {
        if (active == micActive) return
        try {
            ServiceCompat.startForeground(
                this,
                NotificationController.NOTIFICATION_ID,
                notifications.build(repository.state.value, repository.peer.value),
                foregroundType(active)
            )
            micActive = active
        } catch (e: Exception) {
            // E.g. the system refuses the microphone type while the app is not visible.
            Timber.w(e, "LinkService: cannot change foreground type (microphone=%s)", active)
        }
    }

    /**
     * Starts the link on the chosen transport. With built-in NetBird this first brings the
     * tunnel up, which can take several seconds, and retries with a growing pause if that fails.
     */
    private suspend fun bringUp(force: Boolean) {
        val wantNetBird = netbird.useBuiltIn.value
        if (!force && repository.online.value && runningOnNetBird == wantNetBird) return

        var attempt = 0
        while (true) {
            repository.goOffline()
            runningOnNetBird = null
            val transport: Transport? = if (netbird.useBuiltIn.value) {
                netbird.connect()
            } else {
                netbird.disconnect()
                SocketTransport()
            }
            if (transport != null) {
                val started = withContext(Dispatchers.IO) { repository.goOnline(transport) }
                if (started) runningOnNetBird = netbird.useBuiltIn.value else shutdown()
                return
            }
            // No point retrying until the user pastes a key.
            if (netbird.state.value is NetBirdState.NeedsKey) return
            delay(RETRY_DELAYS_MS[minOf(attempt++, RETRY_DELAYS_MS.lastIndex)])
        }
    }

    override fun onDestroy() {
        requestTone.stop()
        netbird.disconnect()
        repository.goOffline()
        releaseLocks()
        scope.cancel()
        super.onDestroy()
    }

    private fun shutdown() {
        bringUpJob?.cancel()
        runningOnNetBird = null
        requestTone.stop()
        repository.goOffline()
        netbird.disconnect()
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
        const val ACTION_ACCEPT_REQUEST = "pro.devapp.walkietalkiek.action.ACCEPT_REQUEST"
        const val ACTION_ACCEPT_CALL = "pro.devapp.walkietalkiek.action.ACCEPT_CALL"
        const val ACTION_DECLINE_CALL = "pro.devapp.walkietalkiek.action.DECLINE_CALL"
        const val ACTION_DECLINE_REQUEST = "pro.devapp.walkietalkiek.action.DECLINE_REQUEST"
        const val EXTRA_KEY = "key"
        private const val ACTION_RESTART = "pro.devapp.walkietalkiek.action.RESTART"
        private const val MIC_RELEASE_DELAY_MS = 500L
        private val RETRY_DELAYS_MS = longArrayOf(5_000, 10_000, 20_000, 30_000)

        /** Tears the link down and brings it up again, e.g. after the transport setting changed. */
        fun restart(context: Context) {
            val intent = Intent(context, LinkService::class.java).setAction(ACTION_RESTART)
            ContextCompat.startForegroundService(context, intent)
        }

        fun start(context: Context) {
            val intent = Intent(context, LinkService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LinkService::class.java).setAction(ACTION_STOP))
        }
    }
}
