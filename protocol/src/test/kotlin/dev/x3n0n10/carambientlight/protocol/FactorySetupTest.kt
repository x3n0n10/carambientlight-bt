package dev.x3n0n10.carambientlight.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FactorySetupTest {

    @Test
    fun `session and reset commands`() {
        assertEquals("2101", LedProtocol.enterFactorySetup())
        assertEquals("2100", LedProtocol.exitFactorySetup())
        assertEquals("4200", LedProtocol.factoryReset())
    }

    @Test
    fun `stripCount formats a 4-digit decimal count per strip and clamps to 0 to 200`() {
        assertEquals("1C0144", FactorySetup.stripCount(FactorySetup.Strip.MAIN, 144))
        assertEquals("0F0000", FactorySetup.stripCount(FactorySetup.Strip.SECONDARY, -5))
        assertEquals("130200", FactorySetup.stripCount(FactorySetup.Strip.FRONT, 500))
        assertEquals("1D0060", FactorySetup.stripCount(FactorySetup.Strip.REAR, 60))
    }

    @Test
    fun `direction toggles`() {
        assertEquals("2C00", FactorySetup.mainDirection(reversed = false))
        assertEquals("2C01", FactorySetup.mainDirection(reversed = true))
        assertEquals("2F01", FactorySetup.secondaryDirection(reversed = true))
        assertEquals("2300", FactorySetup.frontDirection(reversed = false))
        assertEquals("2D01", FactorySetup.rearDirection(reversed = true))
        assertEquals("4800", FactorySetup.frontLeftDirection(reversed = false))
        assertEquals("4901", FactorySetup.frontRightDirection(reversed = true))
        assertEquals("4A00", FactorySetup.rearLeftDirection(reversed = false))
        assertEquals("4B01", FactorySetup.rearRightDirection(reversed = true))
    }

    @Test
    fun `mic sensitivity key learning show style and door swap commands`() {
        assertEquals("1B00", FactorySetup.micSensitivity(highSensitivity = false))
        assertEquals("1B01", FactorySetup.micSensitivity(highSensitivity = true))

        assertEquals("2201", FactorySetup.keyLearning(0))
        assertEquals("2202", FactorySetup.keyLearning(1))
        assertEquals("2204", FactorySetup.keyLearning(2))
        assertEquals("2205", FactorySetup.keyLearning(3))

        assertEquals("4C01", FactorySetup.showStyleTest(FactorySetup.ShowStyleTest.STREAMER))
        assertEquals("4C00", FactorySetup.showStyleTest(FactorySetup.ShowStyleTest.DOOR_COLOR))

        assertEquals("4D005501", FactorySetup.doorSwap(0))
        assertEquals("4D005503", FactorySetup.doorSwap(1))
        assertEquals("4D005500", FactorySetup.doorSwap(2))
        assertEquals("4D005502", FactorySetup.doorSwap(3))
    }

    @Test
    fun `dipSwitch packs 8-bit mode as one text character per position with no reserved bit`() {
        val carType = listOf(true, false, true, true, false, false, true, false)
        val features = listOf(false, true, false, false, true, true, false, true)
        assertEquals("2010110010" + "01001101", FactorySetup.dipSwitch(nineBit = false, carType, features))
    }

    @Test
    fun `dipSwitch packs 9-bit mode with a reserved 0 bit between car type and features`() {
        val carType = listOf(true, true, false, true, false, false, true, true, false)
        val features = listOf(true, false, true, false, false, true, true, false)
        assertEquals("56" + "110100110" + "0" + "10100110", FactorySetup.dipSwitch(nineBit = true, carType, features))
    }

    @Test
    fun `parseLearnResult maps 0 1 2 to success failure unsupported`() {
        assertEquals(FactorySetup.LearnResult.SUCCESS, FactorySetup.parseLearnResult(byteArrayOf(0x17, 0)))
        assertEquals(FactorySetup.LearnResult.FAILURE, FactorySetup.parseLearnResult(byteArrayOf(0x17, 1)))
        assertEquals(FactorySetup.LearnResult.UNSUPPORTED, FactorySetup.parseLearnResult(byteArrayOf(0x17, 2)))
        assertNull(FactorySetup.parseLearnResult(byteArrayOf(0x17)))
    }

    @Test
    fun `parseStripConfig decodes old-style 4-strip 2-direction response with BCD counts`() {
        val bytes = byteArrayOf(
            LedProtocol.ResponseId.LIGHT_WATER.toByte(), 0, 0, 0,
            0x01, 0x00, 0, // main=100, not reversed
            0x00, 0x60, 1, // secondary=60, reversed
            0x00, 0x45, 0, // front=45, not reversed
            0x02, 0x00, 1, // rear=200, reversed
        )
        val config = FactorySetup.parseStripConfig(bytes)
        assertEquals(false, config?.isNewStyle)
        assertEquals(100, config?.mainCount)
        assertEquals(false, config?.mainReversed)
        assertEquals(60, config?.secondaryCount)
        assertEquals(true, config?.secondaryReversed)
        assertEquals(45, config?.frontCount)
        assertEquals(false, config?.frontReversed)
        assertEquals(200, config?.rearCount)
        assertEquals(true, config?.rearReversed)
        assertEquals(false, config?.frontRightReversed)
        assertEquals(false, config?.rearRightReversed)
    }

    @Test
    fun `parseStripConfig decodes new-style response including left right right direction bytes`() {
        val bytes = byteArrayOf(
            LedProtocol.ResponseId.LIGHT_WATER_2.toByte(), 0, 0, 0,
            0x01, 0x00, 0, // main=100, not reversed
            0x00, 0x60, 1, // secondary=60, reversed
            0x00, 0x45, 0, // front-left=45, not reversed
            0x02, 0x00, 1, // rear-left=200, reversed
            1, // front-right reversed
            0, // rear-right not reversed
        )
        val config = FactorySetup.parseStripConfig(bytes)
        assertEquals(true, config?.isNewStyle)
        assertEquals(true, config?.frontRightReversed)
        assertEquals(false, config?.rearRightReversed)
    }

    @Test
    fun `parseStripConfig rejects short payloads`() {
        assertNull(FactorySetup.parseStripConfig(ByteArray(10)))
    }

    @Test
    fun `parseDipSwitchState unpacks 8-bit mode two positions per byte`() {
        val bytes = byteArrayOf(
            LedProtocol.ResponseId.LIGHT_NUMBER.toByte(),
            0x10, 0x11, 0x00, 0x10, // car type: 1,0,1,1,0,0,1,0
            0x01, 0x00, 0x11, 0x01, // features: 0,1,0,0,1,1,0,1
        )
        val state = FactorySetup.parseDipSwitchState(bytes)
        assertEquals(false, state?.nineBit)
        assertEquals(listOf(true, false, true, true, false, false, true, false), state?.carType)
        assertEquals(listOf(false, true, false, false, true, true, false, true), state?.features)
    }

    @Test
    fun `parseDipSwitchState unpacks 9-bit mode with a skipped reserved nibble`() {
        val bytes = byteArrayOf(
            LedProtocol.ResponseId.LIGHT_DIP_9BIT.toByte(),
            0x11, 0x01, 0x00, 0x11, 0x00, // car type (9 bits) + reserved nibble
            0x10, 0x10, 0x01, 0x10, // features
        )
        val state = FactorySetup.parseDipSwitchState(bytes)
        assertEquals(true, state?.nineBit)
        assertEquals(listOf(true, true, false, true, false, false, true, true, false), state?.carType)
        assertEquals(listOf(true, false, true, false, false, true, true, false), state?.features)
    }

    @Test
    fun `parseMicSensitivity reads byte 6`() {
        assertEquals(true, FactorySetup.parseMicSensitivity(byteArrayOf(0x25, 0, 0, 0, 0, 0, 1)))
        assertEquals(false, FactorySetup.parseMicSensitivity(byteArrayOf(0x25, 0, 0, 0, 0, 0, 0)))
        assertNull(FactorySetup.parseMicSensitivity(byteArrayOf(0x25)))
    }
}
