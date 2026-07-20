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

    // ---- Status (RX) ----

    /** First byte of a decoded response frame identifies what it carries. */
    object ResponseId {
        const val LIGHT_STATUS = 0x12
        const val LIGHT_STATUS_NEW = 0x1F
        const val STATUS_NEW_2 = 0x4E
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
