package it.tvlauncher.home.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import java.net.Inet4Address

/** Finds this device's LAN address and, when ADB over TCP is enabled, its port. */
object DeviceAddress {
    fun format(ip: String?, port: Int?): String? = when {
        ip.isNullOrEmpty() -> null
        port == null -> ip
        else -> "$ip:$port"
    }

    fun parsePort(raw: String?): Int? = raw?.trim()?.toIntOrNull()?.takeIf { it in 1..65535 }

    /** IPv4 address of the default network, or null when offline. */
    fun ip(cm: ConnectivityManager): String? {
        val net = cm.activeNetwork ?: return null
        return cm.getLinkProperties(net)?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }

    /**
     * Port set by `adb tcpip <port>`. The random port of Android's "Wireless debugging" is not
     * exposed to apps, so that mode returns null and only the IP is shown.
     */
    fun adbPort(): Int? = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("getprop", "service.adb.tcp.port"))
        parsePort(p.inputStream.bufferedReader().use { it.readText() })
    }.getOrNull()

    /** Calls [onChange] with the current "ip[:port]" text now and on every default-network change. */
    fun watch(context: Context, onChange: (String?) -> Unit): () -> Unit {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = publish()
            override fun onLost(network: Network) = publish()
            override fun onLinkPropertiesChanged(network: Network, lp: android.net.LinkProperties) = publish()
            fun publish() = onChange(format(ip(cm), adbPort()))
        }
        onChange(format(ip(cm), adbPort()))
        cm.registerDefaultNetworkCallback(cb)
        return { runCatching { cm.unregisterNetworkCallback(cb) } }
    }
}
