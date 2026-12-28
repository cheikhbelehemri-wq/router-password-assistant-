package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.DhcpInfo
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import java.io.File

/**
 * Reads the MAC address of the router the phone is connected to.
 *
 * This mirrors the "Fetch" button of the reference app (AT nightmare v2.1): the BSSID of the
 * current Wi-Fi connection first, then the scan result of the same network, then the ARP table
 * entry of the default gateway.
 */
object RouterMacFetcher {

    private val MAC_REGEX = Regex("^[0-9a-fA-F]{2}(:[0-9a-fA-F]{2}){5}$")

    /** Returns a MAC as "aa:bb:cc:dd:ee:ff", or null when nothing usable was found. */
    @Suppress("DEPRECATION")
    fun fetchRouterMac(context: Context): String? {
        connectedBssid(context)?.let { return it }
        scannedBssid(context)?.let { return it }
        return arpMacForGateway(context)
    }

    @Suppress("DEPRECATION")
    private fun connectedBssid(context: Context): String? {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return null

        val direct = try { wifiManager.connectionInfo?.bssid } catch (_: Exception) { null }
        normalize(direct)?.let { return it }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = connectivityManager?.activeNetwork
            val capabilities = connectivityManager?.getNetworkCapabilities(network)
            if (capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                val info = capabilities.transportInfo as? WifiInfo
                normalize(info?.bssid)?.let { return it }
            }
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun scannedBssid(context: Context): String? {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return null
        val ssid = getConnectedWifiSsid(context) ?: return null
        val results = try { wifiManager.scanResults } catch (_: Exception) { null } ?: return null
        for (result in results) {
            val name = result.SSID?.replace("\"", "")?.trim()
            if (name == ssid) {
                normalize(result.BSSID)?.let { return it }
            }
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun arpMacForGateway(context: Context): String? {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return null
        val gateway = try { wifiManager.dhcpInfo } catch (_: Exception) { null } ?: return null
        val gatewayIp = ipv4FromInt(gateway) ?: return null

        arpLookup(gatewayIp)?.let { return it }

        try {
            val process = ProcessBuilder("/system/bin/ping", "-c", "1", "-W", "1", gatewayIp).start()
            process.waitFor()
        } catch (_: Exception) {
            return null
        }
        return arpLookup(gatewayIp)
    }

    private fun arpLookup(ip: String): String? {
        val file = File("/proc/net/arp")
        if (!file.exists()) return null
        return try {
            file.readLines().drop(1).firstNotNullOfOrNull { line ->
                val parts = line.trim().split(Regex("\\s+"))
                if (parts.size >= 4 && parts[0] == ip) normalize(parts[3]) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun ipv4FromInt(dhcp: DhcpInfo): String? {
        val value = dhcp.gateway
        if (value == 0) return null
        return "${value and 0xFF}.${(value shr 8) and 0xFF}.${(value shr 16) and 0xFF}.${(value shr 24) and 0xFF}"
    }

    private fun normalize(raw: String?): String? {
        val value = raw?.trim()?.lowercase() ?: return null
        if (!MAC_REGEX.matches(value)) return null
        if (value == "00:00:00:00:00:00" || value == "02:00:00:00:00:00") return null
        return value
    }
}
