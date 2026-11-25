package com.example.network

import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket

object NetworkUtils {

    data class DiscoveredAddresses(
        val primaryIp: String,
        val allIps: List<String>,
    )

    fun findLocalIpv4Addresses(): DiscoveredAddresses {
        val prioritized = ArrayList<Pair<Int, String>>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (iface in interfaces.toList()) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                for (addr in iface.inetAddresses.toList()) {
                    if (addr.isLoopbackAddress || addr !is Inet4Address) continue
                    val host = addr.hostAddress ?: continue
                    val priority = when {
                        // Android Hotspot / SoftAP / Wi-Fi Direct interfaces usually take highest priority
                        name.startsWith("ap") || name.contains("softap") || name.startsWith("swlan") -> 0
                        host.startsWith("192.168.43.") || host.startsWith("192.168.49.") -> 1
                        name.startsWith("wlan1") || name.startsWith("p2p") -> 2
                        name.startsWith("wlan") -> 3
                        host.startsWith("192.168.") -> 4
                        host.startsWith("10.") || host.startsWith("172.") -> 5
                        else -> 6
                    }
                    prioritized.add(priority to host)
                }
            }
        }

        val sortedUnique = prioritized
            .sortedBy { it.first }
            .map { it.second }
            .distinct()

        return if (sortedUnique.isEmpty()) {
            DiscoveredAddresses(primaryIp = "127.0.0.1", allIps = emptyList())
        } else {
            DiscoveredAddresses(primaryIp = sortedUnique.first(), allIps = sortedUnique)
        }
    }

    fun openServerSocket(preferredPort: Int = 8080): ServerSocket {
        return try {
            ServerSocket(preferredPort).apply { reuseAddress = true }
        } catch (_: Exception) {
            ServerSocket(0).apply { reuseAddress = true }
        }
    }
}
