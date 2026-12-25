package hu.tavasztal.net

import hu.tavasztal.R
import hu.tavasztal.tr
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

object WakeOnLan {
    /** Elfogadja a 00:11:22:AA:BB:CC, 00-11-…, 0011.22AA.BBCC és elválasztó nélküli alakot. */
    fun parseMac(text: String): ByteArray? {
        val hex = text.trim().filterNot { it == ':' || it == '-' || it == '.' || it == ' ' }
        if (hex.length != 12 || hex.any { it.digitToIntOrNull(16) == null }) return null
        return ByteArray(6) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    /** 6×FF, majd a MAC tizenhatszor. */
    fun magicPacket(mac: ByteArray): ByteArray {
        require(mac.size == 6)
        return ByteArray(6) { 0xFF.toByte() } + ByteArray(96) { mac[it % 6] }
    }

    fun send(mac: String, broadcast: String, port: Int) {
        val m = requireNotNull(parseMac(mac)) { tr(R.string.bad_mac, mac) }
        val data = magicPacket(m)
        DatagramSocket().use { s ->
            s.broadcast = true
            val to = InetAddress.getByName(broadcast)
            repeat(3) { s.send(DatagramPacket(data, data.size, to, port)) }
        }
    }
}
