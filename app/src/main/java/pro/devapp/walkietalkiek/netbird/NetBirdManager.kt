package pro.devapp.walkietalkiek.netbird

import android.content.Context
import android.os.Build
import io.nbbridge.nbbridge.Nbbridge
import io.nbbridge.nbbridge.Node
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pro.devapp.walkietalkiek.engine.Transport
import pro.devapp.walkietalkiek.BuildConfig
import timber.log.Timber
import java.io.File

sealed interface NetBirdState {
    /** Built-in NetBird is not in use, or not started. */
    data object Off : NetBirdState

    /** Not registered yet and no setup key was given. */
    data object NeedsKey : NetBirdState
    data object Connecting : NetBirdState
    data class Online(val ip: String) : NetBirdState
    data class Failed(val message: String) : NetBirdState
}

/**
 * Owns the embedded NetBird peer: whether it is used, its registration, and its lifecycle.
 *
 * The setup key is only needed once. NetBird then stores this phone's own keys in the app's
 * private storage, and later starts need nothing. The key is therefore kept in memory just
 * long enough to register and is never written to disk by us.
 */
class NetBirdManager(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("netbird_prefs", Context.MODE_PRIVATE)
    private val stateDir = File(appContext.filesDir, "netbird")

    // Start and stop must never overlap: the Go client keeps process-wide state.
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var node: Node? = null
    private var transport: NetBirdTransport? = null
    @Volatile private var pendingKey: String? = null

    private val _useBuiltIn = MutableStateFlow(prefs.getBoolean(KEY_USE_BUILT_IN, BuildConfig.NETBIRD_SETUP_KEY.isNotEmpty()))
    /** The user's choice: carry the link through the built-in NetBird instead of the phone's network. */
    val useBuiltIn: StateFlow<Boolean> = _useBuiltIn.asStateFlow()

    private val _state = MutableStateFlow<NetBirdState>(NetBirdState.Off)
    val state: StateFlow<NetBirdState> = _state.asStateFlow()

    private val _registered = MutableStateFlow(isRegistered())
    /** This phone already has a NetBird identity (it registered with a setup key before). */
    val registered: StateFlow<Boolean> = _registered.asStateFlow()

    /** This build carries a setup key, so users need not paste one. */
    val hasBuiltInKey: Boolean = BuildConfig.NETBIRD_SETUP_KEY.isNotEmpty()

    fun setUseBuiltIn(value: Boolean) {
        _useBuiltIn.value = value
        prefs.edit().putBoolean(KEY_USE_BUILT_IN, value).apply()
    }

    /** Remembers the key in memory only, for the next [connect]. */
    fun setPendingKey(key: String) {
        pendingKey = key.trim().ifEmpty { null }
    }

    /**
     * Brings the tunnel up (registering first if needed) and returns the transport to run the
     * link on, or null with [state] saying why. Blocks for up to about a minute; call off the
     * main thread.
     */
    suspend fun connect(): Transport? = mutex.withLock {
        transport?.let { return it }

        val typed = pendingKey
        if (typed != null && isRegistered()) {
            // A key typed by the user means "register this phone again" (e.g. in another NetBird account).
            stateDir.deleteRecursively()
            _registered.value = false
        }
        // The key built into the app is the fallback, used only to register.
        val key = typed ?: BuildConfig.NETBIRD_SETUP_KEY.ifEmpty { null }
        if (!isRegistered() && key == null) {
            _state.value = NetBirdState.NeedsKey
            return null
        }
        _state.value = NetBirdState.Connecting
        return withContext(Dispatchers.IO) {
            try {
                // A registered phone logs in with its own saved keys; a key is only for registering.
                val setupKey = if (isRegistered()) "" else key.orEmpty()
                val created = Nbbridge.newNode(deviceName(), setupKey, BuildConfig.NETBIRD_MANAGEMENT_URL, stateDir.absolutePath)
                created.start(START_TIMEOUT_SECONDS)
                node = created
                pendingKey = null // registered: the key is spent, forget it
                _registered.value = true
                val ip = created.localIP().substringBefore('/')
                Timber.i("NetBird online at %s", ip)
                _state.value = NetBirdState.Online(ip)
                NetBirdTransport(created).also { transport = it }
            } catch (e: Exception) {
                Timber.w(e, "NetBird start failed")
                _state.value = NetBirdState.Failed(friendly(e))
                null
            }
        }
    }

    /** Stops the tunnel. Safe to call when it is not running; returns immediately. */
    fun disconnect() {
        scope.launch {
            mutex.withLock {
                val running = node ?: run {
                    if (_state.value !is NetBirdState.NeedsKey) _state.value = NetBirdState.Off
                    return@withLock
                }
                node = null
                transport = null
                runCatching { running.stop() }.onFailure { Timber.w(it, "NetBird stop failed") }
                _state.value = NetBirdState.Off
            }
        }
    }

    /** Stops the tunnel and deletes this phone's NetBird identity; the next start needs a new key. */
    fun forgetIdentity() {
        scope.launch {
            mutex.withLock {
                node?.let { runCatching { it.stop() } }
                node = null
                transport = null
                stateDir.deleteRecursively()
                _registered.value = false
                _state.value = NetBirdState.Off
            }
        }
    }

    /**
     * Addresses of the other phones NetBird currently knows about (those your access policy lets you
     * see). Empty when the tunnel is not up. Call off the main thread: it asks the Go client for its status.
     */
    suspend fun peerAddresses(): List<String> = withContext(Dispatchers.IO) {
        val running = node ?: return@withContext emptyList()
        runCatching { running.peersSummary() }.getOrDefault("")
            .lineSequence()
            .mapNotNull { line -> line.split('|').getOrNull(1)?.substringBefore('/')?.trim()?.takeIf { it.isNotEmpty() } }
            .distinct()
            .toList()
    }

    /** The NetBird address, while online. */
    fun address(): String? = (state.value as? NetBirdState.Online)?.ip

    private fun isRegistered() = File(stateDir, "config.json").exists()

    private fun deviceName(): String =
        Build.MODEL.replace(Regex("[^A-Za-z0-9-]"), "-").trim('-').ifEmpty { "android" } + "-lc"

    /** The Go errors are terse; point at the usual causes. */
    private fun friendly(e: Exception): String {
        val text = e.message.orEmpty()
        return when {
            text.contains("setup key", ignoreCase = true) || text.contains("PermissionDenied", ignoreCase = true) ||
                text.contains("invalid", ignoreCase = true) && text.contains("key", ignoreCase = true) ->
                "The setup key was rejected (expired, used up or wrong)."
            text.contains("deadline", ignoreCase = true) || text.contains("timeout", ignoreCase = true) ->
                "Could not reach NetBird. Check the internet connection."
            else -> text.ifEmpty { "Unknown error" }
        }
    }

    private companion object {
        const val KEY_USE_BUILT_IN = "use_built_in"
        const val START_TIMEOUT_SECONDS = 60L
    }
}
