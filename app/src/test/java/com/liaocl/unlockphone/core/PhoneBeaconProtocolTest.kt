package com.liaocl.unlockphone.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneBeaconProtocolTest {

    private val key = hex("000102030405060708090a0b0c0d0e0f")
    private val payloadSlot1000 = hex("55535032000003e85261261cac553d50a9771a91bdeb")
    private val payloadSlot1001 = hex("55535032000003e9be9ba1233f24d244f1c734f6c718")
    private val slotMillis = PhoneBeaconProtocol.SLOT_SECONDS * 1000L

    private fun hex(text: String): ByteArray =
        ByteArray(text.length / 2) { i -> text.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    private fun hexOf(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    @Test
    fun `protocol constants match shared contract`() {
        assertEquals(0xFFFF, PhoneBeaconProtocol.COMPANY_ID)
        assertEquals(5L, PhoneBeaconProtocol.SLOT_SECONDS)
        assertEquals(22, PhoneBeaconProtocol.PAYLOAD_LENGTH)
        assertArrayEquals(hex("55535032"), PhoneBeaconProtocol.MAGIC)
    }

    @Test
    fun `fixed vectors match Windows implementation`() {
        assertEquals("55535032000003e85261261cac553d50a9771a91bdeb", hexOf(PhoneBeaconProtocol.payload(key, 1000)))
        assertEquals("55535032000003e9be9ba1233f24d244f1c734f6c718", hexOf(PhoneBeaconProtocol.payload(key, 1001)))
        assertArrayEquals(payloadSlot1000, PhoneBeaconProtocol.payload(key, 1000))
        assertArrayEquals(payloadSlot1001, PhoneBeaconProtocol.payload(key, 1001))
        assertEquals("918ef2367d1ea6d9", PhoneBeaconProtocol.keyId(key))
    }

    @Test
    fun `payload masks slot to unsigned 32 bits`() {
        assertArrayEquals(payloadSlot1000, PhoneBeaconProtocol.payload(key, 1000L + (1L shl 32)))
        assertArrayEquals(payloadSlot1001, PhoneBeaconProtocol.payload(key, 1001L + (2L shl 32)))
    }

    @Test
    fun `payloadForTime follows slot boundaries`() {
        assertArrayEquals(payloadSlot1000, PhoneBeaconProtocol.payloadForTime(key, 1000L * slotMillis))
        assertArrayEquals(payloadSlot1000, PhoneBeaconProtocol.payloadForTime(key, 1001L * slotMillis - 1L))
        assertArrayEquals(payloadSlot1001, PhoneBeaconProtocol.payloadForTime(key, 1001L * slotMillis))
        assertArrayEquals(payloadSlot1001, PhoneBeaconProtocol.payloadForTime(key, 1002L * slotMillis - 1L))
    }

    @Test
    fun `slotAt floors to 5 second uint32 slots`() {
        assertEquals(0L, PhoneBeaconProtocol.slotAt(0L))
        assertEquals(0L, PhoneBeaconProtocol.slotAt(4999L))
        assertEquals(1L, PhoneBeaconProtocol.slotAt(5000L))
        assertEquals(1000L, PhoneBeaconProtocol.slotAt(1000L * slotMillis))
        assertEquals(4294967295L, PhoneBeaconProtocol.slotAt(4294967295L * slotMillis))
        assertEquals(0L, PhoneBeaconProtocol.slotAt(4294967296L * slotMillis))
        assertEquals(4294967295L, PhoneBeaconProtocol.slotAt(-1L))
    }

    @Test
    fun `verify accepts payload within one slot of current time`() {
        assertEquals(1000L, PhoneBeaconProtocol.verify(key, payloadSlot1000, 1000L * slotMillis))
        assertEquals(1000L, PhoneBeaconProtocol.verify(key, payloadSlot1000, 1001L * slotMillis - 1L))
        assertEquals(1000L, PhoneBeaconProtocol.verify(key, payloadSlot1000, 999L * slotMillis))
        assertEquals(1000L, PhoneBeaconProtocol.verify(key, payloadSlot1000, 1002L * slotMillis - 1L))
        assertEquals(1001L, PhoneBeaconProtocol.verify(key, payloadSlot1001, 1000L * slotMillis))
    }

    @Test
    fun `verify wraps adjacent slot at uint32 boundary`() {
        val lastSlotPayload = PhoneBeaconProtocol.payload(key, 0xFFFFFFFFL)
        assertEquals(0xFFFFFFFFL, PhoneBeaconProtocol.verify(key, lastSlotPayload, 2500L))
        val slotZeroPayload = PhoneBeaconProtocol.payload(key, 0L)
        assertEquals(0L, PhoneBeaconProtocol.verify(key, slotZeroPayload, 0xFFFFFFFFL * slotMillis))
    }

    @Test
    fun `verify rejects payload outside adjacent slots`() {
        assertNull(PhoneBeaconProtocol.verify(key, payloadSlot1000, 999L * slotMillis - 1L))
        assertNull(PhoneBeaconProtocol.verify(key, payloadSlot1000, 1002L * slotMillis))
    }

    @Test
    fun `verify rejects tampered payload or wrong key`() {
        val now = 1000L * slotMillis
        for (index in payloadSlot1000.indices) {
            val tampered = payloadSlot1000.copyOf()
            tampered[index] = (tampered[index].toInt() xor 1).toByte()
            assertNull("tampered byte $index must be rejected", PhoneBeaconProtocol.verify(key, tampered, now))
        }
        val wrongKey = key.copyOf()
        wrongKey[0] = (wrongKey[0].toInt() xor 1).toByte()
        assertNull(PhoneBeaconProtocol.verify(wrongKey, payloadSlot1000, now))
        assertNull(PhoneBeaconProtocol.verify(ByteArray(15), payloadSlot1000, now))
        assertNull(PhoneBeaconProtocol.verify(ByteArray(17), payloadSlot1000, now))
    }

    @Test
    fun `verify rejects malformed payloads`() {
        val now = 1000L * slotMillis
        assertNull(PhoneBeaconProtocol.verify(key, ByteArray(0), now))
        assertNull(PhoneBeaconProtocol.verify(key, payloadSlot1000.copyOfRange(0, 21), now))
        assertNull(PhoneBeaconProtocol.verify(key, payloadSlot1000 + byteArrayOf(0), now))
        for (index in 0 until 4) {
            val badMagic = payloadSlot1000.copyOf()
            badMagic[index] = (badMagic[index].toInt() xor 1).toByte()
            assertNull("bad magic byte $index must be rejected", PhoneBeaconProtocol.verify(key, badMagic, now))
        }
    }

    @Test
    fun `pairing code encodes uppercase 32 hex and decodes tolerant input`() {
        assertEquals("000102030405060708090A0B0C0D0E0F", PhoneBeaconProtocol.encodePairingCode(key))
        assertArrayEquals(key, PhoneBeaconProtocol.decodePairingCode("000102030405060708090A0B0C0D0E0F"))
        assertArrayEquals(key, PhoneBeaconProtocol.decodePairingCode("0001-0203-0405-0607-0809-0a0b-0c0d-0e0f"))
        assertArrayEquals(key, PhoneBeaconProtocol.decodePairingCode("  0001 0203 0405 0607\t0809 0a0b 0c0d 0e0f \n"))
        assertArrayEquals(key, PhoneBeaconProtocol.decodePairingCode("0001-0203 0405\t0607\n0809\r\n0a0b-0c0d-0e0f"))
    }

    @Test
    fun `decodePairingCode rejects malformed codes`() {
        assertNull(PhoneBeaconProtocol.decodePairingCode(""))
        assertNull(PhoneBeaconProtocol.decodePairingCode("----"))
        assertNull(PhoneBeaconProtocol.decodePairingCode("000102030405060708090a0b0c0d0e0"))
        assertNull(PhoneBeaconProtocol.decodePairingCode("000102030405060708090a0b0c0d0e0f0"))
        assertNull(PhoneBeaconProtocol.decodePairingCode("000102030405060708090a0b0c0d0e0f00"))
        assertNull(PhoneBeaconProtocol.decodePairingCode("000102030405060708090a0b0c0d0e0g"))
        assertNull(PhoneBeaconProtocol.decodePairingCode("0001:0203:0405:0607:0809:0a0b:0c0d:0e0f"))
        assertNull(PhoneBeaconProtocol.decodePairingCode("0001_0203_0405_0607_0809_0a0b_0c0d_0e0f"))
    }

    @Test
    fun `payload and encode reject non 16 byte keys`() {
        assertThrows(IllegalArgumentException::class.java) { PhoneBeaconProtocol.payload(ByteArray(15), 1L) }
        assertThrows(IllegalArgumentException::class.java) { PhoneBeaconProtocol.encodePairingCode(ByteArray(17)) }
    }

    @Test
    fun `nextSlotDelayMillis is in range and lands on next boundary`() {
        val samples = listOf(
            0L, 1L, 2499L, 4999L, 5000L, 5001L, 123456789L,
            1000L * slotMillis,
            1000L * slotMillis + 4999L,
            4294967296L * slotMillis - 1L,
        )
        for (now in samples) {
            val delay = PhoneBeaconProtocol.nextSlotDelayMillis(now)
            assertTrue("delay $delay out of range for $now", delay in 1L..slotMillis)
            val next = now + delay
            assertEquals("next tick must land on a slot boundary", 0L, Math.floorMod(next, slotMillis))
            assertEquals((PhoneBeaconProtocol.slotAt(now) + 1L) and 0xFFFFFFFFL, PhoneBeaconProtocol.slotAt(next))
        }
        assertEquals(slotMillis, PhoneBeaconProtocol.nextSlotDelayMillis(0L))
        assertEquals(slotMillis, PhoneBeaconProtocol.nextSlotDelayMillis(1000L * slotMillis))
        assertEquals(1L, PhoneBeaconProtocol.nextSlotDelayMillis(1001L * slotMillis - 1L))
        assertEquals(4999L, PhoneBeaconProtocol.nextSlotDelayMillis(1L))
    }

    @Test
    fun `nextSlotRefreshDelayMillis adds 50ms margin after next boundary`() {
        val samples = listOf(
            0L, 1L, 2499L, 4999L, 5000L, 5001L, 123456789L,
            1000L * slotMillis,
            1000L * slotMillis - 1L,
            4294967296L * slotMillis - 1L,
        )
        for (now in samples) {
            val delay = PhoneBeaconProtocol.nextSlotRefreshDelayMillis(now)
            assertEquals(PhoneBeaconProtocol.nextSlotDelayMillis(now) + 50L, delay)
            val fireAt = now + delay
            assertEquals(50L, Math.floorMod(fireAt, slotMillis))
            assertEquals(
                (PhoneBeaconProtocol.slotAt(now) + 1L) and 0xFFFFFFFFL,
                PhoneBeaconProtocol.slotAt(fireAt),
            )
        }
        assertEquals(5050L, PhoneBeaconProtocol.nextSlotRefreshDelayMillis(0L))
        assertEquals(5050L, PhoneBeaconProtocol.nextSlotRefreshDelayMillis(1000L * slotMillis))
        assertEquals(51L, PhoneBeaconProtocol.nextSlotRefreshDelayMillis(1001L * slotMillis - 1L))
        assertEquals(4051L, PhoneBeaconProtocol.nextSlotRefreshDelayMillis(999L))
    }

    @Test
    fun `slot refresh at boundary plus margin rotates payload with same key`() {
        val now = 1000L * slotMillis + 1234L
        val fireAt = now + PhoneBeaconProtocol.nextSlotRefreshDelayMillis(now)
        val first = PhoneBeaconProtocol.payloadForTime(key, now)
        val next = PhoneBeaconProtocol.payloadForTime(key, fireAt)
        assertArrayEquals(payloadSlot1000, first)
        assertArrayEquals(payloadSlot1001, next)
        assertFalse(first.contentEquals(next))
        assertEquals(PhoneBeaconProtocol.PAYLOAD_LENGTH, next.size)
    }

    @Test
    fun `device name payload is USPN plus UTF-8 bounded to 20 bytes`() {
        assertArrayEquals(
            byteArrayOf(0x55, 0x53, 0x50, 0x4E, 0x54, 0x65, 0x73, 0x74, 0x20, 0x50, 0x68, 0x6F, 0x6E, 0x65),
            PhoneBeaconProtocol.deviceNamePayload("Test Phone"),
        )
        assertEquals("解锁广播", PhoneBeaconProtocol.normalizeDeviceName(null))
        assertEquals("解锁广播", PhoneBeaconProtocol.normalizeDeviceName("   "))
        assertEquals("我的手机", PhoneBeaconProtocol.parseDeviceName(PhoneBeaconProtocol.deviceNamePayload(" 我的手机 ")))
        val longAscii = PhoneBeaconProtocol.normalizeDeviceName("1234567890123456789012345")
        assertEquals(20, PhoneBeaconProtocol.deviceNameByteCount(longAscii))
        assertEquals("12345678901234567890", longAscii)
        val longChinese = PhoneBeaconProtocol.normalizeDeviceName("中文设备名称超过二十字节长度测试")
        assertTrue(PhoneBeaconProtocol.deviceNameByteCount(longChinese) in 1..20)
        assertEquals(longChinese, PhoneBeaconProtocol.parseDeviceName(PhoneBeaconProtocol.deviceNamePayload(longChinese)))
        assertTrue(PhoneBeaconProtocol.isValidDeviceName("我的手机"))
        assertFalse(PhoneBeaconProtocol.isValidDeviceName(""))
        assertFalse(PhoneBeaconProtocol.isValidDeviceName("123456789012345678901"))
        assertNull(PhoneBeaconProtocol.parseDeviceName(null))
        assertNull(PhoneBeaconProtocol.parseDeviceName(ByteArray(0)))
        assertNull(PhoneBeaconProtocol.parseDeviceName(PhoneBeaconProtocol.NAME_MAGIC))
        assertNull(PhoneBeaconProtocol.parseDeviceName(ByteArray(4) + "name".toByteArray()))
        assertNull(PhoneBeaconProtocol.parseDeviceName(PhoneBeaconProtocol.NAME_MAGIC + ByteArray(21) { 0x41 }))
    }
}
