package hu.tavasztal.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class Protocol(val label: String, val defaultPort: Int) {
    RDP("RDP", 3389), VNC("VNC", 5900), SSH("SSH / SFTP", 22)
}

@Serializable
enum class TouchMode(val label: String) { TRACKPAD("Trackpad"), DIRECT("Közvetlen érintés") }

@Serializable
enum class ResolutionMode(val label: String) {
    DYNAMIC("A telefonhoz igazodó (dinamikus)"), FIXED("Rögzített méret")
}

@Serializable
enum class SecurityMode(val label: String) {
    AUTO("Automatikus (NLA, majd TLS)"), NLA("Csak NLA"), TLS("Csak TLS"), RDP("Régi RDP-titkosítás (gyenge)")
}

@Serializable
enum class Quality(val label: String) { BEST("Legjobb kép"), BALANCED("Kiegyensúlyozott"), SPEED("Lassú hálózat") }

@Serializable
enum class SoundMode(val label: String) {
    PHONE("Lejátszás a telefonon"), REMOTE("Lejátszás a távoli gépen"), OFF("Nincs hang")
}

@Serializable
enum class DriveMode(val label: String) {
    NONE("Nincs"), APP_FOLDER("Az alkalmazás megosztott mappája"), ALL_STORAGE("A telefon teljes tárhelye")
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

    /** Mező → hibaüzenet; üres, ha menthető. */
    fun validate(): Map<String, String> = buildMap {
        if (host.isBlank()) put("host", "Add meg a gép nevét vagy IP-címét.")
        else if (host.any { it.isWhitespace() || it == '/' || it == '"' }) put("host", "A gépnév nem tartalmazhat szóközt vagy perjelet.")
        if (port !in 1..65535) put("port", "1 és 65535 közötti szám kell.")
        if (display.mode == ResolutionMode.FIXED) {
            if (display.width !in 200..8192) put("width", "200–8192")
            if (display.height !in 200..8192) put("height", "200–8192")
        }
        if (wol.mac.isNotBlank() && hu.tavasztal.net.WakeOnLan.parseMac(wol.mac) == null) put("mac", "Például: 00:11:22:AA:BB:CC")
        if (wol.port !in 1..65535) put("wolPort", "1–65535")
        if (sshTunnelId == id) put("tunnel", "A kapcsolat nem lehet a saját alagútja.")
        if (rdp.gatewayHost.isNotBlank() && rdp.gatewayPort !in 1..65535) put("gatewayPort", "1–65535")
    }
}
