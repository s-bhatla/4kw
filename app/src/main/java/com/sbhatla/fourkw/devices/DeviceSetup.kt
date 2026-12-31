package com.sbhatla.fourkw.devices

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.sbhatla.fourkw.domain.DeviceIcon
import java.net.Inet4Address

/**
 * How this phone reaches a computer's ActivityWatch: through Tailscale. On the computer, Tailscale Serve
 * forwards [PORT] on its tailnet address to ActivityWatch there, so only devices signed in to the owner's
 * tailnet can read it, and ActivityWatch itself keeps listening to its own computer alone. Tailnet addresses
 * stay the same on every network, so changing Wi-Fi, or being out on mobile data, never matters.
 */
object DeviceSetup {
    /** The port Tailscale Serve opens on the computer's tailnet address; ActivityWatch stays on 5600. */
    const val PORT = 5601

    /** Tailscale's Android app, to open it or get it from the Play Store. */
    const val TAILSCALE_PACKAGE = "com.tailscale.ipn"

    enum class Os(val label: String, val icon: DeviceIcon, val install: String, val where: String) {
        WINDOWS(
            "Windows",
            DeviceIcon.WINDOWS,
            "Install Tailscale from tailscale.com/download and sign in with the same account as this phone.",
            "Then open Terminal (no admin needed), paste this and press Enter.",
        ),
        MAC(
            "Mac",
            DeviceIcon.MAC,
            "Install Tailscale from the Mac App Store and sign in with the same account as this phone. Then, once, install its command-line tool from Tailscale's Settings (CLI integration).",
            "Then open Terminal, paste this and press Enter.",
        ),
        LINUX(
            "Linux",
            DeviceIcon.LINUX,
            "Install Tailscale (tailscale.com/download/linux), run sudo tailscale up and sign in with the same account as this phone.",
            "Then open a terminal, paste this and press Enter.",
        ),
    }

    /**
     * The command for [os]: shares ActivityWatch with the tailnet on [PORT], then prints the computer's
     * tailnet address to type into 4kw. Running it again changes nothing.
     */
    fun script(os: Os): String {
        val serve = "tailscale serve --bg --tcp $PORT tcp://localhost:5600"
        return when (os) {
            Os.WINDOWS -> "$serve; tailscale ip -4"
            Os.MAC -> "$serve && tailscale ip -4"
            Os.LINUX -> "sudo $serve && tailscale ip -4"
        }
    }

    /** Whether [host] is on a tailnet: an address in Tailscale's 100.64.0.0/10, or a MagicDNS name. */
    fun isTailnet(host: String): Boolean {
        if (host.endsWith(".ts.net", ignoreCase = true)) return true
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } ?: return false }
        return octets[0] == 100 && octets[1] in 64..127
    }

    /**
     * This phone's tailnet address, or null while Tailscale is off on it. Only a VPN's address counts: mobile
     * carriers hand out addresses from the same 100.64.0.0/10 range for their own NAT.
     */
    fun phoneTailnetAddress(context: Context): String? {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return vpnNetworks(cm)
            .flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty() }
            .map { it.address }
            .filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
            .firstOrNull { isTailnet(it) }
    }

    /** A VPN is up that isn't on the tailnet: another app's, which 4kw never pushes aside. */
    fun otherVpnOn(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return vpnNetworks(cm).isNotEmpty() && phoneTailnetAddress(context) == null
    }

    @Suppress("DEPRECATION")
    private fun vpnNetworks(cm: ConnectivityManager): List<Network> =
        cm.allNetworks.filter { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
}
