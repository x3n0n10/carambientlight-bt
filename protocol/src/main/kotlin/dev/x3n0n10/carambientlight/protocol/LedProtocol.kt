package dev.x3n0n10.carambientlight.protocol

import java.util.Locale
import java.util.UUID

/**
 * Wire protocol for the common "ATW"-prefixed BLE ambient-light controllers sold under
 * names like AmbientLight+ (iOS) / AmbientLight by LIZHAO (Android). Reverse engineered
 * by decompiling the `com.lm.sdk` module bundled in the official Android app
 * (`com.lomo.ambientlight`): a plain-text, unencrypted command set framed as ASCII
 * `<hex><hex>...>` over the classic HM-10-style UART GATT profile.
 *
 * Unlike the shared SDK's smart-lock product line (same `com.lm.sdk` package, hence the
 * `com.nokelock.y` broadcast-action namespace visible in a decompile), the AES/HMAC
 * token handshake those classes also contain (`GlobalParameterUtils`, `Hmacmd5`,
 * `BaseTxOrder.generateString()`) is dead code for this product: `GlobalParameterUtils
 * .setKey()` has zero call sites anywhere in the app, so the key is never set and every
 * command this app sends goes out as plain, unauthenticated text.
 */
object LedProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")
    val WRITE_CHARACTERISTIC_UUID: UUID = UUID.fromString("0000ffe2-0000-1000-8000-00805f9b34fb")
    val NOTIFY_CHARACTERISTIC_UUID: UUID = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
    val CLIENT_CHARACTERISTIC_CONFIG_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private const val FRAME_START: Byte = 0x3C // '<'
    private const val FRAME_END: Byte = 0x3E // '>'

    /** Wraps a hex-string command, e.g. "2B01", as its literal ASCII bytes: "<2B01>". */
    fun encodeFrame(hexCommand: String): ByteArray {
        val ascii = hexCommand.toByteArray(Charsets.US_ASCII)
        val out = ByteArray(ascii.size + 2)
        out[0] = FRAME_START
        System.arraycopy(ascii, 0, out, 1, ascii.size)
        out[out.size - 1] = FRAME_END
        return out
    }

    /**
     * A single notification payload can carry several "<...>" frames back to back
     * (joined "><"). Splits them out and hex-decodes each into raw response bytes -
     * mirrors `WLSAPI.setIBLEResponseListener`'s `split("3E3C")` in the decompiled app.
     */
    fun decodeFrames(raw: ByteArray): List<ByteArray> {
        if (raw.size < 2 || raw[0] != FRAME_START || raw[raw.size - 1] != FRAME_END) return emptyList()
        val text = String(raw, 1, raw.size - 2, Charsets.US_ASCII)
        return text.split("><").mapNotNull(::hexToBytesOrNull)
    }

    private fun hexToBytesOrNull(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        return try {
            ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        } catch (e: NumberFormatException) {
            null
        }
    }

    /**
     * Up to three independently addressable colour zones (the decompiled UI calls these
     * "disks"). Single-strip kits only respond to [ZONE_1]; multi-zone kits (e.g. a
     * separate front/rear or footwell strip) use [ZONE_2]/[ZONE_3] for the others - the
     * decompile never revealed user-facing English labels for which is which, so the app
     * just numbers them and lets you find out by trying.
     */
    const val ZONE_1 = "06"
    const val ZONE_2 = "09"
    const val ZONE_3 = "10"
    val ZONES = listOf(ZONE_1, ZONE_2, ZONE_3)

    // ---- Commands (TX) ----

    fun power(on: Boolean): String = if (on) "2B01" else "2B00"

    fun setColor(zone: String, red: Int, green: Int, blue: Int): String =
        zone + String.format(Locale.US, "%02x%02x%02x", red, green, blue)

    fun setSpeed(percent: Int): String =
        "3E" + String.format(Locale.US, "%02x", percent.coerceIn(0, 100))

    fun setBrightnessAll(percent: Int): String =
        "0200" + String.format(Locale.US, "%02x", percent.coerceIn(0, 100))

    fun setBrightnessZone(zoneNumber: Int, percent: Int): String =
        "01" + String.format(Locale.US, "%02x%02x", zoneNumber, percent.coerceIn(0, 100))

    /** A built-in animated effect - see [Effects] for the full catalog (0x00-0x14). */
    fun effect(effectIndex: Int): String =
        "04" + String.format(Locale.US, "%02x", effectIndex)

    // ---- Installer/setup commands (see FactorySetup for the higher-level API) ----

    /** Sent once on opening/closing the installer screen (`FactoryActivity` in the
     *  decompile) - the MCU apparently expects a session bracket around the commands
     *  below, though nothing here is otherwise authenticated. */
    fun enterFactorySetup(): String = "2101"
    fun exitFactorySetup(): String = "2100"

    /** Resets the device's configuration to firmware defaults. Does not affect this
     *  app - only the light's own stored settings (strip counts/directions, DIP bits,
     *  etc). The one command in this section worth confirming before sending. */
    fun factoryReset(): String = "4200"

    // ---- Status (RX) ----

    /** First byte of a decoded response frame identifies what it carries. */
    object ResponseId {
        const val LIGHT_LEARN = 0x17
        const val LIGHT_STATUS = 0x12
        const val LIGHT_NUMBER = 0x23
        const val LIGHT_WATER = 0x24
        const val LIGHT_RESULT = 0x25
        const val LIGHT_STATUS_NEW = 0x1F
        const val STATUS_NEW_2 = 0x4E
        const val LIGHT_WATER_2 = 0x4F
        const val LIGHT_DIP_9BIT = 0x57
    }

    /** Live device state, parsed from an unsolicited status notification. Lets the app
     *  reflect what the light is actually doing (e.g. changed from a wired remote)
     *  instead of only ever showing whatever this app last wrote. */
    data class Status(
        val effectOrMode: Int,
        val zone1Color: Triple<Int, Int, Int>,
        val zone2Color: Triple<Int, Int, Int>,
        val brightnessAll: Int,
    )

    /** Parses the common prefix shared by [ResponseId.LIGHT_STATUS]/[LIGHT_STATUS_NEW]/
     *  [STATUS_NEW_2] frames (see `MainActivity.lmLightStatus` et al. in the decompile). */
    fun parseStatus(bytes: ByteArray): Status? {
        if (bytes.size < 11) return null
        return Status(
            effectOrMode = bytes[1].toInt() and 0xFF,
            zone1Color = Triple(bytes[4].toInt() and 0xFF, bytes[5].toInt() and 0xFF, bytes[6].toInt() and 0xFF),
            zone2Color = Triple(bytes[7].toInt() and 0xFF, bytes[8].toInt() and 0xFF, bytes[9].toInt() and 0xFF),
            brightnessAll = bytes[10].toInt() and 0xFF,
        )
    }
}

/**
 * Installer/setup-time commands - what the decompiled app's password-gated
 * `FactoryActivity` exposes. Everything here configures how the light's *hardware* is
 * wired up (strip lengths, wiring direction, DIP-switch-equivalent car config), not
 * day-to-day use. Nothing here is destructive - worst case a value is wrong until
 * corrected - except [LedProtocol.factoryReset], which is worth confirming first.
 *
 * The controller has up to 4 independent strip outputs. Older/simpler hardware only
 * has [Strip.MAIN] and [Strip.SECONDARY] with a single wiring-direction bit each;
 * newer hardware adds [Strip.FRONT]/[Strip.REAR] and splits their direction bit into
 * independent left/right halves - which layout a given unit uses is reported back by
 * which of [LedProtocol.ResponseId.LIGHT_WATER] (old) or [LedProtocol.ResponseId
 * .LIGHT_WATER_2] (new) it sends, captured here as [StripConfig.isNewStyle].
 */
object FactorySetup {
    enum class Strip(internal val countPrefix: String) { MAIN("1C"), SECONDARY("0F"), FRONT("13"), REAR("1D") }

    /** Strip pixel count, 0-200 (the decompiled app's own input validation range). */
    fun stripCount(strip: Strip, count: Int): String =
        strip.countPrefix + String.format(Locale.US, "%04d", count.coerceIn(0, 200))

    fun mainDirection(reversed: Boolean): String = "2C" + if (reversed) "01" else "00"
    fun secondaryDirection(reversed: Boolean): String = "2F" + if (reversed) "01" else "00"

    /** Single front/rear direction toggle - only meaningful on old-style ([StripConfig
     *  .isNewStyle] == false) hardware; new-style hardware uses the left/right pair
     *  below instead. */
    fun frontDirection(reversed: Boolean): String = "23" + if (reversed) "01" else "00"
    fun rearDirection(reversed: Boolean): String = "2D" + if (reversed) "01" else "00"

    /** Independent left/right direction toggles - only meaningful on new-style
     *  ([StripConfig.isNewStyle] == true) hardware. */
    fun frontLeftDirection(reversed: Boolean): String = "48" + if (reversed) "01" else "00"
    fun frontRightDirection(reversed: Boolean): String = "49" + if (reversed) "01" else "00"
    fun rearLeftDirection(reversed: Boolean): String = "4A" + if (reversed) "01" else "00"
    fun rearRightDirection(reversed: Boolean): String = "4B" + if (reversed) "01" else "00"

    /** Audio-reactive effects' microphone gain. The decompile only reveals this as a
     *  bare on/off toggle with no further label on either value - which one is "more
     *  sensitive" is an assumption, not confirmed against real hardware. */
    fun micSensitivity(highSensitivity: Boolean): String = "1B" + if (highSensitivity) "01" else "00"

    /** Puts the controller into "learn a trigger" mode for the given slot (0-3) - e.g.
     *  a physical button or car signal wire. Result arrives via [LearnResult]. */
    fun keyLearning(slot: Int): String = "22" + KEY_LEARNING_SLOTS[slot.coerceIn(0, 3)]
    private val KEY_LEARNING_SLOTS = listOf("01", "02", "04", "05")

    /** Triggers a visible self-test pattern so an installer can confirm wiring: either
     *  a single streamer effect sweeping the whole car, or each door flashing a
     *  distinct colour (red/green/blue/pink, front-left/front-right/rear-left/rear-right). */
    enum class ShowStyleTest { STREAMER, DOOR_COLOR }

    fun showStyleTest(test: ShowStyleTest): String = if (test == ShowStyleTest.STREAMER) "4C01" else "4C00"

    /** Cycles which physical door each colour zone maps to, for fixing miswired
     *  installs found via [ShowStyleTest.DOOR_COLOR] - one of 4 remapping presets. */
    fun doorSwap(option: Int): String = "4D0055" + DOOR_SWAP_OPTIONS[option.coerceIn(0, 3)]
    private val DOOR_SWAP_OPTIONS = listOf("01", "03", "00", "02")

    /**
     * Emulates the physical DIP-switch bank older non-Bluetooth hardware used for
     * car-model/feature configuration, as one long bit-string command. [carType] is
     * 8 or 9 bits (per [nineBit]), [features] is always 8 bits - the meaning of any
     * individual position is documented only in a paper manual specific to each car
     * model, external to the app; nothing in the decompiled resources names them.
     */
    fun dipSwitch(nineBit: Boolean, carType: List<Boolean>, features: List<Boolean>): String {
        val prefix = if (nineBit) "56" else "20"
        val carTypeBits = carType.joinToString("") { if (it) "1" else "0" }
        val reservedBit = if (nineBit) "0" else ""
        val featureBits = features.joinToString("") { if (it) "1" else "0" }
        return prefix + carTypeBits + reservedBit + featureBits
    }

    // ---- Status (RX) ----

    enum class LearnResult { SUCCESS, FAILURE, UNSUPPORTED }

    /** Parses a [LedProtocol.ResponseId.LIGHT_LEARN] response. */
    fun parseLearnResult(bytes: ByteArray): LearnResult? {
        if (bytes.size < 2) return null
        return when (bytes[1].toInt() and 0xFF) {
            0 -> LearnResult.SUCCESS
            1 -> LearnResult.FAILURE
            2 -> LearnResult.UNSUPPORTED
            else -> null
        }
    }

    data class StripConfig(
        val isNewStyle: Boolean,
        val mainCount: Int,
        val mainReversed: Boolean,
        val secondaryCount: Int,
        val secondaryReversed: Boolean,
        val frontCount: Int,
        /** Front direction - the single toggle when !isNewStyle, otherwise the left half. */
        val frontReversed: Boolean,
        /** Front-right direction - only meaningful when isNewStyle. */
        val frontRightReversed: Boolean,
        val rearCount: Int,
        /** Rear direction - the single toggle when !isNewStyle, otherwise the left half. */
        val rearReversed: Boolean,
        /** Rear-right direction - only meaningful when isNewStyle. */
        val rearRightReversed: Boolean,
    )

    /** Parses [LedProtocol.ResponseId.LIGHT_WATER] (old-style, 4 strips/2 directions)
     *  or [LedProtocol.ResponseId.LIGHT_WATER_2] (new-style, 4 strips/6 directions). */
    fun parseStripConfig(bytes: ByteArray): StripConfig? {
        if (bytes.size < 16) return null
        val isNewStyle = (bytes[0].toInt() and 0xFF) == LedProtocol.ResponseId.LIGHT_WATER_2
        return StripConfig(
            isNewStyle = isNewStyle,
            mainCount = bcdWordToInt(bytes, 4),
            mainReversed = bytes[6].toInt() != 0,
            secondaryCount = bcdWordToInt(bytes, 7),
            secondaryReversed = bytes[9].toInt() != 0,
            frontCount = bcdWordToInt(bytes, 10),
            frontReversed = bytes[12].toInt() != 0,
            frontRightReversed = if (isNewStyle && bytes.size > 16) bytes[16].toInt() != 0 else false,
            rearCount = bcdWordToInt(bytes, 13),
            rearReversed = bytes[15].toInt() != 0,
            rearRightReversed = if (isNewStyle && bytes.size > 17) bytes[17].toInt() != 0 else false,
        )
    }

    /**
     * Strip counts are carried as 2 bytes whose *hex representation*, read as decimal
     * digits, is the count - e.g. bytes `0x01 0x44` mean 144, not the 16-bit binary
     * value 0x0144 = 324. Mirrors the decompile's own round-trip: it hex-encodes the
     * two bytes back into a 4-character string and `Integer.parseInt`s that as
     * decimal. Firmware guarantees each nibble is 0-9, never A-F.
     */
    private fun bcdWordToInt(bytes: ByteArray, offset: Int): Int {
        val hex = String.format(Locale.US, "%02X%02X", bytes[offset], bytes[offset + 1])
        return hex.toIntOrNull() ?: 0
    }

    data class DipSwitchState(val nineBit: Boolean, val carType: List<Boolean>, val features: List<Boolean>)

    /**
     * Parses [LedProtocol.ResponseId.LIGHT_NUMBER] (8-bit) or [LedProtocol.ResponseId
     * .LIGHT_DIP_9BIT] (9-bit) - the reported live state of the virtual DIP switches.
     *
     * Each switch position is packed 2-per-byte as a hex *nibble* (mirroring the
     * decompile's own approach: it hex-re-encodes the payload back into a string and
     * reads it one character at a time), not one bool per byte - byte `0x10` after the
     * command-id byte means positions "1" then "0", not two `true`s.
     */
    fun parseDipSwitchState(bytes: ByteArray): DipSwitchState? {
        val nineBit = (bytes[0].toInt() and 0xFF) == LedProtocol.ResponseId.LIGHT_DIP_9BIT
        val carTypeBitCount = if (nineBit) 9 else 8
        val featuresStart = if (nineBit) carTypeBitCount + 1 else carTypeBitCount
        val totalBits = featuresStart + 8
        val nibbles = buildList {
            for (i in 1 until bytes.size) {
                val b = bytes[i].toInt() and 0xFF
                add((b shr 4) != 0)
                add((b and 0x0F) != 0)
            }
        }
        if (nibbles.size < totalBits) return null
        return DipSwitchState(
            nineBit = nineBit,
            carType = nibbles.subList(0, carTypeBitCount),
            features = nibbles.subList(featuresStart, featuresStart + 8),
        )
    }

    /** Parses the microphone-sensitivity readback carried by every [LedProtocol
     *  .ResponseId.LIGHT_RESULT] response - `true` if [micSensitivity] was last set to
     *  high (an assumption; the decompile doesn't label which raw value means what). */
    fun parseMicSensitivity(bytes: ByteArray): Boolean? {
        if (bytes.size < 7) return null
        return bytes[6].toInt() != 0
    }
}

/** Catalog of the 21 built-in animated effects exposed via [LedProtocol.effect]. */
object Effects {
    data class Category(val label: String, val startIndex: Int, val count: Int)

    val categories = listOf(
        Category("Single Colour", 0x00, 3),
        Category("Breathing", 0x03, 3),
        Category("Gradient", 0x06, 6),
        Category("Sparkle", 0x0C, 3),
        Category("Pulse", 0x0F, 3),
        Category("Chase", 0x12, 3),
    )

    /** (effectIndex, display label) for every entry across all categories, in order. */
    val all: List<Pair<Int, String>> = categories.flatMap { c ->
        (0 until c.count).map { i -> (c.startIndex + i) to "${c.label} ${i + 1}" }
    }
}
