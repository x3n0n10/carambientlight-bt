package dev.x3n0n10.carambientlight

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.x3n0n10.carambientlight.ble.LedConnectionState
import dev.x3n0n10.carambientlight.ui.screens.ConnectScreen
import dev.x3n0n10.carambientlight.ui.screens.ControlScreen
import dev.x3n0n10.carambientlight.ui.screens.FactorySetupScreen
import dev.x3n0n10.carambientlight.ui.screens.SettingsScreen
import dev.x3n0n10.carambientlight.ui.theme.CarAmbientLightTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CarAmbientLightTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    val viewModel: LedViewModel = viewModel()
                    val ui by viewModel.ui.collectAsStateWithLifecycle()
                    CarAmbientLightApp(viewModel = viewModel, ui = ui)
                }
            }
        }
    }
}

private val BLUETOOTH_PERMISSIONS = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

private fun hasBluetoothPermissions(context: Context): Boolean =
    BLUETOOTH_PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

private enum class AppScreen { Main, Settings, FactorySetup }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarAmbientLightApp(viewModel: LedViewModel, ui: LedUiState) {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(hasBluetoothPermissions(context)) }
    var screen by rememberSaveable { mutableStateOf(AppScreen.Main) }
    var showFactorySetupWarning by remember { mutableStateOf(false) }
    val factorySetup by viewModel.factorySetup.collectAsStateWithLifecycle()

    BackHandler(enabled = screen != AppScreen.Main) {
        when (screen) {
            AppScreen.FactorySetup -> {
                viewModel.exitFactorySetup()
                screen = AppScreen.Settings
            }
            else -> screen = AppScreen.Main
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        hasPermission = results.values.all { it }
        if (hasPermission) viewModel.maybeAutoConnect()
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) viewModel.maybeAutoConnect()
    }

    // Tear down the GATT connection the moment the app isn't visible, and re-attempt
    // auto-connect to the last device each time it comes back - matching the factory
    // app rather than holding the light's Bluetooth module open in the background.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onAppForegrounded()
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        when (screen) {
                            AppScreen.Settings -> "Settings"
                            AppScreen.FactorySetup -> "Installer Setup"
                            AppScreen.Main -> topBarTitle(ui.connection)
                        },
                    )
                },
                navigationIcon = {
                    if (screen != AppScreen.Main) {
                        IconButton(
                            onClick = {
                                if (screen == AppScreen.FactorySetup) viewModel.exitFactorySetup()
                                screen = if (screen == AppScreen.FactorySetup) AppScreen.Settings else AppScreen.Main
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (screen == AppScreen.Main) {
                        if (ui.isConnected) {
                            IconButton(onClick = { viewModel.disconnect() }) {
                                Icon(
                                    ImageVector.vectorResource(R.drawable.ic_bluetooth_disabled),
                                    contentDescription = "Disconnect",
                                )
                            }
                        }
                        IconButton(onClick = { screen = AppScreen.Settings }) {
                            Icon(ImageVector.vectorResource(R.drawable.ic_settings), contentDescription = "Settings")
                        }
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(),
            )
        },
    ) { padding ->
        Surface(modifier = Modifier.padding(padding)) {
            when {
                screen == AppScreen.Settings -> SettingsScreen(
                    selectedZone = ui.selectedZone,
                    zonesEnabled = ui.zonesEnabled,
                    onZoneEnabledChange = viewModel::onZoneEnabledChange,
                    onOpenFactorySetup = { showFactorySetupWarning = true },
                )
                screen == AppScreen.FactorySetup -> FactorySetupScreen(
                    state = factorySetup,
                    onStripCountChange = viewModel::onStripCountChange,
                    onMainDirectionChange = viewModel::onMainDirectionChange,
                    onSecondaryDirectionChange = viewModel::onSecondaryDirectionChange,
                    onFrontDirectionChange = viewModel::onFrontDirectionChange,
                    onFrontRightDirectionChange = viewModel::onFrontRightDirectionChange,
                    onRearDirectionChange = viewModel::onRearDirectionChange,
                    onRearRightDirectionChange = viewModel::onRearRightDirectionChange,
                    onMicSensitivityChange = viewModel::onMicSensitivityChange,
                    onKeyLearningTriggered = viewModel::onKeyLearningTriggered,
                    onShowStyleTest = viewModel::onShowStyleTest,
                    onDoorSwapSelected = viewModel::onDoorSwapSelected,
                    onDipNineBitChange = viewModel::onDipNineBitChange,
                    onDipCarTypeToggle = viewModel::onDipCarTypeToggle,
                    onDipFeatureToggle = viewModel::onDipFeatureToggle,
                    onFactoryReset = viewModel::onFactoryReset,
                )
                ui.isConnected -> ControlScreen(
                    state = ui,
                    onPowerChange = viewModel::onPowerChange,
                    onZoneSelected = viewModel::onZoneSelected,
                    onColorChange = viewModel::onColorChange,
                    onBrightnessChange = viewModel::onBrightnessChange,
                    onSpeedChange = viewModel::onSpeedChange,
                    onEffectSelected = viewModel::onEffectSelected,
                )
                else -> ConnectScreen(
                    devices = ui.discoveredDevices,
                    isScanning = ui.isScanning,
                    connectionState = ui.connection,
                    isAutoConnecting = ui.isAutoConnecting,
                    hasBluetoothPermission = hasPermission,
                    bluetoothAvailable = viewModel.isBluetoothAvailable,
                    bluetoothEnabled = viewModel.isBluetoothEnabled,
                    rememberedDeviceAddress = ui.rememberedDeviceAddress,
                    onRequestPermission = { permissionLauncher.launch(BLUETOOTH_PERMISSIONS) },
                    onStartScan = { viewModel.startScan() },
                    onConnect = { viewModel.connect(it) },
                    onCancelAutoConnect = { viewModel.cancelAutoConnect() },
                    onForgetDevice = { viewModel.forgetDevice() },
                )
            }
        }
    }

    if (showFactorySetupWarning) {
        AlertDialog(
            onDismissRequest = { showFactorySetupWarning = false },
            title = { Text("Installer-level settings") },
            text = {
                Text(
                    "These reconfigure how the light's hardware is wired up - strip " +
                        "lengths, wiring direction, DIP-switch-equivalent car config. " +
                        "Nothing here can damage the device, but a wrong value can make " +
                        "effects look wrong until corrected.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFactorySetupWarning = false
                        viewModel.enterFactorySetup()
                        screen = AppScreen.FactorySetup
                    },
                ) { Text("Continue") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showFactorySetupWarning = false }) { Text("Cancel") }
            },
        )
    }
}

private fun topBarTitle(connection: LedConnectionState): String = when (connection) {
    is LedConnectionState.Connected -> connection.device.name
    is LedConnectionState.Connecting -> "Connecting…"
    else -> "Car Ambient Light"
}
