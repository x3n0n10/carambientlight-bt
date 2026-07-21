package dev.x3n0n10.carambientlight

import android.content.Context

/** Tiny SharedPreferences-backed store for the few things worth remembering between
 *  launches: which device to auto-reconnect to, and which zones are enabled. */
class LedPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("led_prefs", Context.MODE_PRIVATE)

    var lastDeviceAddress: String?
        get() = prefs.getString(KEY_LAST_DEVICE_ADDRESS, null)
        set(value) = prefs.edit().putString(KEY_LAST_DEVICE_ADDRESS, value).apply()

    var lastDeviceName: String?
        get() = prefs.getString(KEY_LAST_DEVICE_NAME, null)
        set(value) = prefs.edit().putString(KEY_LAST_DEVICE_NAME, value).apply()

    /** Local-only safety/convenience gate, mirroring mosconi-bt's "enable preset"
     *  toggles: lets you hide a zone your kit doesn't actually have wired up from the
     *  zone picker, rather than always showing three whether or not they all do
     *  anything. Never sent to the device. Defaults to enabled so a fresh install
     *  behaves like every zone is usable. */
    fun isZoneEnabled(zone: String): Boolean = prefs.getBoolean(zoneEnabledKey(zone), true)

    fun setZoneEnabled(zone: String, enabled: Boolean) =
        prefs.edit().putBoolean(zoneEnabledKey(zone), enabled).apply()

    private fun zoneEnabledKey(zone: String) = "zone_enabled_$zone"

    private companion object {
        const val KEY_LAST_DEVICE_ADDRESS = "last_device_address"
        const val KEY_LAST_DEVICE_NAME = "last_device_name"
    }
}
