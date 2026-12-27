package com.junqi.game.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Locale

data class LocalNetworkInfo(
    val primaryIp: String?,
    val allIps: List<String>,
    val broadcastAddresses: List<InetAddress>,
    val gatewayIp: String?
)

/**
 * Discovers local Wi-Fi and mobile SoftAP hotspot IPv4 addresses, broadcast addresses,
 * and default IPv4 gateway (useful as one-tap host IP hint when connected to a phone hotspot).
 */
object NetworkAddressHelper {

    fun inspectLocalNetwork(context: Context): LocalNetworkInfo {
        val preferredIps = mutableListOf<String>()
        val otherIps = mutableListOf<String>()
        val broadcasts = linkedSetOf<InetAddress>()

        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isPointToPoint) continue
                val name = nif.name.orEmpty().lowercase(Locale.US)
                // Skip cellular/VPN tunnel interfaces
                if (name.startsWith("rmnet") || name.startsWith("ccmni") ||
                    name.startsWith("tun") || name.startsWith("ppp") ||
                    name.startsWith("pdp")
                ) {
                    continue
                }

                val isPreferred = name.startsWith("wlan") || name.startsWith("ap") ||
                    name.startsWith("swlan") || name.startsWith("softap") ||
                    name.startsWith("eth")

                for (ifaceAddr in nif.interfaceAddresses) {
                    val addr = ifaceAddr.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (isPreferred) preferredIps.add(ip) else otherIps.add(ip)
                        ifaceAddr.broadcast?.let { broadcasts.add(it) }
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // Always include limited broadcast fallback
        runCatching { broadcasts.add(InetAddress.getByName("255.255.255.255")) }

        val allIps = (preferredIps + otherIps).distinct()
        val primaryIp = preferredIps.firstOrNull { isPrivateIpv4(it) }
            ?: allIps.firstOrNull { isPrivateIpv4(it) }
            ?: allIps.firstOrNull()

        val gatewayIp = detectWifiGatewayIp(context)
        return LocalNetworkInfo(
            primaryIp = primaryIp,
            allIps = allIps,
            broadcastAddresses = broadcasts.toList(),
            gatewayIp = gatewayIp?.takeIf { it !in allIps }
        )
    }

    private fun detectWifiGatewayIp(context: Context): String? {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return null
            val activeNetwork = cm.activeNetwork ?: return null
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return null
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) {
                return null
            }
            val linkProps = cm.getLinkProperties(activeNetwork) ?: return null
            linkProps.routes
                .firstOrNull { route ->
                    route.isDefaultRoute &&
                        route.gateway is Inet4Address &&
                        !route.gateway!!.isAnyLocalAddress
                }
                ?.gateway
                ?.hostAddress
        } catch (_: Throwable) {
            null
        }
    }

    private fun isPrivateIpv4(ip: String): Boolean =
        ip.startsWith("192.168.") || ip.startsWith("10.") || ip.matches(Regex("^172\\.(1[6-9]|2\\d|3[0-1])\\..*"))
}
