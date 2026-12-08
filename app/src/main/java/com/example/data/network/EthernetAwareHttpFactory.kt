package com.example.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/**
 * Builds OkHttpClient instances that:
 * 1. Prefer IPv4 before IPv6 (avoids IPv6 stalls on USB Ethernet adapters/routers).
 * 2. Explicitly resolve DNS & bind sockets to active/USB-Ethernet networks even when
 *    Airplane Mode is active on Android 10 / MIUI 12.
 */
object EthernetAwareHttpFactory {

    private val sharedConnectionPool = okhttp3.ConnectionPool(6, 5, TimeUnit.MINUTES)

    fun createBuilder(
        context: Context?,
        connectTimeoutSeconds: Long,
        readTimeoutSeconds: Long,
        writeTimeoutSeconds: Long = 30,
        pingIntervalSeconds: Long = 0
    ): OkHttpClient.Builder {
        val appContext = context?.applicationContext
        val cm = appContext?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

        val builder = OkHttpClient.Builder()
            .connectionPool(sharedConnectionPool)
            .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(writeTimeoutSeconds, TimeUnit.SECONDS)

        if (pingIntervalSeconds > 0) {
            builder.pingInterval(pingIntervalSeconds, TimeUnit.SECONDS)
        }

        if (cm != null) {
            builder
                .dns(EthernetFirstDns(cm))
                .socketFactory(EthernetFirstSocketFactory(cm))
        }

        return builder
    }

    fun isInternetAvailable(context: Context?): Boolean {
        val cm = context?.applicationContext
            ?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val net = findBestNetwork(cm) ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    enum class NetworkTransportType {
        WIFI,
        CELLULAR,
        ETHERNET,
        VPN,
        OTHER,
        OFFLINE
    }

    fun classifyNetworkTransport(context: Context?): NetworkTransportType {
        val cm = context?.applicationContext
            ?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return NetworkTransportType.OFFLINE
        val net = findBestNetwork(cm) ?: return NetworkTransportType.OFFLINE
        val caps = cm.getNetworkCapabilities(net) ?: return NetworkTransportType.OFFLINE
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return NetworkTransportType.OFFLINE
        }
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransportType.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransportType.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransportType.CELLULAR
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkTransportType.VPN
            else -> NetworkTransportType.OTHER
        }
    }

    fun isMeteredConnection(context: Context?): Boolean {
        val cm = context?.applicationContext
            ?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val transport = classifyNetworkTransport(context)
        if (transport == NetworkTransportType.CELLULAR) return true
        return try {
            cm.isActiveNetworkMetered
        } catch (_: Exception) {
            false
        }
    }

    fun describeActiveNetwork(context: Context?): String {
        return when (classifyNetworkTransport(context)) {
            NetworkTransportType.ETHERNET -> "USB Ethernet (LAN)"
            NetworkTransportType.WIFI -> "Wi-Fi"
            NetworkTransportType.CELLULAR -> "Mobile Data"
            NetworkTransportType.VPN -> "VPN"
            NetworkTransportType.OTHER -> "Connected"
            NetworkTransportType.OFFLINE -> "Offline / No active route"
        }
    }

    fun probeUrl(context: Context?, url: String): String {
        val client = createBuilder(
            context = context,
            connectTimeoutSeconds = 8,
            readTimeoutSeconds = 8,
            writeTimeoutSeconds = 8
        ).build()
        val req = okhttp3.Request.Builder()
            .url(url)
            .addHeader("User-Agent", "Jarvis-Android-App")
            .get()
            .build()
        val start = System.currentTimeMillis()
        return try {
            client.newCall(req).execute().use { resp ->
                val ms = System.currentTimeMillis() - start
                "HTTP ${resp.code} (${ms}ms)"
            }
        } catch (e: Exception) {
            "${e.javaClass.simpleName}: ${e.message ?: "Failed"}"
        }
    }

    @Suppress("DEPRECATION")
    private fun findBestNetwork(cm: ConnectivityManager): Network? {
        return try {
            val active = cm.activeNetwork
            val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
            if (active != null &&
                activeCaps != null &&
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            ) {
                return active
            }

            val networks = cm.allNetworks
            // Prefer validated USB Ethernet when Airplane Mode disables Wi-Fi/Cellular
            networks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps != null &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            } ?: networks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps != null &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            } ?: if (active != null &&
                activeCaps != null &&
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            ) {
                active
            } else {
                networks.firstOrNull { net ->
                    val caps = cm.getNetworkCapabilities(net)
                    caps != null &&
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                } ?: networks.firstOrNull { net ->
                    val caps = cm.getNetworkCapabilities(net)
                    caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun shouldBindExplicitNetwork(cm: ConnectivityManager, best: Network?): Boolean {
        if (best == null) return false
        val active = try {
            cm.activeNetwork
        } catch (_: Throwable) {
            null
        }
        // Only bind explicit network sockets when bypassing offline/Airplane active route (e.g., USB Ethernet)
        if (active != null && best == active) {
            return false
        }
        val caps = try {
            cm.getNetworkCapabilities(best)
        } catch (_: Throwable) {
            null
        }
        return caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true || active == null
    }

    private class EthernetFirstDns(
        private val cm: ConnectivityManager
    ) : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val network = findBestNetwork(cm)
            val preferExplicit = shouldBindExplicitNetwork(cm, network)
            val rawAddresses = try {
                if (preferExplicit && network != null) {
                    network.getAllByName(hostname).toList()
                } else {
                    Dns.SYSTEM.lookup(hostname)
                }
            } catch (_: Throwable) {
                try {
                    if (network != null && !preferExplicit) {
                        network.getAllByName(hostname).toList()
                    } else {
                        Dns.SYSTEM.lookup(hostname)
                    }
                } catch (_: Throwable) {
                    emptyList()
                }
            }

            if (rawAddresses.isEmpty()) {
                throw UnknownHostException("Unable to resolve $hostname")
            }

            // Sort IPv4 first so USB-Ethernet routers without IPv6 routing connect immediately
            return rawAddresses.distinct().sortedBy { if (it is Inet4Address) 0 else 1 }
        }
    }

    private class EthernetFirstSocketFactory(
        private val cm: ConnectivityManager
    ) : SocketFactory() {

        private fun delegate(): SocketFactory {
            val best = findBestNetwork(cm)
            return if (shouldBindExplicitNetwork(cm, best)) {
                try {
                    best?.socketFactory ?: getDefault()
                } catch (_: Throwable) {
                    getDefault()
                }
            } else {
                getDefault()
            }
        }

        override fun createSocket(): Socket = try {
            delegate().createSocket()
        } catch (_: Throwable) {
            getDefault().createSocket()
        }

        override fun createSocket(host: String?, port: Int): Socket = try {
            delegate().createSocket(host, port)
        } catch (_: Throwable) {
            getDefault().createSocket(host, port)
        }

        override fun createSocket(
            host: String?,
            port: Int,
            localHost: InetAddress?,
            localPort: Int
        ): Socket = try {
            delegate().createSocket(host, port, localHost, localPort)
        } catch (_: Throwable) {
            getDefault().createSocket(host, port, localHost, localPort)
        }

        override fun createSocket(host: InetAddress?, port: Int): Socket = try {
            delegate().createSocket(host, port)
        } catch (_: Throwable) {
            getDefault().createSocket(host, port)
        }

        override fun createSocket(
            address: InetAddress?,
            port: Int,
            localAddress: InetAddress?,
            localPort: Int
        ): Socket = try {
            delegate().createSocket(address, port, localAddress, localPort)
        } catch (_: Throwable) {
            getDefault().createSocket(address, port, localAddress, localPort)
        }
    }
}
