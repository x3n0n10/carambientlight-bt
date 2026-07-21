package dev.x3n0n10.carambientlight

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.x3n0n10.carambientlight.ble.LedBleManager
import dev.x3n0n10.carambientlight.ble.LedConnectionState
import dev.x3n0n10.carambientlight.ble.LedDevice
import dev.x3n0n10.carambientlight.protocol.FactorySetup
import dev.x3n0n10.carambientlight.protocol.LedProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LedUiState(
    val connection: LedConnectionState = LedConnectionState.Idle,
    val discoveredDevices: List<LedDevice> = emptyList(),
    val isScanning: Boolean = false,
    /** True while [connection] is [LedConnectionState.Connecting] as a result of
     *  auto-connecting to the last-used device, as opposed to a device the user just
     *  tapped - lets the UI offer a way to cancel it, unlike a manual connect attempt. */
    val isAutoConnecting: Boolean = false,
    /** Address of the device auto-connect will try next launch, or null if none is
     *  remembered. Kept in UI state (rather than read straight from prefs) so the
     *  connect screen's "forget device" affordance can reactively show/hide itself. */
    val rememberedDeviceAddress: String? = null,
    val power: Boolean = true,
    val selectedZone: String = LedProtocol.ZONE_1,
    val zoneColors: Map<String, Triple<Int, Int, Int>> = LedProtocol.ZONES.associateWith { Triple(255, 255, 255) },
    val brightness: Int = 100,
    val speed: Int = 50,
    val selectedEffect: Int? = null,
    /** Local-only "enable zone" gate (see [LedPrefs.isZoneEnabled]) - a disabled zone
     *  can't be selected on the control screen; the currently selected zone can never
     *  be disabled (enforced by disabling its own toggle in settings). */
    val zonesEnabled: Map<String, Boolean> = LedProtocol.ZONES.associateWith { true },
    /** Wall-clock time of the last status notification the device sent us, or null if
     *  none yet this session - purely informational (this app never gates editing on
     *  it, unlike a device where blindly overwriting real state would be destructive). */
    val lastSyncedAtMillis: Long? = null,
) {
    val isConnected: Boolean get() = connection is LedConnectionState.Connected
    val selectedZoneColor: Triple<Int, Int, Int> get() = zoneColors.getValue(selectedZone)
}

/**
 * State for the installer-level setup screen (`FactoryActivity` in the decompiled
 * app) - strip wiring config, DIP-switch emulation, mic sensitivity, key learning.
 * Kept separate from [LedUiState] since it's a distinct screen with a lot of its own
 * fields that the day-to-day Control screen never needs to recompose over.
 *
 * Strip counts/directions and [nineBitDip]/[dipCarType]/[dipFeatures] start at zero/
 * false and are overwritten the moment the device reports its real values (see
 * [LedViewModel.applyStripConfig]/[applyDipSwitchState]) - since unlike colour/
 * brightness, sending a wrong count or DIP bit before hearing from the device could
 * send a value that doesn't match what's really configured.
 */
data class FactorySetupUiState(
    val isNewStyleHardware: Boolean = false,
    val mainCount: Int = 0,
    val mainReversed: Boolean = false,
    val secondaryCount: Int = 0,
    val secondaryReversed: Boolean = false,
    val frontCount: Int = 0,
    /** The single front toggle on old-style hardware, or the left half on new-style. */
    val frontReversed: Boolean = false,
    val frontRightReversed: Boolean = false,
    val rearCount: Int = 0,
    /** The single rear toggle on old-style hardware, or the left half on new-style. */
    val rearReversed: Boolean = false,
    val rearRightReversed: Boolean = false,
    val hasReceivedStripConfig: Boolean = false,
    val micHighSensitivity: Boolean = false,
    /** Which key-learning slot (0-3) is currently mid-attempt, or null if none - lets
     *  the UI show "learning…" against the specific slot the user just triggered. */
    val learningSlot: Int? = null,
    val learnResult: FactorySetup.LearnResult? = null,
    val nineBitDip: Boolean = false,
    val dipCarType: List<Boolean> = List(9) { false },
    val dipFeatures: List<Boolean> = List(8) { false },
)

class LedViewModel(application: Application) : AndroidViewModel(application) {

    private val ble = LedBleManager(application)
    private val prefs = LedPrefs(application)

    /** Auto-connect is attempted at most once per foreground session - once the user
     *  cancels it, or connects/switches manually, it should stay out of the way until
     *  the app is reopened, not keep retrying. */
    private var autoConnectSuppressed = false

    private val _ui = MutableStateFlow(
        LedUiState(
            rememberedDeviceAddress = prefs.lastDeviceAddress,
            zonesEnabled = LedProtocol.ZONES.associateWith { prefs.isZoneEnabled(it) },
        ),
    )
    val ui: StateFlow<LedUiState> = _ui.asStateFlow()

    private val _factorySetup = MutableStateFlow(FactorySetupUiState())
    val factorySetup: StateFlow<FactorySetupUiState> = _factorySetup.asStateFlow()

    val isBluetoothAvailable: Boolean get() = ble.isBluetoothAvailable
    val isBluetoothEnabled: Boolean get() = ble.isBluetoothEnabled

    init {
        viewModelScope.launch {
            ble.state.collect { connection ->
                _ui.update {
                    it.copy(
                        connection = connection,
                        isAutoConnecting = connection is LedConnectionState.Connecting && it.isAutoConnecting,
                    )
                }
            }
        }
        viewModelScope.launch {
            ble.discoveredDevices.collect { devices -> _ui.update { it.copy(discoveredDevices = devices) } }
        }
        viewModelScope.launch {
            ble.isScanning.collect { scanning -> _ui.update { it.copy(isScanning = scanning) } }
        }
        viewModelScope.launch {
            ble.status.collect { status -> if (status != null) applyStatus(status) }
        }
        viewModelScope.launch {
            ble.stripConfig.collect { config -> if (config != null) applyStripConfig(config) }
        }
        viewModelScope.launch {
            ble.dipSwitchState.collect { state -> if (state != null) applyDipSwitchState(state) }
        }
        viewModelScope.launch {
            ble.micSensitivity.collect { high -> if (high != null) _factorySetup.update { it.copy(micHighSensitivity = high) } }
        }
        viewModelScope.launch {
            ble.learnResult.collect { result ->
                if (result != null) _factorySetup.update { it.copy(learnResult = result, learningSlot = null) }
            }
        }
    }

    private fun applyStripConfig(config: FactorySetup.StripConfig) {
        _factorySetup.update {
            it.copy(
                isNewStyleHardware = config.isNewStyle,
                mainCount = config.mainCount,
                mainReversed = config.mainReversed,
                secondaryCount = config.secondaryCount,
                secondaryReversed = config.secondaryReversed,
                frontCount = config.frontCount,
                frontReversed = config.frontReversed,
                frontRightReversed = config.frontRightReversed,
                rearCount = config.rearCount,
                rearReversed = config.rearReversed,
                rearRightReversed = config.rearRightReversed,
                hasReceivedStripConfig = true,
            )
        }
    }

    private fun applyDipSwitchState(state: FactorySetup.DipSwitchState) {
        _factorySetup.update { it.copy(nineBitDip = state.nineBit, dipCarType = state.carType, dipFeatures = state.features) }
    }

    private fun applyStatus(status: LedProtocol.Status) {
        _ui.update { current ->
            current.copy(
                zoneColors = current.zoneColors.toMutableMap().apply {
                    this[LedProtocol.ZONE_1] = status.zone1Color
                    this[LedProtocol.ZONE_2] = status.zone2Color
                },
                brightness = status.brightnessAll,
                selectedEffect = status.effectOrMode.takeIf { it in 0..0x14 },
                lastSyncedAtMillis = System.currentTimeMillis(),
            )
        }
    }

    /** Mirrors the factory app: try to reconnect to whatever device was last used,
     *  without making the user pick it again every time. Safe to call before Bluetooth
     *  permission is granted - [LedBleManager.connect] just no-ops in that case. */
    fun maybeAutoConnect() {
        if (autoConnectSuppressed) return
        if (_ui.value.connection !is LedConnectionState.Idle) return
        val address = prefs.lastDeviceAddress ?: return
        val name = prefs.lastDeviceName ?: address
        connect(LedDevice(name = name, address = address), automatic = true)
    }

    fun cancelAutoConnect() {
        ble.disconnect()
        _ui.update { it.copy(isAutoConnecting = false) }
    }

    /** Call when the app becomes visible again. */
    fun onAppForegrounded() {
        autoConnectSuppressed = false
        maybeAutoConnect()
    }

    /** Call when the app is no longer visible: tear down the GATT connection rather
     *  than holding the light's Bluetooth module busy for a screen nobody's looking at. */
    fun onAppBackgrounded() {
        ble.stopScan()
        disconnect()
    }

    fun startScan() = ble.startScan()

    fun stopScan() = ble.stopScan()

    fun connect(device: LedDevice, automatic: Boolean = false) {
        autoConnectSuppressed = true
        prefs.lastDeviceAddress = device.address
        prefs.lastDeviceName = device.name
        _ui.update {
            it.copy(
                lastSyncedAtMillis = null,
                isAutoConnecting = automatic,
                rememberedDeviceAddress = device.address,
            )
        }
        ble.connect(device)
    }

    fun disconnect() {
        ble.disconnect()
        _ui.update { it.copy(isAutoConnecting = false, lastSyncedAtMillis = null) }
    }

    /** Disconnects (if connected) and stops auto-connect from ever picking this device
     *  back up - unlike [disconnect], which just tears down the current session but
     *  leaves the device remembered for next launch. */
    fun forgetDevice() {
        autoConnectSuppressed = true
        prefs.lastDeviceAddress = null
        prefs.lastDeviceName = null
        disconnect()
        _ui.update { it.copy(rememberedDeviceAddress = null) }
    }

    fun onPowerChange(on: Boolean) {
        _ui.update { it.copy(power = on) }
        ble.send(LedProtocol.power(on))
    }

    fun onZoneSelected(zone: String) {
        // The zone chip is already disabled in the UI for a disabled zone; guard here
        // too rather than trusting that alone.
        if (_ui.value.zonesEnabled[zone] == false) return
        _ui.update { it.copy(selectedZone = zone) }
    }

    /** No-ops for the currently selected zone - its own toggle is disabled in the
     *  settings UI, but this guards the state update too in case of a stale click. */
    fun onZoneEnabledChange(zone: String, enabled: Boolean) {
        if (zone == _ui.value.selectedZone) return
        prefs.setZoneEnabled(zone, enabled)
        _ui.update { it.copy(zonesEnabled = it.zonesEnabled + (zone to enabled)) }
    }

    fun onColorChange(red: Int, green: Int, blue: Int) {
        val zone = _ui.value.selectedZone
        _ui.update { it.copy(zoneColors = it.zoneColors + (zone to Triple(red, green, blue))) }
        ble.send(LedProtocol.setColor(zone, red, green, blue))
    }

    fun onBrightnessChange(percent: Int) {
        _ui.update { it.copy(brightness = percent) }
        ble.send(LedProtocol.setBrightnessAll(percent))
    }

    fun onSpeedChange(percent: Int) {
        _ui.update { it.copy(speed = percent) }
        ble.send(LedProtocol.setSpeed(percent))
    }

    fun onEffectSelected(effectIndex: Int) {
        _ui.update { it.copy(selectedEffect = effectIndex) }
        ble.send(LedProtocol.effect(effectIndex))
    }

    // ---- Installer/setup screen ----

    /** Call on opening the setup screen: resets to a blank/"not yet heard from device"
     *  state (any previous session's values would otherwise flash briefly on screen)
     *  and brackets the session with the device as the decompiled app does. */
    fun enterFactorySetup() {
        _factorySetup.value = FactorySetupUiState()
        ble.send(LedProtocol.enterFactorySetup())
    }

    fun exitFactorySetup() {
        ble.send(LedProtocol.exitFactorySetup())
    }

    fun onFactoryReset() {
        ble.send(LedProtocol.factoryReset())
    }

    fun onStripCountChange(strip: FactorySetup.Strip, count: Int) {
        _factorySetup.update {
            when (strip) {
                FactorySetup.Strip.MAIN -> it.copy(mainCount = count)
                FactorySetup.Strip.SECONDARY -> it.copy(secondaryCount = count)
                FactorySetup.Strip.FRONT -> it.copy(frontCount = count)
                FactorySetup.Strip.REAR -> it.copy(rearCount = count)
            }
        }
        ble.send(FactorySetup.stripCount(strip, count))
    }

    fun onMainDirectionChange(reversed: Boolean) {
        _factorySetup.update { it.copy(mainReversed = reversed) }
        ble.send(FactorySetup.mainDirection(reversed))
    }

    fun onSecondaryDirectionChange(reversed: Boolean) {
        _factorySetup.update { it.copy(secondaryReversed = reversed) }
        ble.send(FactorySetup.secondaryDirection(reversed))
    }

    /** On old-style hardware this is the single front toggle; on new-style, the left half. */
    fun onFrontDirectionChange(reversed: Boolean) {
        _factorySetup.update { it.copy(frontReversed = reversed) }
        val isNewStyle = _factorySetup.value.isNewStyleHardware
        ble.send(if (isNewStyle) FactorySetup.frontLeftDirection(reversed) else FactorySetup.frontDirection(reversed))
    }

    /** New-style hardware only. */
    fun onFrontRightDirectionChange(reversed: Boolean) {
        _factorySetup.update { it.copy(frontRightReversed = reversed) }
        ble.send(FactorySetup.frontRightDirection(reversed))
    }

    /** On old-style hardware this is the single rear toggle; on new-style, the left half. */
    fun onRearDirectionChange(reversed: Boolean) {
        _factorySetup.update { it.copy(rearReversed = reversed) }
        val isNewStyle = _factorySetup.value.isNewStyleHardware
        ble.send(if (isNewStyle) FactorySetup.rearLeftDirection(reversed) else FactorySetup.rearDirection(reversed))
    }

    /** New-style hardware only. */
    fun onRearRightDirectionChange(reversed: Boolean) {
        _factorySetup.update { it.copy(rearRightReversed = reversed) }
        ble.send(FactorySetup.rearRightDirection(reversed))
    }

    fun onMicSensitivityChange(highSensitivity: Boolean) {
        _factorySetup.update { it.copy(micHighSensitivity = highSensitivity) }
        ble.send(FactorySetup.micSensitivity(highSensitivity))
    }

    fun onKeyLearningTriggered(slot: Int) {
        _factorySetup.update { it.copy(learningSlot = slot, learnResult = null) }
        ble.send(FactorySetup.keyLearning(slot))
    }

    fun onShowStyleTest(test: FactorySetup.ShowStyleTest) {
        ble.send(FactorySetup.showStyleTest(test))
    }

    fun onDoorSwapSelected(option: Int) {
        ble.send(FactorySetup.doorSwap(option))
    }

    fun onDipNineBitChange(nineBit: Boolean) {
        val carType = resizeBitList(_factorySetup.value.dipCarType, if (nineBit) 9 else 8)
        _factorySetup.update { it.copy(nineBitDip = nineBit, dipCarType = carType) }
        sendDipSwitch()
    }

    fun onDipCarTypeToggle(index: Int, value: Boolean) {
        _factorySetup.update { it.copy(dipCarType = it.dipCarType.toMutableList().also { list -> list[index] = value }) }
        sendDipSwitch()
    }

    fun onDipFeatureToggle(index: Int, value: Boolean) {
        _factorySetup.update { it.copy(dipFeatures = it.dipFeatures.toMutableList().also { list -> list[index] = value }) }
        sendDipSwitch()
    }

    private fun resizeBitList(bits: List<Boolean>, size: Int): List<Boolean> =
        List(size) { i -> bits.getOrElse(i) { false } }

    /** DIP-switch positions all pack into one command, so every single toggle re-sends
     *  the whole current bit pattern - matching the decompiled app's own `updateNumber()`. */
    private fun sendDipSwitch() {
        val state = _factorySetup.value
        ble.send(FactorySetup.dipSwitch(state.nineBitDip, state.dipCarType, state.dipFeatures))
    }
}
