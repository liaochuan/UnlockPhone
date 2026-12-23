package com.liaocl.unlockphone.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCodeDisplayTest {

    private val key = hex("000102030405060708090a0b0c0d0e0f")

    private fun hex(text: String): ByteArray =
        ByteArray(text.length / 2) { i -> text.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    @Test
    fun `display formats pairing code as eight groups of four uppercase hex digits`() {
        val formatted = PhoneBeaconProtocol.formatPairingCode(key)
        assertEquals("0001-0203-0405-0607-0809-0A0B-0C0D-0E0F", formatted)
        assertEquals("ABAB-ABAB-ABAB-ABAB-ABAB-ABAB-ABAB-ABAB", PhoneBeaconProtocol.formatPairingCode(ByteArray(16) { 0xAB.toByte() }))

        val groups = formatted.split("-")
        assertEquals(8, groups.size)
        assertTrue(groups.all { it.length == 4 })
        assertTrue(groups.joinToString("").all { it in '0'..'9' || it in 'A'..'F' })
        assertEquals(PhoneBeaconProtocol.encodePairingCode(key), formatted.replace("-", ""))
    }

    @Test
    fun `formatted pairing code decodes back to the original key`() {
        assertArrayEquals(key, PhoneBeaconProtocol.decodePairingCode(PhoneBeaconProtocol.formatPairingCode(key)))
        val everyNibble = hex("0123456789abcdef0123456789abcdef")
        assertArrayEquals(
            everyNibble,
            PhoneBeaconProtocol.decodePairingCode(PhoneBeaconProtocol.formatPairingCode(everyNibble)),
        )
        val formattedLowercase = PhoneBeaconProtocol.formatPairingCode(key).lowercase()
        assertArrayEquals(key, PhoneBeaconProtocol.decodePairingCode(formattedLowercase))
    }

    @Test
    fun `decodePairingCode rejects malformed pairing code input`() {
        assertNull(PhoneBeaconProtocol.decodePairingCode(""))
        assertNull(PhoneBeaconProtocol.decodePairingCode("   -   "))
        assertNull(PhoneBeaconProtocol.decodePairingCode("0001-0203-0405-0607-0809-0A0B-0C0D-0E0"))
        assertNull(PhoneBeaconProtocol.decodePairingCode("0001-0203-0405-0607-0809-0A0B-0C0D-0E0F-0"))
        assertNull(PhoneBeaconProtocol.decodePairingCode("0001-0203-0405-0607-0809-0A0B-0C0D-0E0G"))
        assertNull(PhoneBeaconProtocol.decodePairingCode("0001:0203:0405:0607:0809:0A0B:0C0D:0E0F"))
        assertNull(PhoneBeaconProtocol.decodePairingCode("0001_0203_0405_0607_0809_0A0B_0C0D_0E0F"))
    }

    @Test
    fun `formatPairingCode rejects keys that are not 16 bytes`() {
        assertThrows(IllegalArgumentException::class.java) { PhoneBeaconProtocol.formatPairingCode(ByteArray(0)) }
        assertThrows(IllegalArgumentException::class.java) { PhoneBeaconProtocol.formatPairingCode(ByteArray(15)) }
        assertThrows(IllegalArgumentException::class.java) { PhoneBeaconProtocol.formatPairingCode(ByteArray(17)) }
    }

    @Test
    fun `key store preferences name matches shared contract`() {
        assertEquals("unlockphone_beacon", BeaconKeyStore.PREFS_NAME)
    }
}
