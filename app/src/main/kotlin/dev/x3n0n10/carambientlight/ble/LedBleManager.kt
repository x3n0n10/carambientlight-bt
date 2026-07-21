package dev.x3n0n10.carambientlight.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import dev.x3n0n10.carambientlight.protocol.FactorySetup
import dev.x3n0n10.carambientlight.protocol.LedProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A discovered or connected device, trimmed down to what the UI actually needs. */
data class LedDevice(val name: String, val address: String)

sealed interface LedConnectionState {
    data object Idle : LedConnectionState
    data class Connecting(val device: LedDevice) : LedConnectionState
    data class Connected(val device: LedDevice) : LedConnectionState
    data class Failed(val device: LedDevice?, val message: String) : LedConnectionState
}

/**
 * Talks BLE GATT to an "ATW"-prefixed ambient-light controller - see
 * [dev.x3n0n10.carambientlight.protocol.LedProtocol] for the wire format. Every call
 * that touches the adapter or scanning requires `BLUETOOTH_SCAN`/`BLUETOOTH_CONNECT`
 * (always applicable - minSdk is 33) to already be granted; callers are expected to have
 * checked that via the UI layer first, matching how the rest of this codebase treats
 * runtime permissions as a UI concern, not a transport concern.
 *
 * Writes are fire-and-forget (`WRITE_TYPE_NO_RESPONSE`, matching the factory app, which
 * never waits for an ack either) rather than queued/serialized - a dropped write just
 * means a slider tick's intermediate value never reached the device, no different from
 * the factory app's own behaviour on a lossy link.
 */
class LedBleManager(context: Context) {

    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? =
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private val mainHandler = Handler(Looper.getMainLooper())

    private var gatt: BluetoothGatt? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null

    /** Bumped on every [connect]/[disconnect] so a superseded attempt (cancelled, or
     *  overtaken by a newer connect to a different device) can tell it's stale once its
     *  async GATT callback finally arrives, and skip clobbering newer state. */
    private var connectAttemptId = 0

    private val _state = MutableStateFlow<LedConnectionState>(LedConnectionState.Idle)
    val state: StateFlow<LedConnectionState> = _state.asStateFlow()

    private val _status = MutableStateFlow<LedProtocol.Status?>(null)
    /** Live device state read back from status notifications - lets the UI reflect what
     *  the light is actually doing instead of only ever showing what this app last sent. */
    val status: StateFlow<LedProtocol.Status?> = _status.asStateFlow()

    private val _learnResult = MutableStateFlow<FactorySetup.LearnResult?>(null)
    /** Result of the most recent [FactorySetup.keyLearning] attempt. */
    val learnResult: StateFlow<FactorySetup.LearnResult?> = _learnResult.asStateFlow()

    private val _stripConfig = MutableStateFlow<FactorySetup.StripConfig?>(null)
    /** Live strip counts/directions, read back so the installer screen shows real
     *  values instead of blindly overwriting whatever's currently configured. */
    val stripConfig: StateFlow<FactorySetup.StripConfig?> = _stripConfig.asStateFlow()

    private val _dipSwitchState = MutableStateFlow<FactorySetup.DipSwitchState?>(null)
    val dipSwitchState: StateFlow<FactorySetup.DipSwitchState?> = _dipSwitchState.asStateFlow()

    private val _micSensitivity = MutableStateFlow<Boolean?>(null)
    val micSensitivity: StateFlow<Boolean?> = _micSensitivity.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<LedDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<LedDevice>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    val isBluetoothAvailable: Boolean get() = adapter != null
    val isBluetoothEnabled: Boolean get() = adapter?.isEnabled == true

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.device.name ?: return
            val device = LedDevice(name = name, address = result.device.address)
            _discoveredDevices.update { current ->
                if (current.any { it.address == device.address }) current else (current + device).sortedForRelevance()
            }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(TAG, "BLE scan failed: error $errorCode")
            _isScanning.value = false
        }
    }

    /** Names starting with "ATW" match the controller family this app targets; other
     *  named devices are shown too (in case a different firmware variant uses another
     *  prefix), just ranked below. Unnamed devices are never shown - nothing meaningful
     *  to pick from a bare MAC address. */
    private fun List<LedDevice>.sortedForRelevance(): List<LedDevice> =
        sortedByDescending { it.name.startsWith("ATW", ignoreCase = true) }

    @SuppressLint("MissingPermission")
    fun startScan(durationMs: Long = 15_000) {
        val scanner = adapter?.bluetoothLeScanner ?: return
        _discoveredDevices.value = emptyList()
        _isScanning.value = true
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(emptyList(), settings, scanCallback)
        mainHandler.postDelayed({ stopScan() }, durationMs)
    }

    @SuppressLint("MissingPermission")
    fun stopScan() {
        if (!_isScanning.value) return
        adapter?.bluetoothLeScanner?.stopScan(scanCallback)
        _isScanning.value = false
    }

    @SuppressLint("MissingPermission")
    fun connect(target: LedDevice) {
        stopScan()
        val attemptId = ++connectAttemptId
        closeQuietly()
        _state.value = LedConnectionState.Connecting(target)
        clearLiveState()
        val currentAdapter = adapter
        if (currentAdapter == null) {
            _state.value = LedConnectionState.Failed(target, "No Bluetooth adapter")
            return
        }
        val device = try {
            currentAdapter.getRemoteDevice(target.address)
        } catch (e: IllegalArgumentException) {
            _state.value = LedConnectionState.Failed(target, "Invalid device address")
            return
        }
        gatt = device.connectGatt(appContext, false, gattCallback(attemptId, target))
    }

    @SuppressLint("MissingPermission")
    private fun gattCallback(attemptId: Int, target: LedDevice) = object : BluetoothGattCallback() {
        private fun isStale() = attemptId != connectAttemptId

        override fun onConnectionStateChange(bluetoothGatt: BluetoothGatt, status: Int, newState: Int) {
            if (isStale()) {
                runCatching { bluetoothGatt.close() }
                return
            }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> bluetoothGatt.discoverServices()
                BluetoothProfile.STATE_DISCONNECTED -> {
                    closeQuietly()
                    _state.value = if (_state.value is LedConnectionState.Connected) {
                        LedConnectionState.Failed(target, "Connection lost")
                    } else {
                        LedConnectionState.Failed(target, "Couldn't connect (status $status)")
                    }
                }
            }
        }

        override fun onServicesDiscovered(bluetoothGatt: BluetoothGatt, status: Int) {
            if (isStale()) return
            val service = bluetoothGatt.getService(LedProtocol.SERVICE_UUID)
            val write = service?.getCharacteristic(LedProtocol.WRITE_CHARACTERISTIC_UUID)
            val notify = service?.getCharacteristic(LedProtocol.NOTIFY_CHARACTERISTIC_UUID)
            if (write == null || notify == null) {
                _state.value = LedConnectionState.Failed(target, "Device doesn't expose the expected service")
                closeQuietly()
                return
            }
            writeCharacteristic = write
            bluetoothGatt.setCharacteristicNotification(notify, true)
            val descriptor = notify.getDescriptor(LedProtocol.CLIENT_CHARACTERISTIC_CONFIG_UUID)
            if (descriptor != null) {
                bluetoothGatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            }
        }

        override fun onDescriptorWrite(bluetoothGatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (isStale()) return
            bluetoothGatt.requestMtu(255)
        }

        override fun onMtuChanged(bluetoothGatt: BluetoothGatt, mtu: Int, status: Int) {
            if (isStale()) return
            _state.value = LedConnectionState.Connected(target)
        }

        override fun onCharacteristicChanged(bluetoothGatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (isStale()) return
            for (frame in LedProtocol.decodeFrames(value)) {
                if (frame.isEmpty()) continue
                when (frame[0].toInt() and 0xFF) {
                    LedProtocol.ResponseId.LIGHT_STATUS,
                    LedProtocol.ResponseId.LIGHT_STATUS_NEW,
                    LedProtocol.ResponseId.STATUS_NEW_2,
                    -> LedProtocol.parseStatus(frame)?.let { _status.value = it }

                    LedProtocol.ResponseId.LIGHT_LEARN -> FactorySetup.parseLearnResult(frame)?.let { _learnResult.value = it }

                    LedProtocol.ResponseId.LIGHT_WATER,
                    LedProtocol.ResponseId.LIGHT_WATER_2,
                    -> FactorySetup.parseStripConfig(frame)?.let { _stripConfig.value = it }

                    LedProtocol.ResponseId.LIGHT_NUMBER,
                    LedProtocol.ResponseId.LIGHT_DIP_9BIT,
                    -> FactorySetup.parseDipSwitchState(frame)?.let { _dipSwitchState.value = it }

                    LedProtocol.ResponseId.LIGHT_RESULT -> FactorySetup.parseMicSensitivity(frame)?.let { _micSensitivity.value = it }
                }
            }
        }
    }

    /** Fire-and-forget; a no-op if not currently connected. */
    @SuppressLint("MissingPermission")
    fun send(hexCommand: String) {
        val bluetoothGatt = gatt ?: return
        val characteristic = writeCharacteristic ?: return
        bluetoothGatt.writeCharacteristic(
            characteristic,
            LedProtocol.encodeFrame(hexCommand),
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE,
        )
    }

    fun disconnect() {
        connectAttemptId++ // invalidate any in-flight connect attempt
        closeQuietly()
        _state.value = LedConnectionState.Idle
        clearLiveState()
    }

    /** Clears everything read back from the device - a new connection (possibly to a
     *  different unit entirely) shouldn't start from stale state. */
    private fun clearLiveState() {
        _status.value = null
        _learnResult.value = null
        _stripConfig.value = null
        _dipSwitchState.value = null
        _micSensitivity.value = null
    }

    @SuppressLint("MissingPermission")
    private fun closeQuietly() {
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        writeCharacteristic = null
    }
}

private const val TAG = "CarAmbientLightBLE"
