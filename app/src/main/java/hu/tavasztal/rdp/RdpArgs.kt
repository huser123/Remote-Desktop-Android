package hu.tavasztal.rdp

import hu.tavasztal.R
import hu.tavasztal.data.Profile
import hu.tavasztal.data.Quality
import hu.tavasztal.data.SecurityMode
import hu.tavasztal.data.SoundMode
import hu.tavasztal.session.DisplaySize
import hu.tavasztal.tr

/** A profil lefordítása FreeRDP-parancssorra (a natív könyvtár ezt értelmezi). */
object RdpArgs {
    data class Login(val user: String, val password: String, val domain: String)

    fun build(
        p: Profile,
        login: Login,
        size: DisplaySize,
        clientName: String,
        drivePath: String?,
        gatewayPassword: String? = null,
        /** Alagútnál a helyi végpont; a tanúsítvány-ellenőrzés ekkor is a valódi névre szól. */
        endpoint: Pair<String, Int> = p.host to p.port,
        h264Available: Boolean = true,
        /** Windows-kiosztásazonosító; 0: nem jelentjük be. */
        keyboardLayout: Int = 0,
        printerName: String = "TavAsztal",
    ): List<String> = buildList {
        val r = p.rdp
        add("TavAsztal")
        add("/gdi:sw")
        add("/client-hostname:$clientName")
        add("/v:${bracket(endpoint.first)}")
        add("/port:${endpoint.second}")
        if (endpoint.first != p.host) add("/server-name:${p.host}")
        if (login.user.isNotEmpty()) add("/u:${login.user}")
        if (login.domain.isNotEmpty()) add("/d:${login.domain}")
        if (login.password.isNotEmpty()) add("/p:${login.password}")

        add("/size:${size.width}x${size.height}")
        add("/bpp:${p.display.colorDepth}")
        if (size.desktopScale != 100) {
            add("/scale-desktop:${size.desktopScale}")
            add("/scale-device:" + when { size.desktopScale >= 180 -> 180; size.desktopScale >= 140 -> 140; else -> 100 })
        }
        when (r.security) {
            // A régi RDP-titkosítás nem igazolja a gépet, és egy közbeékelődő támadó is kikényszeríthetné: csak kézzel választható.
            SecurityMode.AUTO -> add("/sec:rdp:off")
            SecurityMode.NLA -> add("/sec:nla")
            SecurityMode.TLS -> add("/sec:tls")
            SecurityMode.RDP -> add("/sec:rdp")
        }
        if (r.adminSession) add("/admin")

        add(when (p.quality) { Quality.BEST -> "/network:lan"; Quality.BALANCED -> "/network:auto"; Quality.SPEED -> "/network:broadband-low" })
        if (r.gfx && p.display.colorDepth == 32) add(if (r.h264 && h264Available) "/gfx:AVC444,AVC420,RFX,progressive" else "/gfx:RFX,progressive")
        else if (p.quality == Quality.BEST) add("/rfx")
        val rich = p.quality == Quality.BEST
        val some = p.quality != Quality.SPEED
        add(flag("wallpaper", some)); add(flag("themes", some)); add(flag("fonts", some))
        add(flag("aero", rich)); add(flag("window-drag", rich)); add(flag("menu-anims", rich))

        if (r.remoteProgram.isNotBlank()) add("/app:" + quoteElement("program:${r.remoteProgram.trim()}"))
        if (drivePath != null) add("/drive:${tr(R.string.drive_name)},$drivePath")
        add(flag("clipboard", p.clipboard))
        add("/disp")
        if (r.printer) add("/printer:$printerName,Microsoft Print to PDF,default")
        when (r.sound) {
            SoundMode.PHONE -> { add("/audio-mode:0"); add("/sound") }
            SoundMode.REMOTE -> add("/audio-mode:1")
            SoundMode.OFF -> add("/audio-mode:2")
        }
        if (r.microphone) add("/microphone")
        if (p.autoReconnect) { add("/auto-reconnect"); add("/auto-reconnect-max-retries:10") }
        if (r.gatewayHost.isNotBlank()) add(
            buildString {
                append("/gateway:g:${bracket(r.gatewayHost.trim())}:${r.gatewayPort}")
                val user = r.gatewayUser.ifBlank { login.user }
                val domain = if (r.gatewayUser.isBlank()) login.domain else r.gatewayDomain
                val pass = gatewayPassword ?: if (r.gatewayUser.isBlank()) login.password else ""
                if (user.isNotEmpty()) append(",u:${escape(user)}")
                if (domain.isNotEmpty()) append(",d:${escape(domain)}")
                if (pass.isNotEmpty()) append(",p:${escape(pass)}")
            },
        )
        if (r.loadBalanceInfo.isNotBlank()) add("/load-balance-info:${r.loadBalanceInfo.trim()}")
        add("/timeout:20000")
        add("/kbd:" + (if (keyboardLayout != 0) "layout:0x${Integer.toHexString(keyboardLayout)}," else "") + "unicode:on")
        add("/log-level:WARN")
    }

    /** "TARTOMÁNY\név" szétbontása, ha külön tartomány nincs megadva. */
    fun splitUser(user: String, domain: String): Pair<String, String> =
        if (domain.isBlank() && '\\' in user) user.substringAfter('\\') to user.substringBefore('\\') else user to domain

    /** Az IPv6-cím kettőspontjait a FreeRDP különben portnak venné. */
    private fun bracket(host: String) = if (':' in host && !host.startsWith("[")) "[$host]" else host

    private fun flag(name: String, on: Boolean) = (if (on) "+" else "-") + name

    /** A vesszővel tagolt listaelemek védendő jelei (a FreeRDP CommandLineParseCommaSeparatedValues szabálya). */
    internal fun escape(v: String) = v.replace(Regex("""([\\,'"])"""), """\\$1""")
    private fun quoteElement(e: String) = if (',' in e) "\"$e\"" else e
}
