package com.liaocl.unlockphone.core

import java.security.SecureRandom
import java.util.Locale

/**
 * UnlockPhone 广播协议 v1（与 UnlockServer.Wpf 的 UnlockPhoneAdvertisement 对应）。
 *
 * Manufacturer Specific Data:
 *   Company ID 0xFFFF，载荷 = ASCII "USP1" + 6 字节虚拟地址。
 * 虚拟地址前缀固定为 02:55:4C，后 3 字节由 SecureRandom 生成。
 */
object AdvertisingPayload {
    const val COMPANY_ID = 0xFFFF
    const val VIRTUAL_MAC_PREFIX = "02:55:4C"

    val MAGIC: ByteArray = byteArrayOf(0x55, 0x53, 0x50, 0x31) // "USP1"

    private val VIRTUAL_MAC_REGEX = Regex("^02:55:4C(:[0-9A-F]{2}){3}$")

    fun newVirtualMac(random: SecureRandom = SecureRandom()): String {
        val suffix = ByteArray(3).also(random::nextBytes)
        val hex = suffix.joinToString(":") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xFF) }
        return "$VIRTUAL_MAC_PREFIX:$hex"
    }

    fun normalizeVirtualMac(raw: String?): String? {
        if (raw == null) return null
        val normalized = raw.trim().uppercase(Locale.ROOT)
        return normalized.takeIf(::isValidVirtualMac)
    }

    fun isValidVirtualMac(mac: String): Boolean = VIRTUAL_MAC_REGEX.matches(mac)

    fun toBytes(mac: String): ByteArray {
        require(isValidVirtualMac(mac)) { "Invalid virtual MAC: $mac" }
        return mac.split(':').map { it.toInt(16).toByte() }.toByteArray()
    }

    fun manufacturerData(mac: String): ByteArray = MAGIC + toBytes(mac)

    /** UnlockServer 端显示名：UnlockPhone- + 虚拟地址最后 4 位十六进制。 */
    fun displayName(mac: String): String = "UnlockPhone-" + mac.replace(":", "").takeLast(4)
}
