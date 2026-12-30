package com.sbhatla.fourkw.devices

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.sbhatla.fourkw.domain.DeviceIcon
import java.net.Inet4Address

/**
 * What to run on a computer so this phone can read its ActivityWatch: a port forward from [PORT] to
 * ActivityWatch on that computer, open to this phone's address only. ActivityWatch itself keeps listening
 * to its own computer alone, with its check against web pages left on.
 */
object DeviceSetup {
    /** The forwarded port 4kw reads; ActivityWatch stays on 5600. */
    const val PORT = 5601

    enum class Os(val label: String, val icon: DeviceIcon, val where: String) {
        WINDOWS("Windows", DeviceIcon.WINDOWS, "On the PC, right-click Start, choose Terminal (Admin) and paste this, then press Enter."),
        MAC("Mac", DeviceIcon.MAC, "On the Mac, open Terminal and paste this, then press Enter. It needs Homebrew (brew.sh)."),
        LINUX("Linux", DeviceIcon.LINUX, "Open a terminal and paste this, then press Enter. Use your distribution's package manager if it isn't apt."),
    }

    /** The commands for [os], letting in only [phoneIp]. Running them again replaces what an earlier run set up. */
    fun script(os: Os, phoneIp: String): String = when (os) {
        Os.WINDOWS -> """
            netsh interface portproxy delete v4tov4 listenaddress=0.0.0.0 listenport=$PORT | Out-Null
            netsh interface portproxy add v4tov4 listenaddress=0.0.0.0 listenport=$PORT connectaddress=127.0.0.1 connectport=5600
            Remove-NetFirewallRule -DisplayName "$RULE" -ErrorAction SilentlyContinue
            New-NetFirewallRule -DisplayName "$RULE" -Direction Inbound -Protocol TCP -LocalPort $PORT -RemoteAddress $phoneIp -Action Allow | Out-Null
            Write-Host "Done: 4kw can now read ActivityWatch on this PC"
        """.trimIndent()
        Os.MAC -> """
            brew install socat
            mkdir -p ~/Library/LaunchAgents
            cat > ~/Library/LaunchAgents/$AGENT.plist <<EOF
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0"><dict>
            <key>Label</key><string>$AGENT</string>
            <key>ProgramArguments</key><array>
            <string>${'$'}(brew --prefix)/bin/socat</string>
            <string>TCP-LISTEN:$PORT,fork,reuseaddr,range=$phoneIp/32</string>
            <string>TCP:127.0.0.1:5600</string>
            </array>
            <key>RunAtLoad</key><true/><key>KeepAlive</key><true/>
            </dict></plist>
            EOF
            launchctl unload ~/Library/LaunchAgents/$AGENT.plist 2>/dev/null
            launchctl load -w ~/Library/LaunchAgents/$AGENT.plist && echo "Done: 4kw can now read ActivityWatch on this Mac"
        """.trimIndent()
        Os.LINUX -> """
            sudo apt install -y socat
            mkdir -p ~/.config/systemd/user
            cat > ~/.config/systemd/user/$AGENT.service <<EOF
            [Unit]
            Description=Lets 4kw read ActivityWatch
            [Service]
            ExecStart=${'$'}(command -v socat) TCP-LISTEN:$PORT,fork,reuseaddr,range=$phoneIp/32 TCP:127.0.0.1:5600
            Restart=always
            [Install]
            WantedBy=default.target
            EOF
            systemctl --user daemon-reload
            systemctl --user enable --now $AGENT.service && echo "Done: 4kw can now read ActivityWatch on this computer"
        """.trimIndent()
    }

    /** This phone's IPv4 address on Wi-Fi or Ethernet, with its prefix length; null when not on one. */
    @Suppress("DEPRECATION")
    fun phoneAddress(context: Context): LocalAddress? {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        for (network in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(network) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue
            val link = cm.getLinkProperties(network)?.linkAddresses?.firstOrNull { it.address is Inet4Address } ?: continue
            return LocalAddress(link.address.hostAddress ?: continue, link.prefixLength)
        }
        return null
    }

    data class LocalAddress(val ip: String, val prefixLength: Int)

    private const val RULE = "ActivityWatch for 4kw"
    private const val AGENT = "net.fourkw.forward"
}
