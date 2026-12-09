package pro.devapp.walkietalkiek.link

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import timber.log.Timber
import java.net.Inet4Address
import java.net.NetworkInterface

/** An address other devices can use to reach this phone. */
data class LocalAddress(
    val address: String,
    val interfaceName: String,
    /** 100.64.0.0/10: NetBird (and most WireGuard/Tailscale-style overlays) live here. */
    val isOverlay: Boolean
)

/**
 * Reports network changes (Wi-Fi ↔ cellular, VPN up/down) so the link can probe and
 * redial immediately instead of waiting for timeouts.
 */
class NetworkMonitor(context: Context) {
    private val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null

    @Synchronized
    fun start(onChange: () -> Unit) {
        if (callback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = onChange()
            override fun onLost(network: Network) = onChange()
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = onChange()
        }
        runCatching { connectivity.registerDefaultNetworkCallback(cb) }
            .onSuccess { callback = cb }
            .onFailure { Timber.w(it, "network callback registration failed") }
    }

    @Synchronized
    fun stop() {
        callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        callback = null
    }

    fun localAddresses(): List<LocalAddress> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { nif ->
                nif.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .map { LocalAddress(it.hostAddress.orEmpty(), nif.name, isCgnat(it)) }
            }
            .sortedByDescending { it.isOverlay }
    }.getOrElse {
        Timber.w(it, "listing addresses failed")
        emptyList()
    }

    private fun isCgnat(address: Inet4Address): Boolean {
        val bytes = address.address
        val first = bytes[0].toInt() and 0xFF
        val second = bytes[1].toInt() and 0xFF
        return first == 100 && second in 64..127
    }
}
