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
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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

private enum class AppScreen { Main, Settings }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CarAmbientLightApp(viewModel: LedViewModel, ui: LedUiState) {
    val context = LocalContext.current
    var hasPermission by remember { mutableStateOf(hasBluetoothPermissions(context)) }
    var screen by rememberSaveable { mutableStateOf(AppScreen.Main) }
    BackHandler(enabled = screen == AppScreen.Settings) { screen = AppScreen.Main }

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
                title = { Text(if (screen == AppScreen.Settings) "Settings" else topBarTitle(ui.connection)) },
                navigationIcon = {
                    if (screen == AppScreen.Settings) {
                        IconButton(onClick = { screen = AppScreen.Main }) {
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
}

private fun topBarTitle(connection: LedConnectionState): String = when (connection) {
    is LedConnectionState.Connected -> connection.device.name
    is LedConnectionState.Connecting -> "Connecting…"
    else -> "Car Ambient Light"
}
