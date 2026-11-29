package io.github.shaonialife.carptocar.zeeho

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.MacAddress
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import java.net.Inet4Address
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Selects the actual dashboard Wi-Fi Network and holds its callback for session lifetime. */
class ZeehoNetworkSelector(context: Context) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)

    data class Visible(val candidate: ZeehoDashboardProfile.Candidate, val network: Network)

    class Lease internal constructor(
        val network: Network,
        override val localIp: String,
        override val targetIp: String,
        private val manager: ConnectivityManager,
        private val callback: ConnectivityManager.NetworkCallback?,
        private val lost: AtomicBoolean,
    ) : ZeehoOutputLink {
        override val isLost get() = lost.get()
        override fun canReuse(): Boolean {
            if (lost.get()) return false
            val caps = manager.getNetworkCapabilities(network)
            val current = manager.getLinkProperties(network)?.linkAddresses
                ?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress
            val valid = ZeehoLinkFreshness.matches(current, targetIp, localIp, targetIp,
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true)
            if (!valid) lost.set(true)
            return valid
        }
        override fun bindSocket(socket: Socket) = network.bindSocket(socket)
        override fun close() {
            callback?.let { runCatching { manager.unregisterNetworkCallback(it) } }
        }
    }

    fun visible(): List<Visible> {
        val networks = manager.allNetworks.mapNotNull { network ->
            val caps = manager.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return@mapNotNull null
            val localIp = ipv4(manager.getLinkProperties(network)) ?: return@mapNotNull null
            val info = caps.transportInfo as? WifiInfo
            Visible(ZeehoDashboardProfile.Candidate(network.networkHandle, plain(info?.ssid),
                plain(info?.bssid), localIp), network)
        }
        if (networks.size != 1 || networks[0].candidate.ssid != null) return networks
        @Suppress("DEPRECATION")
        val info = runCatching { wifi?.connectionInfo }.getOrNull()
        if (info == null || info.networkId < 0) return networks
        val only = networks[0]
        return listOf(Visible(ZeehoDashboardProfile.Candidate(only.candidate.id, plain(info.ssid),
            plain(info.bssid), only.candidate.localIpv4), only.network))
    }

    /** Called from a worker. Never creates an unconstrained request for arbitrary Wi-Fi. */
    fun acquire(profile: ZeehoDashboardProfile, explicitHandle: Long?, credential: String?,
                onLost: () -> Unit): Lease? {
        require(profile.valid()) { "仪表档案无效" }
        val listed = visible()
        val selected = profile.select(listed.map { it.candidate }, explicitHandle)
        if (selected != null) {
            val network = listed.first { it.candidate.id == selected.id }.network
            return watch(network, selected.localIpv4, profile.targetIp, onLost)
        }
        if (!profile.canRequestNetwork(!credential.isNullOrEmpty())) return null
        val builder = WifiNetworkSpecifier.Builder().setSsid(profile.ssid!!)
        profile.bssid?.let { builder.setBssid(MacAddress.fromString(it)) }
        when (profile.security) {
            ZeehoDashboardProfile.Security.OPEN -> Unit
            ZeehoDashboardProfile.Security.WPA2 -> builder.setWpa2Passphrase(credential!!)
            ZeehoDashboardProfile.Security.WPA3 -> builder.setWpa3Passphrase(credential!!)
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(builder.build()).build()
        val ready = CountDownLatch(1)
        val acquired = AtomicReference<Network?>()
        val local = AtomicReference<String?>()
        val lost = AtomicBoolean(false)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                acquired.set(network)
                ipv4(manager.getLinkProperties(network))?.let { local.set(it); ready.countDown() }
            }
            override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
                ipv4(properties)?.let { acquired.set(network); local.set(it); ready.countDown() }
            }
            override fun onUnavailable() { ready.countDown() }
            override fun onLost(network: Network) {
                if (network == acquired.get() && lost.compareAndSet(false, true)) onLost()
            }
        }
        manager.requestNetwork(request, callback, 25_000)
        val arrived = try { ready.await(26, TimeUnit.SECONDS) }
        catch (error: InterruptedException) { Thread.currentThread().interrupt(); false }
        val network = acquired.get()
        val ip = local.get()
        if (!arrived || network == null || ip == null || lost.get()) {
            runCatching { manager.unregisterNetworkCallback(callback) }
            return null
        }
        return Lease(network, ip, profile.targetIp, manager, callback, lost)
    }

    private fun watch(network: Network, localIp: String, targetIp: String, onLost: () -> Unit): Lease {
        val lost = AtomicBoolean(false)
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(networkLost: Network) {
                if (networkLost == network && lost.compareAndSet(false, true)) onLost()
            }
        }
        manager.registerNetworkCallback(request, callback)
        return Lease(network, localIp, targetIp, manager, callback, lost)
    }

    private fun ipv4(properties: LinkProperties?): String? = properties?.linkAddresses
        ?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress

    private fun plain(value: String?): String? = value?.trim()?.removeSurrounding("\"")
        ?.takeUnless { it.isBlank() || it.equals("<unknown ssid>", true) || it == "02:00:00:00:00:00" }
}
