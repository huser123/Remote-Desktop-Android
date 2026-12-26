package hu.tavasztal.rdp

import hu.tavasztal.R
import hu.tavasztal.tr

/** A FreeRDP hibakódjai (freerdp/error.h) érthető szöveggel. */
object RdpErrors {
    private const val INFO = 0x10000
    private const val CONNECT = 0x20000

    fun isBadLogin(code: Int) = code in setOf(CONNECT or 0x14, CONNECT or 0x15, CONNECT or 0x09, CONNECT or 0x1B)
    /** A gép (még) nem érhető el: érdemes újra próbálni. */
    fun isNetwork(code: Int) = code in setOf(CONNECT or 0x04, CONNECT or 0x05, CONNECT or 0x06, CONNECT or 0x0D, CONNECT or 0x1C)
    fun isCancelled(code: Int) = code == CONNECT or 0x0B

    fun message(code: Int, fallback: String): String? = when (code) {
        0, INFO or 0x0B, INFO or 0x0C, INFO or 0x02 -> null // rendes kijelentkezés
        INFO or 0x01 -> tr(R.string.rdp_err_admin_disconnect)
        INFO or 0x03, INFO or 0x1C -> tr(R.string.rdp_err_idle)
        INFO or 0x04 -> tr(R.string.rdp_err_logon_timeout)
        INFO or 0x05 -> tr(R.string.rdp_err_replaced)
        INFO or 0x07 -> tr(R.string.rdp_err_denied)
        INFO or 0x09 -> tr(R.string.rdp_err_no_right)
        INFO or 0x0A -> tr(R.string.rdp_err_no_saved_password)
        INFO or 0x19 -> tr(R.string.rdp_err_shutdown)
        INFO or 0x1A -> tr(R.string.rdp_err_reboot)
        CONNECT or 0x04, CONNECT or 0x05 -> tr(R.string.rdp_err_dns)
        CONNECT or 0x06 -> tr(R.string.rdp_err_unreachable)
        CONNECT or 0x07 -> tr(R.string.rdp_err_negotiation)
        CONNECT or 0x08 -> tr(R.string.rdp_err_tls)
        CONNECT or 0x0A, CONNECT or 0x16, CONNECT or 0x1A -> tr(R.string.rdp_err_no_right)
        CONNECT or 0x0C -> tr(R.string.rdp_err_security_mode)
        CONNECT or 0x0D -> tr(R.string.rdp_err_lost_connecting)
        CONNECT or 0x0E, CONNECT or 0x0F, CONNECT or 0x13 -> tr(R.string.rdp_err_password_expired)
        CONNECT or 0x11 -> tr(R.string.rdp_err_no_dc)
        CONNECT or 0x12 -> tr(R.string.rdp_err_account_disabled)
        CONNECT or 0x14, CONNECT or 0x15, CONNECT or 0x09, CONNECT or 0x1B -> tr(R.string.rdp_err_bad_login)
        CONNECT or 0x17 -> tr(R.string.rdp_err_account_restricted)
        CONNECT or 0x18 -> tr(R.string.rdp_err_account_locked)
        CONNECT or 0x19 -> tr(R.string.rdp_err_account_expired)
        CONNECT or 0x1C -> tr(R.string.rdp_err_no_answer)
        CONNECT or 0x1D -> tr(R.string.rdp_err_booting)
        CONNECT or 0x1E -> tr(R.string.rdp_err_needs_nla)
        CONNECT or 0x1F -> tr(R.string.rdp_err_no_ntlm)
        else -> tr(R.string.rdp_err_other, fallback.ifBlank { "0x%08X".format(code) })
    }
}
