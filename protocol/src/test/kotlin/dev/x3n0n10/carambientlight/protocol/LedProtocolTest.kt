package dev.x3n0n10.carambientlight.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LedProtocolTest {

    @Test
    fun `encodeFrame wraps hex text in angle brackets as literal ASCII`() {
        val frame = LedProtocol.encodeFrame("2B01")
        assertEquals("<2B01>", String(frame, Charsets.US_ASCII))
    }

    @Test
    fun `decodeFrames round-trips a single encoded frame`() {
        val raw = LedProtocol.encodeFrame("1204FF00FF")
        val decoded = LedProtocol.decodeFrames(raw)
        assertEquals(1, decoded.size)
        assertEquals(listOf(0x12, 0x04, 0xFF, 0x00, 0xFF), decoded[0].map { it.toInt() and 0xFF })
    }

    @Test
    fun `decodeFrames splits multiple frames joined back to back`() {
        val first = "2B01".toByteArray(Charsets.US_ASCII)
        val second = "2700".toByteArray(Charsets.US_ASCII)
        val raw = byteArrayOf(0x3C) + first + byteArrayOf(0x3E, 0x3C) + second + byteArrayOf(0x3E)
        val decoded = LedProtocol.decodeFrames(raw)
        assertEquals(2, decoded.size)
        assertEquals(listOf(0x2B, 0x01), decoded[0].map { it.toInt() and 0xFF })
        assertEquals(listOf(0x27, 0x00), decoded[1].map { it.toInt() and 0xFF })
    }

    @Test
    fun `decodeFrames rejects payloads without the angle-bracket framing`() {
        assertEquals(emptyList(), LedProtocol.decodeFrames("2B01".toByteArray(Charsets.US_ASCII)))
        assertEquals(emptyList(), LedProtocol.decodeFrames(ByteArray(0)))
        assertEquals(emptyList(), LedProtocol.decodeFrames(byteArrayOf(0x3C)))
    }

    @Test
    fun `power builds the on and off commands`() {
        assertEquals("2B01", LedProtocol.power(on = true))
        assertEquals("2B00", LedProtocol.power(on = false))
    }

    @Test
    fun `setColor packs the zone and RGB bytes as lowercase hex`() {
        assertEquals("06ff8000", LedProtocol.setColor(LedProtocol.ZONE_1, red = 255, green = 128, blue = 0))
        assertEquals("10000000", LedProtocol.setColor(LedProtocol.ZONE_3, red = 0, green = 0, blue = 0))
    }

    @Test
    fun `setSpeed and brightness commands clamp to 0 to 100`() {
        assertEquals("3E64", LedProtocol.setSpeed(150))
        assertEquals("3E00", LedProtocol.setSpeed(-5))
        assertEquals("020064", LedProtocol.setBrightnessAll(100))
        assertEquals("010164", LedProtocol.setBrightnessZone(zoneNumber = 1, percent = 100))
    }

    @Test
    fun `effect builds the two-digit hex index`() {
        assertEquals("0400", LedProtocol.effect(0))
        assertEquals("0414", LedProtocol.effect(20))
    }

    @Test
    fun `parseStatus extracts mode and both zone colours`() {
        val bytes = byteArrayOf(0x12, 0x02, 0x00, 0x00, 0xFF.toByte(), 0x00, 0x80.toByte(), 0x00, 0x00, 0xFF.toByte(), 0x32)
        val status = LedProtocol.parseStatus(bytes)
        assertEquals(2, status?.effectOrMode)
        assertEquals(Triple(255, 0, 128), status?.zone1Color)
        assertEquals(Triple(0, 0, 255), status?.zone2Color)
        assertEquals(0x32, status?.brightnessAll)
    }

    @Test
    fun `parseStatus rejects short payloads`() {
        assertNull(LedProtocol.parseStatus(byteArrayOf(0x12, 0x02)))
    }

    @Test
    fun `Effects catalog covers all 21 indices with no gaps or overlaps`() {
        val indices = Effects.all.map { it.first }
        assertEquals((0x00..0x14).toList(), indices)
        assertEquals(21, Effects.all.size)
    }
}
