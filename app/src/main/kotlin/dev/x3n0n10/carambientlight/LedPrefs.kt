package dev.x3n0n10.carambientlight

import android.content.Context

/** Tiny SharedPreferences-backed store for the one thing worth remembering between
 *  launches: which device to auto-reconnect to. */
class LedPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("led_prefs", Context.MODE_PRIVATE)

    var lastDeviceAddress: String?
        get() = prefs.getString(KEY_LAST_DEVICE_ADDRESS, null)
        set(value) = prefs.edit().putString(KEY_LAST_DEVICE_ADDRESS, value).apply()

    var lastDeviceName: String?
        get() = prefs.getString(KEY_LAST_DEVICE_NAME, null)
        set(value) = prefs.edit().putString(KEY_LAST_DEVICE_NAME, value).apply()

    private companion object {
        const val KEY_LAST_DEVICE_ADDRESS = "last_device_address"
        const val KEY_LAST_DEVICE_NAME = "last_device_name"
    }
}
