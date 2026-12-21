package com.liaocl.unlockphone.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvertisingPayloadTest {

    @Test
    fun `new virtual mac uses fixed locally administered prefix and is random`() {
        val first = AdvertisingPayload.newVirtualMac()
        val second = AdvertisingPayload.newVirtualMac()

        assertTrue(AdvertisingPayload.isValidVirtualMac(first))
        assertTrue(AdvertisingPayload.isValidVirtualMac(second))
        assertTrue(first.startsWith("02:55:4C:"))
        assertEquals(17, first.length)
        assertNotEquals(first, second)
    }

    @Test
    fun `normalize accepts lower case and whitespace but rejects foreign formats`() {
        assertEquals("02:55:4C:AB:CD:EF", AdvertisingPayload.normalizeVirtualMac("  02:55:4c:ab:cd:ef "))
        assertNull(AdvertisingPayload.normalizeVirtualMac(null))
        assertNull(AdvertisingPayload.normalizeVirtualMac(""))
        assertNull(AdvertisingPayload.normalizeVirtualMac("AA:BB:CC:DD:EE:FF"))
        assertNull(AdvertisingPayload.normalizeVirtualMac("02:55:4C:AB:CD"))
        assertNull(AdvertisingPayload.normalizeVirtualMac("02-55-4C-AB-CD-EF"))
        assertNull(AdvertisingPayload.normalizeVirtualMac("02:55:4C:AB:CD:EG"))
    }

    @Test
    fun `manufacturer data is USP1 followed by the six virtual mac bytes`() {
        val data = AdvertisingPayload.manufacturerData("02:55:4C:AB:CD:EF")

        assertEquals(10, data.size)
        assertArrayEquals(byteArrayOf(0x55, 0x53, 0x50, 0x31), data.copyOfRange(0, 4))
        assertArrayEquals(
            byteArrayOf(0x02, 0x55, 0x4C, 0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte()),
            data.copyOfRange(4, 10),
        )
        assertArrayEquals(byteArrayOf(0x02, 0x55, 0x4C, 0xAB.toByte(), 0xCD.toByte(), 0xEF.toByte()), AdvertisingPayload.toBytes("02:55:4C:AB:CD:EF"))
    }

    @Test
    fun `manufacturer data rejects an invalid virtual mac`() {
        assertThrows(IllegalArgumentException::class.java) {
            AdvertisingPayload.manufacturerData("AA:BB:CC:DD:EE:FF")
        }
    }

    @Test
    fun `display name matches UnlockServer naming rule`() {
        assertEquals("UnlockPhone-CDEF", AdvertisingPayload.displayName("02:55:4C:AB:CD:EF"))
        assertEquals("UnlockPhone-340A", AdvertisingPayload.displayName("02:55:4C:12:34:0A"))
    }

    @Test
    fun `payload company id is the reserved test value used by UnlockServer`() {
        assertEquals(0xFFFF, AdvertisingPayload.COMPANY_ID)
        assertFalse(AdvertisingPayload.isValidVirtualMac("02:55:4C:00:00:00".replace("02", "03")))
    }
}
