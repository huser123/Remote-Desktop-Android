package hu.tavasztal.data

import androidx.annotation.StringRes
import hu.tavasztal.R
import hu.tavasztal.session.DisplaySize
import hu.tavasztal.tr
import java.util.UUID
import kotlinx.serialization.Serializable

@Serializable
enum class Protocol(val label: String, val defaultPort: Int) {
    RDP("RDP", 3389), VNC("VNC", 5900), SSH("SSH / SFTP", 22)
}

@Serializable
enum class TouchMode(@StringRes private val text: Int) {
    TRACKPAD(R.string.trackpad), DIRECT(R.string.touch_direct);

    val label get() = tr(text)
}

@Serializable
enum class ResolutionMode(@StringRes private val text: Int) {
    DYNAMIC(R.string.res_dynamic), FIXED(R.string.res_fixed);

    val label get() = tr(text)
}

@Serializable
enum class SecurityMode(@StringRes private val text: Int) {
    AUTO(R.string.sec_auto), NLA(R.string.sec_nla), TLS(R.string.sec_tls), RDP(R.string.sec_rdp);

    val label get() = tr(text)
}

@Serializable
enum class Quality(@StringRes private val text: Int) {
    BEST(R.string.quality_best), BALANCED(R.string.quality_balanced), SPEED(R.string.quality_speed);

    val label get() = tr(text)
}

@Serializable
enum class SoundMode(@StringRes private val text: Int) {
    PHONE(R.string.sound_phone), REMOTE(R.string.sound_remote), OFF(R.string.sound_off);

    val label get() = tr(text)
}

@Serializable
enum class DriveMode(@StringRes private val text: Int) {
    NONE(R.string.drive_none), APP_FOLDER(R.string.drive_app), ALL_STORAGE(R.string.drive_all);

    val label get() = tr(text)
}

@Serializable
data class DisplayOptions(
    val mode: ResolutionMode = ResolutionMode.DYNAMIC,
    val width: Int = 1920,
    val height: Int = 1080,
    /** Dinamikus módban ennyivel nagyobb minden, mint a panel natív felbontásán. */
    val scalePercent: Int = 150,
    /** true: natív felbontás + a Windows DPI-skálázása; false: kisebb felbontás (minden kiszolgálóval működik). */
    val serverScaling: Boolean = false,
    val colorDepth: Int = 32,
    /** Egymás melletti virtuális monitorok száma (csak RDP). */
    val monitors: Int = 1,
)

@Serializable
data class RdpOptions(
    val domain: String = "",
    val security: SecurityMode = SecurityMode.AUTO,
    val gfx: Boolean = true,
    val h264: Boolean = true,
    val hardwareDecode: Boolean = false,
    val sound: SoundMode = SoundMode.PHONE,
    val microphone: Boolean = false,
    val drive: DriveMode = DriveMode.APP_FOLDER,
    val printer: Boolean = false,
    val adminSession: Boolean = false,
    val remoteProgram: String = "",
    val gatewayHost: String = "",
    val gatewayPort: Int = 443,
    val gatewayUser: String = "",
    val gatewayDomain: String = "",
    val loadBalanceInfo: String = "",
)

@Serializable
data class VncOptions(
    val viewOnly: Boolean = false,
    /** Kikapcsolva a program kapcsolódás előtt rákérdez, ha a forgalom titkosítatlan lenne. */
    val allowUnencrypted: Boolean = false,
    val remoteResize: Boolean = true,
)

@Serializable
data class SshOptions(
    /** A privát kulcs a titoktárban van, itt csak a tény szerepel. */
    val useKey: Boolean = false,
    val startPath: String = "",
)

@Serializable
data class WolOptions(
    val mac: String = "",
    val broadcast: String = "255.255.255.255",
    val port: Int = 9,
    val beforeConnect: Boolean = false,
)

@Serializable
data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val protocol: Protocol = Protocol.RDP,
    val host: String = "",
    val port: Int = protocol.defaultPort,
    val user: String = "",
    val savePassword: Boolean = true,
    val touchMode: TouchMode = TouchMode.TRACKPAD,
    val quality: Quality = Quality.BALANCED,
    val clipboard: Boolean = true,
    val autoReconnect: Boolean = true,
    /** SSH-profil azonosítója, amelyen át a kapcsolat (port-továbbítással) felépül. */
    val sshTunnelId: String? = null,
    val display: DisplayOptions = DisplayOptions(),
    val rdp: RdpOptions = RdpOptions(),
    val vnc: VncOptions = VncOptions(),
    val ssh: SshOptions = SshOptions(),
    val wol: WolOptions = WolOptions(),
    val lastUsed: Long = 0,
) {
    val title: String get() = name.ifBlank { host }
    val address: String get() = if (':' in host) "[$host]:$port" else "$host:$port"

    /** A tartományon kívüli számok helyén az alapérték. */
    fun repaired(): Profile = copy(
        port = port.takeIf { it in 1..65535 } ?: protocol.defaultPort,
        sshTunnelId = sshTunnelId.takeIf { it != id },
        display = display.copy(width = display.width.coerceIn(200, 8192), height = display.height.coerceIn(200, 8192), monitors = display.monitors.coerceIn(1, 4)),
        rdp = if (rdp.gatewayPort in 1..65535) rdp else rdp.copy(gatewayPort = 443),
        wol = if (wol.port in 1..65535) wol else wol.copy(port = 9),
    )

    /** Mező → hibaüzenet; üres, ha menthető. */
    fun validate(): Map<String, String> = buildMap {
        if (host.isBlank()) put("host", tr(R.string.err_host))
        else if (host.any { it.isWhitespace() || it == '/' || it == '"' }) put("host", tr(R.string.err_host_chars))
        if (port !in 1..65535) put("port", tr(R.string.err_port))
        if (display.mode == ResolutionMode.FIXED) {
            if (display.width !in 200..8192) put("width", "200–8192")
            if (display.height !in 200..8192) put("height", "200–8192")
            if (display.width.toLong() * display.height * display.monitors > DisplaySize.MAX_PIXELS) put("height", tr(R.string.err_pixels, DisplaySize.MAX_PIXELS / 1_000_000))
        }
        if (wol.mac.isNotBlank() && hu.tavasztal.net.WakeOnLan.parseMac(wol.mac) == null) put("mac", tr(R.string.err_mac))
        if (wol.port !in 1..65535) put("wolPort", "1–65535")
        if (sshTunnelId == id) put("tunnel", tr(R.string.err_tunnel_self))
        if (rdp.gatewayHost.isNotBlank() && rdp.gatewayPort !in 1..65535) put("gatewayPort", "1–65535")
    }
}
