package dev.uint.qrserv.net

import android.content.Context
import android.provider.Settings
import dev.uint.qrserv.data.AddressGroup
import dev.uint.qrserv.data.InterfaceAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket

enum class LinkKind {
    /** A network this device joined. */
    LOCAL,

    /** A network this device hosts itself, such as a hotspot. */
    HOSTED,
    VPN,
    CELLULAR,
}

private val VpnInterfacePrefixes = listOf("tun", "ppp", "ipsec", "wg")
private val CellularInterfacePrefixes = listOf("rmnet", "ccmni", "wwan", "pdp")

fun linkKindOf(interfaceName: String, reported: Map<String, LinkKind>): LinkKind {
    val base = interfaceName.removePrefix("v4-")
    return reported[base] ?: when {
        VpnInterfacePrefixes.any { base.startsWith(it) } -> LinkKind.VPN
        CellularInterfacePrefixes.any { base.startsWith(it) } -> LinkKind.CELLULAR
        else -> LinkKind.LOCAL
    }
}

object NetworkUtils {

    /**
     * Local addresses, most likely to be reachable from another device first: a joined network, then one this
     * device hosts, then link-local, then loopback. Within a group, Wi-Fi or Ethernet before a VPN before
     * mobile data, then IPv4 before IPv6.
     */
    suspend fun listInterfaces(reported: Map<String, LinkKind> = emptyMap()): Result<List<InterfaceAddress>> = withContext(Dispatchers.IO) {
        val candidates = mutableListOf<Candidate>()
        var failure: Exception? = null

        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                val kind = linkKindOf(networkInterface.name, reported)
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    candidateOf(addresses.nextElement(), kind)?.let(candidates::add)
                }
            }
        } catch (error: Exception) {
            failure = error
        }

        val addresses = rank(candidates)
        // A partial list is still usable; only a failure with nothing collected is reported.
        if (addresses.isEmpty() && failure != null) Result.failure(failure) else Result.success(addresses)
    }

    internal class Candidate(
        val address: String,
        val bindHost: String,
        val group: AddressGroup,
        val kind: LinkKind,
        val isIpv6: Boolean,
        val key: String,
    )

    internal fun candidateOf(addr: InetAddress, kind: LinkKind): Candidate? {
        val host = addr.hostAddress ?: return null
        return when (addr) {
            is Inet4Address -> Candidate(host, host, groupOf(addr, selfHosted(addr)), kind, isIpv6 = false, key = sortKey(addr))
            // The scope id ("%wlan0") only means something on this device.
            is Inet6Address -> Candidate(host.substringBefore('%'), host, groupOf(addr, false), kind, isIpv6 = true, key = sortKey(addr))
            else -> null
        }
    }

    internal fun rank(candidates: List<Candidate>): List<InterfaceAddress> =
        candidates.sortedWith(ByReachability).map { InterfaceAddress(it.address, it.group, it.bindHost) }

    private val ByReachability =
        compareBy<Candidate>({ it.group }, { it.kind }, { it.isIpv6 })
            // IPv4 descending, so 192.168 comes before 10.x; IPv6 ascending, so global comes before unique-
            // local.
            .thenComparator { a, b -> if (a.isIpv6) a.key.compareTo(b.key) else b.key.compareTo(a.key) }

    /**
     * This device's own hotspot or Wi-Fi Direct group-owner address, rather than one from another network's
     * DHCP.
     */
    private fun selfHosted(addr: Inet4Address): Boolean {
        val raw = addr.address
        return raw.size == 4 &&
            (raw[0].toInt() and 0xFF) == 192 &&
            (raw[1].toInt() and 0xFF) == 168 &&
            (raw[3].toInt() and 0xFF) < 2
    }

    private fun groupOf(addr: InetAddress, selfHosted: Boolean): AddressGroup = when {
        // Reaches nothing but this device.
        addr.isLoopbackAddress -> AddressGroup.LOOPBACK
        // Only reachable from the same link, and IPv6 would need the client's own zone index in the URL.
        addr.isLinkLocalAddress -> AddressGroup.LINK_LOCAL
        selfHosted -> AddressGroup.HOSTED
        else -> AddressGroup.ROUTABLE
    }

    /** Each byte as fixed-width hex, so string order is numeric order. */
    private fun sortKey(addr: InetAddress): String =
        addr.address.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    fun urlHost(ip: String): String = if (ip.contains(':')) "[$ip]" else ip

    fun isVpnLockdownEnabled(context: Context): Boolean = runCatching {
        Settings.Secure.getInt(context.contentResolver, "always_on_vpn_lockdown", 0) == 1
    }.getOrDefault(false)

    suspend fun isPortUsed(port: Int): Boolean = withContext(Dispatchers.IO) {
        if (port <= 0) return@withContext false
        try {
            ServerSocket(port).use { }
            false
        } catch (_: Exception) {
            true
        }
    }
}
