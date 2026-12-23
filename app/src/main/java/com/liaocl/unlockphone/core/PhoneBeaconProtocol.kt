package com.liaocl.unlockphone.core

import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * UnlockPhone 认证广播协议 v2（USP2），与 Windows 端 UnlockPhoneBeacon 对应。
 *
 * Manufacturer Specific Data（22 字节）：
 *   [0..3]   "USP2" (55 53 50 32)
 *   [4..7]   slot，无符号 32 位大端，slot = floor(epochMillis / 5000) mod 2^32
 *   [8..11]  rotatingId = HMAC-SHA256(key, "UnlockPhone-v2-id" || slotBE)[0..3]
 *   [12..21] tag        = HMAC-SHA256(key, "UnlockPhone-v2-tag" || payload[0..11])[0..9]
 *
 * 配对码为 16 字节密钥的 32 位大写十六进制；验证允许当前时间片 [-1, +1]。
 */
object PhoneBeaconProtocol {
    const val COMPANY_ID = 0xFFFF
    const val SLOT_SECONDS = 5L
    const val PAYLOAD_LENGTH = 22
    /** 手机端设置的设备名称最多 20 字节 UTF-8，放入 scan response 的 USPN 载荷。 */
    const val DEVICE_NAME_MAX_BYTES = 20
    const val DEFAULT_DEVICE_NAME = "解锁广播"
    /** 时间片刷新余量：在整 5 秒边界之后稍候再切换载荷，避免边界竞争。 */
    const val SLOT_REFRESH_MARGIN_MILLIS = 50L
    val MAGIC: ByteArray = byteArrayOf(0x55, 0x53, 0x50, 0x32) // "USP2"
    val NAME_MAGIC: ByteArray = byteArrayOf(0x55, 0x53, 0x50, 0x4E) // "USPN"

    private const val KEY_SIZE = 16
    private const val SLOT_MILLIS = SLOT_SECONDS * 1000L
    private const val UINT32_MASK = 0xFFFFFFFFL
    private const val ROTATING_ID_LENGTH = 4
    private const val TAG_LENGTH = 10
    private const val HEADER_LENGTH = 12
    private const val KEY_ID_DOMAIN = "UnlockPhone-v2-key"
    private const val ID_DOMAIN = "UnlockPhone-v2-id"
    private const val TAG_DOMAIN = "UnlockPhone-v2-tag"
    private val MAGIC_BYTES = MAGIC.copyOf()
    private val NAME_MAGIC_BYTES = NAME_MAGIC.copyOf()
    private val ID_DOMAIN_BYTES = ID_DOMAIN.toByteArray(Charsets.US_ASCII)
    private val TAG_DOMAIN_BYTES = TAG_DOMAIN.toByteArray(Charsets.US_ASCII)
    private val KEY_ID_DOMAIN_BYTES = KEY_ID_DOMAIN.toByteArray(Charsets.US_ASCII)

    fun slotAt(epochMillis: Long): Long =
        Math.floorDiv(epochMillis, SLOT_MILLIS) and UINT32_MASK

    /** 距离下一个时间片边界（整 5 秒）的毫秒数，范围 (0, 5000]。 */
    fun nextSlotDelayMillis(epochMillis: Long): Long =
        SLOT_MILLIS - Math.floorMod(epochMillis, SLOT_MILLIS)

    /** 距离下一次刷新广播载荷的延迟：下一时间片边界 + [SLOT_REFRESH_MARGIN_MILLIS]。 */
    fun nextSlotRefreshDelayMillis(epochMillis: Long): Long =
        nextSlotDelayMillis(epochMillis) + SLOT_REFRESH_MARGIN_MILLIS

    /** 去除首尾空白；空值回退默认名称；超过 20 字节时按 Unicode 码点截断，不切坏 UTF-8。 */
    fun normalizeDeviceName(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return DEFAULT_DEVICE_NAME
        if (trimmed.toByteArray(Charsets.UTF_8).size <= DEVICE_NAME_MAX_BYTES) return trimmed
        val builder = StringBuilder()
        var bytesUsed = 0
        var index = 0
        while (index < trimmed.length) {
            val codePoint = trimmed.codePointAt(index)
            val piece = String(Character.toChars(codePoint))
            val pieceBytes = piece.toByteArray(Charsets.UTF_8).size
            if (bytesUsed + pieceBytes > DEVICE_NAME_MAX_BYTES) break
            builder.append(piece)
            bytesUsed += pieceBytes
            index += Character.charCount(codePoint)
        }
        val truncated = builder.toString().trim()
        return truncated.ifEmpty { DEFAULT_DEVICE_NAME }
    }

    fun isValidDeviceName(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val length = trimmed.toByteArray(Charsets.UTF_8).size
        return length in 1..DEVICE_NAME_MAX_BYTES
    }

    fun deviceNameByteCount(raw: String?): Int =
        raw?.trim().orEmpty().toByteArray(Charsets.UTF_8).size

    /** scan response 的 Manufacturer Data 载荷：`USPN` + UTF-8 设备名（最多 20 字节）。 */
    fun deviceNamePayload(raw: String?): ByteArray =
        NAME_MAGIC_BYTES + normalizeDeviceName(raw).toByteArray(Charsets.UTF_8)

    /** 解析 `USPN` 载荷；magic/长度/UTF-8 不合法返回 null。 */
    fun parseDeviceName(payload: ByteArray?): String? {
        if (payload == null || payload.size <= NAME_MAGIC_BYTES.size ||
            payload.size > NAME_MAGIC_BYTES.size + DEVICE_NAME_MAX_BYTES) return null
        for (i in NAME_MAGIC_BYTES.indices) {
            if (payload[i] != NAME_MAGIC_BYTES[i]) return null
        }
        val rawBytes = payload.copyOfRange(NAME_MAGIC_BYTES.size, payload.size)
        val text = String(rawBytes, Charsets.UTF_8)
        if (!rawBytes.contentEquals(text.toByteArray(Charsets.UTF_8))) return null
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return trimmed
    }

    fun payload(key: ByteArray, slot: Long): ByteArray {
        require(key.size == KEY_SIZE) { "Pairing key must be 16 bytes" }
        val slotBytes = slotBe4(slot)
        val rotatingId = hmacSha256(key, ID_DOMAIN_BYTES + slotBytes)
            .copyOfRange(0, ROTATING_ID_LENGTH)
        val header = MAGIC_BYTES + slotBytes + rotatingId
        val tag = hmacSha256(key, TAG_DOMAIN_BYTES + header)
            .copyOfRange(0, TAG_LENGTH)
        return header + tag
    }

    fun payloadForTime(key: ByteArray, epochMillis: Long): ByteArray =
        payload(key, slotAt(epochMillis))

    /** 命中当前时间片 [-1, +1] 内的载荷返回对应 slot，否则返回 null。 */
    fun verify(key: ByteArray, payload: ByteArray, epochMillis: Long): Long? {
        if (key.size != KEY_SIZE || payload.size != PAYLOAD_LENGTH) return null
        if (!MessageDigest.isEqual(payload.copyOfRange(0, MAGIC_BYTES.size), MAGIC_BYTES)) return null
        val nowSlot = slotAt(epochMillis)
        for (delta in -1L..1L) {
            val candidate = (nowSlot + delta) and UINT32_MASK
            if (MessageDigest.isEqual(payload(key, candidate), payload)) return candidate
        }
        return null
    }

    /** 32 位大写 hex，不带分隔符；展示时由 UI 每 4 位加 "-"。 */
    fun encodePairingCode(key: ByteArray): String {
        require(key.size == KEY_SIZE) { "Pairing key must be 16 bytes" }
        return key.joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xFF) }
    }

    /** 展示用：32 位大写 hex 每 4 位以 "-" 分隔，共 8 组；输入时可省略分隔符。 */
    fun formatPairingCode(key: ByteArray): String =
        encodePairingCode(key).chunked(4).joinToString("-")

    /** 忽略 "-" 与空白，大小写不敏感；仅接受恰好 32 个十六进制字符。 */
    fun decodePairingCode(text: String): ByteArray? {
        val hex = CharArray(KEY_SIZE * 2)
        var count = 0
        for (ch in text) {
            if (ch == '-' || ch.isWhitespace()) continue
            if (count >= hex.size || !isHexDigit(ch)) return null
            hex[count++] = ch
        }
        if (count != hex.size) return null
        return ByteArray(KEY_SIZE) { i ->
            ((hexDigit(hex[i * 2]) shl 4) or hexDigit(hex[i * 2 + 1])).toByte()
        }
    }

    /** 与 Windows 端 KeyId 一致：lowercase_hex(SHA-256("UnlockPhone-v2-key" || key)[0..7])。 */
    fun keyId(key: ByteArray): String {
        require(key.size == KEY_SIZE) { "Pairing key must be 16 bytes" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(KEY_ID_DOMAIN_BYTES + key)
        return digest.copyOfRange(0, 8).joinToString("") {
            String.format(Locale.ROOT, "%02x", it.toInt() and 0xFF)
        }
    }

    private fun slotBe4(slot: Long): ByteArray {
        val value = slot and UINT32_MASK
        return byteArrayOf(
            (value ushr 24).toByte(),
            (value ushr 16).toByte(),
            (value ushr 8).toByte(),
            value.toByte(),
        )
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun isHexDigit(ch: Char): Boolean = hexDigit(ch) >= 0

    private fun hexDigit(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> ch - 'a' + 10
        in 'A'..'F' -> ch - 'A' + 10
        else -> -1
    }
}
