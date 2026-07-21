package dev.x3n0n10.carambientlight

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.x3n0n10.carambientlight.ble.LedConnectionState
import dev.x3n0n10.carambientlight.ble.LedDevice
import dev.x3n0n10.carambientlight.protocol.FactorySetup
import dev.x3n0n10.carambientlight.protocol.LedProtocol
import dev.x3n0n10.carambientlight.ui.screens.ConnectScreen
import dev.x3n0n10.carambientlight.ui.screens.ControlScreen
import dev.x3n0n10.carambientlight.ui.screens.FactorySetupScreen
import dev.x3n0n10.carambientlight.ui.screens.SettingsScreen
import dev.x3n0n10.carambientlight.ui.theme.CarAmbientLightTheme
import org.junit.Rule
import org.junit.Test

/**
 * One-off screenshot generation, not wired into CI. Run with:
 *   ./gradlew :app:recordPaparazziDebug
 * Images land in app/src/test/snapshots/images.
 */
class ScreenshotTest {

    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6)

    private val sampleDevices = listOf(
        LedDevice(name = "ATW-4F21", address = "AA:BB:CC:11:22:33"),
        LedDevice(name = "ATW-9A02", address = "AA:BB:CC:44:55:66"),
    )

    private val sampleControlState = LedUiState(
        connection = LedConnectionState.Connected(sampleDevices[0]),
        power = true,
        selectedZone = LedProtocol.ZONE_1,
        zoneColors = mapOf(
            LedProtocol.ZONE_1 to Triple(124, 77, 255),
            LedProtocol.ZONE_2 to Triple(0, 191, 165),
            LedProtocol.ZONE_3 to Triple(255, 255, 255),
        ),
        brightness = 80,
        speed = 40,
        selectedEffect = 0x07,
        lastSyncedAtMillis = System.currentTimeMillis(),
    )

    @Test
    fun connectScreen_withDiscoveredDevices() {
        paparazzi.snapshot {
            AppRoot {
                ConnectScreen(
                    devices = sampleDevices,
                    isScanning = false,
                    connectionState = LedConnectionState.Idle,
                    isAutoConnecting = false,
                    hasBluetoothPermission = true,
                    bluetoothAvailable = true,
                    bluetoothEnabled = true,
                    rememberedDeviceAddress = sampleDevices[0].address,
                    onRequestPermission = {},
                    onStartScan = {},
                    onConnect = {},
                    onCancelAutoConnect = {},
                    onForgetDevice = {},
                )
            }
        }
    }

    @Test
    fun connectScreen_scanning_noDevicesYet() {
        paparazzi.snapshot {
            AppRoot {
                ConnectScreen(
                    devices = emptyList(),
                    isScanning = true,
                    connectionState = LedConnectionState.Idle,
                    isAutoConnecting = false,
                    hasBluetoothPermission = true,
                    bluetoothAvailable = true,
                    bluetoothEnabled = true,
                    rememberedDeviceAddress = null,
                    onRequestPermission = {},
                    onStartScan = {},
                    onConnect = {},
                    onCancelAutoConnect = {},
                    onForgetDevice = {},
                )
            }
        }
    }

    @Test
    fun connectScreen_permissionNeeded() {
        paparazzi.snapshot {
            AppRoot {
                ConnectScreen(
                    devices = emptyList(),
                    isScanning = false,
                    connectionState = LedConnectionState.Idle,
                    isAutoConnecting = false,
                    hasBluetoothPermission = false,
                    bluetoothAvailable = true,
                    bluetoothEnabled = true,
                    rememberedDeviceAddress = null,
                    onRequestPermission = {},
                    onStartScan = {},
                    onConnect = {},
                    onCancelAutoConnect = {},
                    onForgetDevice = {},
                )
            }
        }
    }

    @Test
    fun controlScreen_lightTheme() {
        paparazzi.snapshot {
            AppRoot(darkTheme = false) {
                ControlScreen(
                    state = sampleControlState,
                    onPowerChange = {},
                    onZoneSelected = {},
                    onColorChange = { _, _, _ -> },
                    onBrightnessChange = {},
                    onSpeedChange = {},
                    onEffectSelected = {},
                )
            }
        }
    }

    @Test
    fun controlScreen_darkTheme() {
        paparazzi.snapshot {
            AppRoot(darkTheme = true) {
                ControlScreen(
                    state = sampleControlState,
                    onPowerChange = {},
                    onZoneSelected = {},
                    onColorChange = { _, _, _ -> },
                    onBrightnessChange = {},
                    onSpeedChange = {},
                    onEffectSelected = {},
                )
            }
        }
    }

    @Test
    fun controlScreen_powerOff() {
        paparazzi.snapshot {
            AppRoot {
                ControlScreen(
                    state = sampleControlState.copy(power = false, selectedEffect = null),
                    onPowerChange = {},
                    onZoneSelected = {},
                    onColorChange = { _, _, _ -> },
                    onBrightnessChange = {},
                    onSpeedChange = {},
                    onEffectSelected = {},
                )
            }
        }
    }

    @Test
    fun controlScreen_withDisabledZone_isGreyedOut() {
        paparazzi.snapshot {
            AppRoot {
                ControlScreen(
                    state = sampleControlState.copy(
                        zonesEnabled = mapOf(LedProtocol.ZONE_1 to true, LedProtocol.ZONE_2 to false, LedProtocol.ZONE_3 to true),
                    ),
                    onPowerChange = {},
                    onZoneSelected = {},
                    onColorChange = { _, _, _ -> },
                    onBrightnessChange = {},
                    onSpeedChange = {},
                    onEffectSelected = {},
                )
            }
        }
    }

    @Test
    fun settingsScreen_allZonesEnabled() {
        paparazzi.snapshot {
            AppRoot {
                SettingsScreen(
                    selectedZone = LedProtocol.ZONE_1,
                    zonesEnabled = LedProtocol.ZONES.associateWith { true },
                    onZoneEnabledChange = { _, _ -> },
                    onOpenFactorySetup = {},
                )
            }
        }
    }

    @Test
    fun settingsScreen_withDisabledZone() {
        paparazzi.snapshot {
            AppRoot {
                SettingsScreen(
                    selectedZone = LedProtocol.ZONE_1,
                    zonesEnabled = mapOf(LedProtocol.ZONE_1 to true, LedProtocol.ZONE_2 to false, LedProtocol.ZONE_3 to true),
                    onZoneEnabledChange = { _, _ -> },
                    onOpenFactorySetup = {},
                )
            }
        }
    }

    @Test
    fun factorySetupScreen_oldStyleHardware() {
        paparazzi.snapshot {
            AppRoot {
                FactorySetupScreen(
                    state = FactorySetupUiState(
                        isNewStyleHardware = false,
                        mainCount = 144,
                        secondaryCount = 60,
                        frontCount = 45,
                        frontReversed = true,
                        rearCount = 200,
                        hasReceivedStripConfig = true,
                        micHighSensitivity = true,
                        learnResult = FactorySetup.LearnResult.SUCCESS,
                        dipCarType = List(9) { it % 2 == 0 },
                        dipFeatures = List(8) { it % 3 == 0 },
                    ),
                    onStripCountChange = { _, _ -> },
                    onMainDirectionChange = {},
                    onSecondaryDirectionChange = {},
                    onFrontDirectionChange = {},
                    onFrontRightDirectionChange = {},
                    onRearDirectionChange = {},
                    onRearRightDirectionChange = {},
                    onMicSensitivityChange = {},
                    onKeyLearningTriggered = {},
                    onShowStyleTest = {},
                    onDoorSwapSelected = {},
                    onDipNineBitChange = {},
                    onDipCarTypeToggle = { _, _ -> },
                    onDipFeatureToggle = { _, _ -> },
                    onFactoryReset = {},
                )
            }
        }
    }

    @Test
    fun factorySetupScreen_newStyleHardware_notYetSynced() {
        paparazzi.snapshot {
            AppRoot {
                FactorySetupScreen(
                    state = FactorySetupUiState(isNewStyleHardware = true),
                    onStripCountChange = { _, _ -> },
                    onMainDirectionChange = {},
                    onSecondaryDirectionChange = {},
                    onFrontDirectionChange = {},
                    onFrontRightDirectionChange = {},
                    onRearDirectionChange = {},
                    onRearRightDirectionChange = {},
                    onMicSensitivityChange = {},
                    onKeyLearningTriggered = {},
                    onShowStyleTest = {},
                    onDoorSwapSelected = {},
                    onDipNineBitChange = {},
                    onDipCarTypeToggle = { _, _ -> },
                    onDipFeatureToggle = { _, _ -> },
                    onFactoryReset = {},
                )
            }
        }
    }
}

/** Mirrors MainActivity's root composition (theme + background-painting Surface). */
@Composable
private fun AppRoot(darkTheme: Boolean = false, content: @Composable () -> Unit) {
    CarAmbientLightTheme(darkTheme = darkTheme, dynamicColor = false) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}
