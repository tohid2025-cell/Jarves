package com.example.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.example.diagnostics.JarvisTerminalLog
import com.example.diagnostics.TerminalCategory
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/**
 * Metadata describing the network selected for binding an OkHttp/WebSocket connection.
 */
data class NetworkSelectionInfo(
    val network: Network?,
    val networkId: String,
    val transportLabel: String,
    val isEthernetOrWifi: Boolean,
    val hasInternet: Boolean,
    val isValidated: Boolean,
    val isActiveDefault: Boolean,
    val fallbackNote: String = ""
)

/**
 * Builds OkHttpClient instances that:
 * 1. Prefer IPv4 before IPv6 (avoids IPv6 stalls on USB Ethernet adapters/routers).
 * 2. Explicitly resolve DNS & bind sockets via `network.socketFactory` whenever the chosen
 *    network is Ethernet or Wi-Fi (even if it is already `cm.activeNetwork`), and falls back
 *    to the next validated network if the default network lacks `NET_CAPABILITY_VALIDATED`.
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
                .dns(EthernetFirstDns(cm, logStages = false, component = "EthernetAwareHttpFactory"))
                .socketFactory(EthernetFirstSocketFactory(cm, logStages = false, component = "EthernetAwareHttpFactory"))
        }

        return builder
    }

    /**
     * Explicitly selects the best validated Ethernet/Wi-Fi/active network and configures
     * dedicated stage-logging DNS and `network.socketFactory` bindings on [builder].
     */
    fun applyExplicitNetworkBindingWithLogging(
        context: Context?,
        builder: OkHttpClient.Builder,
        component: String,
        retryNumber: Int? = null
    ): NetworkSelectionInfo {
        val cm = context?.applicationContext
            ?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            val empty = NetworkSelectionInfo(
                network = null,
                networkId = "none",
                transportLabel = "Offline",
                isEthernetOrWifi = false,
                hasInternet = false,
                isValidated = false,
                isActiveDefault = false,
                fallbackNote = "ConnectivityManager unavailable"
            )
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.NETWORK,
                stage = "NETWORK_SELECT",
                component = component,
                retryNumber = retryNumber,
                message = "ConnectivityManager unavailable; using default sockets"
            )
            return empty
        }

        val info = inspectBestNetwork(cm)
        if (info.fallbackNote.isNotBlank()) {
            JarvisTerminalLog.recordWarn(
                category = TerminalCategory.NETWORK,
                stage = "NETWORK_SELECT",
                component = component,
                retryNumber = retryNumber,
                message = "Network fallback: ${info.fallbackNote}",
                reason = info.fallbackNote
            )
        }
        JarvisTerminalLog.recordOk(
            category = TerminalCategory.NETWORK,
            stage = "NETWORK_SELECT",
            component = component,
            retryNumber = retryNumber,
            message = "Selected net=${info.transportLabel} id=${info.networkId} active=${info.isActiveDefault} internet=${info.hasInternet} validated=${info.isValidated} explicitBind=${info.network != null && info.isEthernetOrWifi}"
        )

        val fixedNet = if (info.network != null && info.isEthernetOrWifi) info.network else null
        builder
            .dns(
                EthernetFirstDns(
                    cm = cm,
                    preferredNetwork = fixedNet,
                    logStages = true,
                    component = component,
                    retryNumber = retryNumber
                )
            )
            .socketFactory(
                EthernetFirstSocketFactory(
                    cm = cm,
                    preferredNetwork = fixedNet,
                    logStages = true,
                    component = component,
                    retryNumber = retryNumber
                )
            )
        return info
    }

    fun getCurrentNetworkSnapshot(context: Context?): Pair<String, Boolean> {
        val cm = context?.applicationContext
            ?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "OFFLINE" to false
        val info = inspectBestNetwork(cm)
        return info.transportLabel to info.isValidated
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
        return classifyCaps(caps)
    }

    private fun classifyCaps(caps: NetworkCapabilities?): NetworkTransportType {
        if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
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

    private fun labelForCaps(caps: NetworkCapabilities?): String {
        return when (classifyCaps(caps)) {
            NetworkTransportType.ETHERNET -> "ETHERNET"
            NetworkTransportType.WIFI -> "WIFI"
            NetworkTransportType.CELLULAR -> "CELLULAR"
            NetworkTransportType.VPN -> "VPN"
            NetworkTransportType.OTHER -> "OTHER"
            NetworkTransportType.OFFLINE -> "OFFLINE"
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
    fun inspectBestNetwork(cm: ConnectivityManager): NetworkSelectionInfo {
        return try {
            val active = cm.activeNetwork
            val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
            val activeInternet = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val activeValidated = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

            if (active != null && activeInternet && activeValidated) {
                val label = labelForCaps(activeCaps)
                return NetworkSelectionInfo(
                    network = active,
                    networkId = active.toString(),
                    transportLabel = label,
                    isEthernetOrWifi = activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                        activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                    hasInternet = true,
                    isValidated = true,
                    isActiveDefault = true
                )
            }

            val fallbackPrefix = if (active != null) {
                "Active net=${labelForCaps(activeCaps)} id=$active lacks validated internet (internet=$activeInternet, validated=$activeValidated)"
            } else {
                "No active default network"
            }

            val networks = cm.allNetworks
            val validatedEth = networks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps != null &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            }
            val validatedWifi = networks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps != null &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }
            val validatedAny = networks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps != null &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }

            val chosenValidated = validatedEth ?: validatedWifi ?: validatedAny
            if (chosenValidated != null) {
                val caps = cm.getNetworkCapabilities(chosenValidated)
                return NetworkSelectionInfo(
                    network = chosenValidated,
                    networkId = chosenValidated.toString(),
                    transportLabel = labelForCaps(caps),
                    isEthernetOrWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true ||
                        caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
                    hasInternet = true,
                    isValidated = true,
                    isActiveDefault = chosenValidated == active,
                    fallbackNote = "$fallbackPrefix -> fell back to validated ${labelForCaps(caps)} id=$chosenValidated"
                )
            }

            val unvalidatedCandidate = if (active != null && activeInternet) {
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

            if (unvalidatedCandidate != null) {
                val caps = cm.getNetworkCapabilities(unvalidatedCandidate)
                return NetworkSelectionInfo(
                    network = unvalidatedCandidate,
                    networkId = unvalidatedCandidate.toString(),
                    transportLabel = labelForCaps(caps),
                    isEthernetOrWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true ||
                        caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
                    hasInternet = true,
                    isValidated = false,
                    isActiveDefault = unvalidatedCandidate == active,
                    fallbackNote = "$fallbackPrefix -> no validated network found; using unvalidated ${labelForCaps(caps)} id=$unvalidatedCandidate"
                )
            }

            NetworkSelectionInfo(
                network = null,
                networkId = "none",
                transportLabel = "OFFLINE",
                isEthernetOrWifi = false,
                hasInternet = false,
                isValidated = false,
                isActiveDefault = false,
                fallbackNote = "$fallbackPrefix -> no internet-capable network found"
            )
        } catch (t: Throwable) {
            NetworkSelectionInfo(
                network = null,
                networkId = "err",
                transportLabel = "OFFLINE",
                isEthernetOrWifi = false,
                hasInternet = false,
                isValidated = false,
                isActiveDefault = false,
                fallbackNote = "Network lookup error: ${t.javaClass.simpleName}: ${t.message}"
            )
        }
    }

    private fun findBestNetwork(cm: ConnectivityManager): Network? = inspectBestNetwork(cm).network

    private fun shouldBindExplicitNetwork(cm: ConnectivityManager, best: Network?): Boolean {
        if (best == null) return false
        val caps = try {
            cm.getNetworkCapabilities(best)
        } catch (_: Throwable) {
            null
        } ?: return false
        // Explicitly bind network.socketFactory for Ethernet or Wi-Fi (even when active default),
        // fixing USB-C Ethernet routing quirks on Android.
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        ) {
            return true
        }
        val active = try {
            cm.activeNetwork
        } catch (_: Throwable) {
            null
        }
        return active == null || best != active
    }

    private class EthernetFirstDns(
        private val cm: ConnectivityManager,
        private val preferredNetwork: Network? = null,
        private val logStages: Boolean,
        private val component: String,
        private val retryNumber: Int? = null
    ) : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val network = preferredNetwork ?: findBestNetwork(cm)
            val preferExplicit = preferredNetwork != null || shouldBindExplicitNetwork(cm, network)
            var usedSource = if (preferExplicit && network != null) "Network($network)" else "Dns.SYSTEM"
            val rawAddresses = try {
                if (preferExplicit && network != null) {
                    network.getAllByName(hostname).toList()
                } else {
                    Dns.SYSTEM.lookup(hostname)
                }
            } catch (firstErr: Throwable) {
                if (logStages) {
                    JarvisTerminalLog.recordWarn(
                        category = TerminalCategory.NETWORK,
                        stage = "DNS_RESOLVE",
                        component = "$component.Dns",
                        retryNumber = retryNumber,
                        message = "DNS primary failed for $hostname via $usedSource; trying fallback",
                        reason = "${firstErr.javaClass.simpleName}: ${firstErr.message}"
                    )
                }
                try {
                    if (network != null && !preferExplicit) {
                        usedSource = "Network($network)"
                        network.getAllByName(hostname).toList()
                    } else {
                        usedSource = "Dns.SYSTEM"
                        Dns.SYSTEM.lookup(hostname)
                    }
                } catch (secondErr: Throwable) {
                    if (logStages) {
                        JarvisTerminalLog.recordFailure(
                            category = TerminalCategory.NETWORK,
                            stage = "DNS_RESOLVE",
                            component = "$component.Dns",
                            retryNumber = retryNumber,
                            message = "DNS resolve failed for $hostname",
                            throwable = secondErr
                        )
                    }
                    emptyList()
                }
            }

            if (rawAddresses.isEmpty()) {
                throw UnknownHostException("Unable to resolve $hostname")
            }

            // Sort IPv4 first so USB-Ethernet routers without IPv6 routing connect immediately
            val sorted = rawAddresses.distinct().sortedBy { if (it is Inet4Address) 0 else 1 }
            if (logStages) {
                val ips = sorted.take(6).joinToString(",") { it.hostAddress ?: it.toString() }
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "DNS_RESOLVE",
                    component = "$component.Dns",
                    retryNumber = retryNumber,
                    message = "Resolved $hostname -> [$ips] via $usedSource"
                )
            }
            return sorted
        }
    }

    private class EthernetFirstSocketFactory(
        private val cm: ConnectivityManager,
        private val preferredNetwork: Network? = null,
        private val logStages: Boolean,
        private val component: String,
        private val retryNumber: Int? = null
    ) : SocketFactory() {

        private fun resolveDelegate(): Pair<SocketFactory, String> {
            val best = preferredNetwork ?: findBestNetwork(cm)
            val explicit = preferredNetwork != null || shouldBindExplicitNetwork(cm, best)
            if (explicit && best != null) {
                return try {
                    best.socketFactory to "Network($best)"
                } catch (t: Throwable) {
                    if (logStages) {
                        JarvisTerminalLog.recordWarn(
                            category = TerminalCategory.NETWORK,
                            stage = "TCP_CONNECT",
                            component = "$component.SocketFactory",
                            retryNumber = retryNumber,
                            message = "Bound socketFactory unavailable for $best; falling back to default",
                            reason = "${t.javaClass.simpleName}: ${t.message}"
                        )
                    }
                    getDefault() to "DefaultSocketFactory"
                }
            }
            return getDefault() to "DefaultSocketFactory"
        }

        private fun logSocketBound(source: String, socket: Socket? = null, err: Throwable? = null) {
            if (!logStages) return
            if (err != null) {
                JarvisTerminalLog.recordFailure(
                    category = TerminalCategory.NETWORK,
                    stage = "TCP_CONNECT",
                    component = "$component.SocketFactory",
                    retryNumber = retryNumber,
                    message = "Socket create failed via $source",
                    throwable = err
                )
            } else {
                val local = socket?.localSocketAddress?.toString() ?: "unbound"
                JarvisTerminalLog.recordOk(
                    category = TerminalCategory.NETWORK,
                    stage = "TCP_CONNECT",
                    component = "$component.SocketFactory",
                    retryNumber = retryNumber,
                    message = "Socket created via $source local=$local"
                )
            }
        }

        override fun createSocket(): Socket {
            val (factory, src) = resolveDelegate()
            return try {
                factory.createSocket().also { logSocketBound(src, it) }
            } catch (t: Throwable) {
                logSocketBound(src, err = t)
                getDefault().createSocket()
            }
        }

        override fun createSocket(host: String?, port: Int): Socket {
            val (factory, src) = resolveDelegate()
            return try {
                factory.createSocket(host, port).also { logSocketBound(src, it) }
            } catch (t: Throwable) {
                logSocketBound(src, err = t)
                getDefault().createSocket(host, port)
            }
        }

        override fun createSocket(
            host: String?,
            port: Int,
            localHost: InetAddress?,
            localPort: Int
        ): Socket {
            val (factory, src) = resolveDelegate()
            return try {
                factory.createSocket(host, port, localHost, localPort).also { logSocketBound(src, it) }
            } catch (t: Throwable) {
                logSocketBound(src, err = t)
                getDefault().createSocket(host, port, localHost, localPort)
            }
        }

        override fun createSocket(host: InetAddress?, port: Int): Socket {
            val (factory, src) = resolveDelegate()
            return try {
                factory.createSocket(host, port).also { logSocketBound(src, it) }
            } catch (t: Throwable) {
                logSocketBound(src, err = t)
                getDefault().createSocket(host, port)
            }
        }

        override fun createSocket(
            address: InetAddress?,
            port: Int,
            localAddress: InetAddress?,
            localPort: Int
        ): Socket {
            val (factory, src) = resolveDelegate()
            return try {
                factory.createSocket(address, port, localAddress, localPort).also { logSocketBound(src, it) }
            } catch (t: Throwable) {
                logSocketBound(src, err = t)
                getDefault().createSocket(address, port, localAddress, localPort)
            }
        }
    }
}
